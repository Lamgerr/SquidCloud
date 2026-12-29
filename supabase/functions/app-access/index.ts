import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// Session-time network gate for native clients. The web edge middleware only
// protects page loads; the Android/iOS apps talk to Supabase directly, so they
// must ask the same KZA decision path before opening the vault.
//
// Self-contained so the deployment surface is one file. Fails open on lookup
// errors: an intel outage must never lock a user out.
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const HITS = new Map<string, number[]>();
const WINDOW_MS = 60_000;
const MAX_HITS = 30;
const PRIVATE = [/^10\./, /^127\./, /^169\.254\./, /^192\.168\./, /^172\.(1[6-9]|2\d|3[01])\./, /^f[cd][0-9a-f]{2}:/i];
const UNUSABLE = new Set(["", "0.0.0.0", "::", "::1", "unknown", "null"]);
const DATACENTER = [
  "amazon", "aws", "google cloud", "google llc", "microsoft", "azure", "oracle cloud",
  "digitalocean", "linode", "akamai", "vultr", "hetzner", "ovh", "contabo", "scaleway",
  "leaseweb", "choopa", "colocrossing", "m247", "datacamp", "hostinger", "serverius",
  "alibaba", "tencent", "huawei cloud", "cloudflare", "fastly", "upcloud", "kamatera",
  "psychz", "quadranet", "tzulo", "blazingfast", "frantech", "buyvm", "netcup",
];

function clientIp(req: Request): string {
  const forwarded = (req.headers.get("x-forwarded-for") ?? "").split(",");
  const candidates = [
    (req.headers.get("cf-connecting-ip") ?? "").trim(),
    (forwarded[forwarded.length - 1] ?? "").trim(),
    (req.headers.get("x-real-ip") ?? "").trim(),
  ];
  for (const candidate of candidates) {
    if (UNUSABLE.has(candidate)) continue;
    if (PRIVATE.some((re) => re.test(candidate))) continue;
    return candidate;
  }
  return "unknown";
}

async function fetchJson(url: string): Promise<any | null> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 4000);
  try {
    const res = await fetch(url, {
      signal: controller.signal,
      redirect: "error",
      headers: { accept: "application/json" },
    });
    if (!res.ok) return null;
    const text = await res.text();
    if (text.length > 64 * 1024) return null;
    return JSON.parse(text);
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function ipIntel(ip: string): Promise<{ proxy: boolean; hosting: boolean; country: string | null }> {
  if (!ip || ip === "unknown" || PRIVATE.some((re) => re.test(ip))) {
    return { proxy: false, hosting: false, country: null };
  }
  const d = await fetchJson(`https://ipwho.is/${encodeURIComponent(ip)}?fields=success,country_code,connection,security`);
  if (!d || d.success === false) return { proxy: false, hosting: false, country: null };
  const org = String(d?.connection?.org ?? d?.connection?.isp ?? "").toLowerCase();
  const asn = String(d?.connection?.asn ?? "").toLowerCase();
  const hay = `${org} ${asn}`;
  const country = d?.country_code ? String(d.country_code).toUpperCase() : null;
  return {
    proxy: Boolean(d?.security?.vpn) || Boolean(d?.security?.proxy) || Boolean(d?.security?.tor),
    hosting: DATACENTER.some((p) => hay.includes(p)),
    country,
  };
}

function rateLimited(ip: string): boolean {
  const now = Date.now();
  const hits = (HITS.get(ip) ?? []).filter((t) => now - t < WINDOW_MS);
  if (hits.length >= MAX_HITS) return true;
  hits.push(now);
  HITS.set(ip, hits);
  if (HITS.size > 2000) {
    for (const [key, value] of HITS) {
      if (!value.some((t) => now - t < WINDOW_MS)) HITS.delete(key);
    }
  }
  return false;
}

function reference(prefix: string): string {
  const bytes = new Uint8Array(2);
  crypto.getRandomValues(bytes);
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("").toUpperCase();
  return `${prefix}-${hex}`;
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  const json = (body: unknown, status = 200) =>
    new Response(JSON.stringify(body), { status, headers: { ...CORS, "Content-Type": "application/json" } });
  if (req.method !== "POST") return json({ blocked: false }, 405);

  const ip = clientIp(req);
  if (rateLimited(ip)) return json({ blocked: false, throttled: true }, 429);

  try {
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    );
    const { data: rows } = await supabase.from("kza_settings").select("key, value");
    const flag = (key: string, fallback: boolean): boolean => {
      const row = (rows ?? []).find((r: { key: string }) => r.key === key);
      if (!row) return fallback;
      const raw = row.value;
      return typeof raw === "boolean" ? raw : String(raw).replace(/"/g, "") === "true";
    };

    const intel = await ipIntel(ip);
    const cdnCountry = (req.headers.get("cf-ipcountry") ?? "").trim().toUpperCase();
    const country = intel.country ??
      (/^[A-Z]{2}$/.test(cdnCountry) && cdnCountry !== "XX" && cdnCountry !== "T1" ? cdnCountry : null);

    if (intel.proxy && flag("vpn_block", true)) {
      return json({
        blocked: true, type: "vpn", reason: "VPN or proxy detected",
        detected: "VPN", country, reference: reference("SQC-VPN"),
      });
    }
    if (intel.hosting && flag("datacenter_block", true)) {
      return json({
        blocked: true, type: "datacenter", reason: "Datacenter or hosting network",
        detected: "Datacenter IP", country, reference: reference("SQC-DC"),
      });
    }
    if (country) {
      const { data: geo } = await supabase.rpc("kza_geo_evaluate", {
        p_country: country,
        p_context: "session",
      });
      if (geo?.blocked === true) {
        return json({
          blocked: true, type: "geo", reason: geo?.reason || "Region not supported",
          detected: country, country, reference: reference("SQC-GEO"),
        });
      }
    }
    return json({ blocked: false, country });
  } catch (err) {
    console.error("[app-access] fail-open:", err instanceof Error ? err.message : String(err));
    return json({ blocked: false });
  }
});
