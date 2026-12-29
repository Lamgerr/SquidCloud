// Client IP resolution for the Supabase edge runtime.
//
// The runtime reports the socket address as 0.0.0.0, so headers are the only
// source. Preference order is by who writes the header last:
//   1. cf-connecting-ip  - Cloudflare overwrites this, so it cannot be spoofed
//   2. x-forwarded-for   - take the LAST hop: proxies append, so the last entry
//                          is the one added closest to us, not a client guess
//   3. x-real-ip
// Anything that does not parse as a public address becomes 'unknown' so callers
// can decide their own fail-open/fail-closed behaviour.

const UNUSABLE = new Set(['', '0.0.0.0', '::', '::1', 'unknown', 'null']);
const PRIVATE = [
  /^10\./, /^127\./, /^169\.254\./, /^192\.168\./,
  /^172\.(1[6-9]|2\d|3[01])\./, /^f[cd][0-9a-f]{2}:/i,
];

const clean = (value: string | null | undefined): string => {
  const first = (value ?? '').split(',');
  const last = first[first.length - 1]?.trim() ?? '';
  return last;
};

export function clientIp(req: Request, socketAddr?: string): string {
  const cf = (req.headers.get('cf-connecting-ip') ?? '').trim();
  const candidates = [
    cf,
    clean(req.headers.get('x-forwarded-for')),
    (req.headers.get('x-real-ip') ?? '').trim(),
    (socketAddr ?? '').trim(),
  ];
  for (const candidate of candidates) {
    if (UNUSABLE.has(candidate)) continue;
    if (PRIVATE.some((re) => re.test(candidate))) continue;
    return candidate;
  }
  return 'unknown';
}

/** Country asserted by the CDN, when present. Never used for enforcement on its
 *  own; kza_geo_evaluate re-checks against the fence either way. */
export function cdnCountry(req: Request): string | null {
  const raw = (req.headers.get('cf-ipcountry') ?? '').trim().toUpperCase();
  return /^[A-Z]{2}$/.test(raw) && raw !== 'XX' && raw !== 'T1' ? raw : null;
}

/** Same resolution as clientIp, but null instead of 'unknown' for inet columns. */
export function clientIpOrNull(req: Request, socketAddr?: string): string | null {
  const ip = clientIp(req, socketAddr);
  return ip === 'unknown' ? null : ip;
}
