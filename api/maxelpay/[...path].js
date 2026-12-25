/**
 * MaxelPay payment proxy (same-origin).
 *
 * The Supabase `maxelpay-proxy` function sits behind the KZA PREL gateway, so a
 * browser that has not been issued a token gets 401 KZA_PREL_MISSING and the
 * checkout button does nothing. It also sent only X-API-KEY, while MaxelPay now
 * requires X-API-SECRET as well. This route fixes both: it authenticates the
 * caller with their Supabase JWT, reads the merchant key pair server-side, and
 * sends both headers.
 *
 * Keys are read from the environment first, then from `system_config` (the table
 * the edge functions already use), so no secret has to be duplicated.
 */
import { createClient } from '@supabase/supabase-js';

const MAXELPAY_API = 'https://api.maxelpay.com/api/v1';
const SUPABASE_URL = process.env.VITE_SUPABASE_URL || process.env.SUPABASE_URL || '';
const ANON = process.env.VITE_SUPABASE_ANON_KEY || process.env.SUPABASE_ANON_KEY || '';
const SERVICE = process.env.SUPABASE_SERVICE_ROLE_KEY || '';

const ALLOWED = [
  { method: 'POST', test: /^\/payments\/sessions$/ },
  { method: 'GET', test: /^\/payments\/sessions\/[A-Za-z0-9_-]+\/status$/ },
];

const send = (res, body, status = 200) => res.status(status).json(body);

async function merchantKeys(mode) {
  const suffix = mode === 'test' ? 'TEST' : 'LIVE';
  const envKey = process.env[`MAXELPAY_${suffix}_API_KEY`];
  const envSecret = process.env[`MAXELPAY_${suffix}_API_SECRET`];
  if (envKey && envSecret) return { key: envKey, secret: envSecret };

  if (!SERVICE) return { key: envKey, secret: envSecret };
  const admin = createClient(SUPABASE_URL, SERVICE, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data } = await admin
    .from('system_config')
    .select('key, value')
    .in('key', [`MAXELPAY_${suffix}_API_KEY`, `MAXELPAY_${suffix}_API_SECRET`]);
  const map = new Map((data || []).map((row) => [row.key, row.value]));
  return {
    key: envKey || map.get(`MAXELPAY_${suffix}_API_KEY`),
    secret: envSecret || map.get(`MAXELPAY_${suffix}_API_SECRET`),
  };
}

export default async function handler(req, res) {
  if (req.method === 'OPTIONS') return res.status(204).end();
  if (!SUPABASE_URL || !ANON) {
    return send(res, { error: 'Payments are not configured on this deployment.' }, 503);
  }

  const path = '/' + (Array.isArray(req.query.path) ? req.query.path.join('/') : String(req.query.path || ''));
  const allowed = ALLOWED.some((rule) => rule.method === req.method && rule.test.test(path));
  if (!allowed) return send(res, { error: 'Unsupported payment endpoint.' }, 404);

  const auth = String(req.headers.authorization || '');
  if (!auth.startsWith('Bearer ')) return send(res, { error: 'Sign in to continue.' }, 401);
  const jwt = auth.slice(7);

  const userClient = createClient(SUPABASE_URL, ANON, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: { user }, error: authError } = await userClient.auth.getUser(jwt);
  if (authError || !user) return send(res, { error: 'Sign in to continue.' }, 401);

  let body = {};
  if (req.method === 'POST') {
    try {
      body = typeof req.body === 'string' ? JSON.parse(req.body) : (req.body || {});
    } catch {
      return send(res, { error: 'Malformed request.' }, 400);
    }
  }

  const mode = body.mode === 'test' ? 'test' : 'live';
  const { key, secret } = await merchantKeys(mode);
  if (!key) return send(res, { error: 'MaxelPay is not configured. Add the API key on the server.' }, 503);
  if (!secret) {
    return send(res, {
      error: 'MaxelPay now requires X-API-SECRET. Add MAXELPAY_LIVE_API_SECRET next to the API key.',
      code: 'MAXELPAY_SECRET_MISSING',
    }, 503);
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 20000);
  let upstream;
  try {
    upstream = await fetch(`${MAXELPAY_API}${path}`, {
      method: req.method,
      signal: controller.signal,
      headers: {
        'X-API-KEY': key,
        'X-API-SECRET': secret,
        'Content-Type': 'application/json',
      },
      body: req.method === 'POST' ? JSON.stringify(body.payload || {}) : undefined,
    });
  } catch (err) {
    clearTimeout(timer);
    const timedOut = err && err.name === 'AbortError';
    return send(res, {
      error: timedOut
        ? 'MaxelPay took too long to respond. Try again in a moment.'
        : 'Could not reach MaxelPay. Try again in a moment.',
    }, 504);
  }
  clearTimeout(timer);

  const raw = await upstream.text();
  let data = null;
  try {
    data = raw ? JSON.parse(raw) : null;
  } catch {
    return send(res, { error: 'MaxelPay returned an unexpected response. Try again shortly.' }, 502);
  }

  if (!upstream.ok) {
    return send(res, {
      error: data?.message || data?.error || `MaxelPay rejected the request (${upstream.status})`,
      code: 'MAXELPAY_UPSTREAM_ERROR',
      upstreamStatus: upstream.status,
    }, upstream.status);
  }

  return send(res, (data && (data.data || data)) || { error: 'Empty response from MaxelPay.' });
}
