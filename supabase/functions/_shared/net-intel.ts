// IP reputation with a cache. Runs inside the service role, never as a public
// endpoint, so it cannot be used as an open IP-lookup proxy.
//
// Honesty note: without a paid provider this is best-effort. The org/ASN
// heuristic catches the common hosting providers; a residential proxy or a
// small VPS reseller will pass. Set IPINFO_TOKEN for real privacy flags.

const DATACENTER_PATTERNS = [
  'amazon', 'aws', 'google cloud', 'google llc', 'microsoft', 'azure', 'oracle cloud',
  'digitalocean', 'linode', 'akamai', 'vultr', 'hetzner', 'ovh', 'contabo', 'scaleway',
  'leaseweb', 'choopa', 'colocrossing', 'm247', 'datacamp', 'hostinger', 'serverius',
  'alibaba', 'tencent', 'huawei cloud', 'cloudflare', 'fastly', 'upcloud', 'kamatera',
  'psychz', 'quadranet', 'tzulo', 'blazingfast', 'frantech', 'buyvm', 'netcup',
];

export interface IpIntel {
  ip: string;
  is_hosting: boolean;
  is_proxy: boolean;
  asn: string | null;
  org: string | null;
  country: string | null;
  source: string;
  cached: boolean;
}

const CIDR_PRIVATE = [
  /^10\./, /^127\./, /^169\.254\./, /^192\.168\./,
  /^172\.(1[6-9]|2\d|3[01])\./, /^::1$/, /^f[cd][0-9a-f]{2}:/i,
];

const isPrivate = (ip: string) => CIDR_PRIVATE.some((re) => re.test(ip));

function looksDatacenter(org: string | null, asn: string | null): boolean {
  const hay = `${org ?? ''} ${asn ?? ''}`.toLowerCase();
  return DATACENTER_PATTERNS.some((p) => hay.includes(p));
}

interface ProviderResult {
  is_hosting: boolean;
  is_proxy: boolean;
  asn: string | null;
  org: string | null;
  country: string | null;
  source: string;
}

async function fromIpinfo(ip: string, token: string): Promise<ProviderResult | null> {
  try {
    const res = await fetch(`https://ipinfo.io/${encodeURIComponent(ip)}/json?token=${token}`);
    if (!res.ok) return null;
    const d = await res.json();
    const privacy = d?.privacy ?? {};
    const org = d?.org ? String(d.org) : null;
    return {
      is_hosting: Boolean(privacy.hosting) || looksDatacenter(org, null),
      is_proxy: Boolean(privacy.vpn) || Boolean(privacy.proxy) || Boolean(privacy.tor),
      asn: d?.asn ? String(d.asn) : null,
      org,
      country: d?.country ? String(d.country).toUpperCase() : null,
      source: 'ipinfo',
    };
  } catch {
    return null;
  }
}

async function fromIpwhois(ip: string): Promise<ProviderResult | null> {
  try {
    const res = await fetch(`https://ipwho.is/${encodeURIComponent(ip)}?fields=success,country_code,connection,security`);
    if (!res.ok) return null;
    const d = await res.json();
    if (d?.success === false) return null;
    const org = d?.connection?.org ?? d?.connection?.isp ?? null;
    const asn = d?.connection?.asn ? `AS${d.connection.asn}` : null;
    return {
      is_hosting: looksDatacenter(org, asn),
      is_proxy: Boolean(d?.security?.vpn) || Boolean(d?.security?.proxy) || Boolean(d?.security?.tor),
      asn,
      org,
      country: d?.country_code ? String(d.country_code).toUpperCase() : null,
      source: 'ipwho.is',
    };
  } catch {
    return null;
  }
}

async function fromIpApiCom(ip: string): Promise<ProviderResult | null> {
  try {
    const fields = 'status,countryCode,proxy,hosting,mobile,as,org,isp';
    const res = await fetch(`http://ip-api.com/json/${encodeURIComponent(ip)}?fields=${fields}`);
    if (!res.ok) return null;
    const d = await res.json();
    if (d?.status !== 'success') return null;
    const org = d?.org ?? d?.isp ?? null;
    return {
      is_hosting: Boolean(d?.hosting) || looksDatacenter(org, d?.as ?? null),
      is_proxy: Boolean(d?.proxy),
      asn: d?.as ? String(d.as) : null,
      org,
      country: d?.countryCode ? String(d.countryCode).toUpperCase() : null,
      source: 'ip-api.com',
    };
  } catch {
    return null;
  }
}

export async function getIpIntel(supabase: any, rawIp: string): Promise<IpIntel> {
  const ip = (rawIp || '').trim();
  if (!ip || ip === 'unknown' || isPrivate(ip)) {
    return { ip, is_hosting: false, is_proxy: false, asn: null, org: null, country: null, source: 'local', cached: false };
  }

  const { data: hit } = await supabase
    .from('kza_ip_intel')
    .select('*')
    .eq('ip', ip)
    .gt('expires_at', new Date().toISOString())
    .maybeSingle();
  if (hit) {
    return {
      ip,
      is_hosting: hit.is_hosting,
      is_proxy: hit.is_proxy,
      asn: hit.asn,
      org: hit.org,
      country: hit.country,
      source: hit.source,
      cached: true,
    };
  }

  const token = Deno.env.get('IPINFO_TOKEN') ?? '';
  // ipwho.is is free over HTTPS and reports VPN/hosting flags; ip-api.com is
  // HTTP-only on the free tier, so it is only a last resort.
  const result = token
    ? (await fromIpinfo(ip, token)) ?? (await fromIpwhois(ip)) ?? (await fromIpApiCom(ip))
    : (await fromIpwhois(ip)) ?? (await fromIpApiCom(ip));

  const verdict: IpIntel = result
    ? { ip, ...result, cached: false }
    : { ip, is_hosting: false, is_proxy: false, asn: null, org: null, country: null, source: 'lookup-failed', cached: false };

  await supabase.from('kza_ip_intel').upsert({
    ip,
    is_hosting: verdict.is_hosting,
    is_proxy: verdict.is_proxy,
    asn: verdict.asn,
    org: verdict.org,
    country: verdict.country,
    source: verdict.source,
    checked_at: new Date().toISOString(),
    expires_at: new Date(Date.now() + 24 * 3600 * 1000).toISOString(),
  }, { onConflict: 'ip' });

  return verdict;
}
