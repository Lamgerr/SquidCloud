// Outbound HTTP for edge functions. Every server-side fetch outside this file is
// debt recorded in scripts/fetch-baseline.txt; new code should call safeFetchJson
// so a client-influenced input can never aim the request at an internal address.

const ALLOWED_HOSTS = new Set(['ipwho.is', 'ipinfo.io']);
const MAX_BYTES = 64 * 1024;
const TIMEOUT_MS = 4000;

const PRIVATE_V4 = [
  /^10\./, /^127\./, /^169\.254\./, /^192\.168\./,
  /^172\.(1[6-9]|2\d|3[01])\./, /^0\./,
];

function assertAllowed(rawUrl: string): URL {
  const url = new URL(rawUrl);
  if (url.protocol !== 'https:') throw new Error(`ssrf: https only, got ${url.protocol}`);
  if (!ALLOWED_HOSTS.has(url.hostname)) throw new Error(`ssrf: host not allowed: ${url.hostname}`);
  // A literal address in the URL would bypass the hostname allowlist.
  if (/^\d+\.\d+\.\d+\.\d+$/.test(url.hostname) || url.hostname.includes(':')) {
    throw new Error('ssrf: address literals are not allowed');
  }
  if (PRIVATE_V4.some((re) => re.test(url.hostname))) throw new Error('ssrf: private address');
  return url;
}

export async function safeFetchJson<T = unknown>(rawUrl: string): Promise<T | null> {
  const url = assertAllowed(rawUrl);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    const res = await fetch(url.toString(), {
      signal: controller.signal,
      redirect: 'error', // a redirect could land somewhere the allowlist never approved
      headers: { accept: 'application/json' },
    });
    if (!res.ok) return null;
    const text = await res.text();
    if (text.length > MAX_BYTES) return null;
    return JSON.parse(text) as T;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}
