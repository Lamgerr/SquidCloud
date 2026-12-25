import { SUPABASE_URL, SUPABASE_ANON_KEY } from '@/lib/supabaseEnv';
import { secureSupabase } from '@/lib/supabase-proxy';

/**
 * Two transports, one shape:
 *
 * 1. `/api/maxelpay/*` (this deployment). Authenticates the caller, sends both
 *    X-API-KEY and X-API-SECRET, and reads the key pair server-side.
 * 2. The Supabase `maxelpay-proxy` function, which sits behind the KZA PREL
 *    gateway — so it needs a PREL token or it answers 401 KZA_PREL_MISSING.
 *    Kept as the fallback for deployments without the app route.
 */

async function accessToken(): Promise<string> {
  const { data } = await secureSupabase.auth.getSession();
  return data.session?.access_token ?? '';
}

async function prelToken(functionId: string, operation = 'default'): Promise<string> {
  const token = await accessToken();
  const res = await fetch(`${SUPABASE_URL}/functions/v1/kza-prel/gateway`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token || SUPABASE_ANON_KEY}`,
    },
    body: JSON.stringify({ function_id: functionId, operation }),
  });
  const data = await res.json().catch(() => ({}));
  return typeof data?.prel_token === 'string' ? data.prel_token : '';
}

function parseBody(raw: string): Record<string, any> {
  try {
    return raw ? JSON.parse(raw) : {};
  } catch {
    throw new Error('The payment provider is temporarily unavailable. Please try again shortly.');
  }
}

/** Returns null when the app route is absent, so the caller can fall back. */
async function viaAppRoute(
  endpoint: string,
  method: 'GET' | 'POST',
  payload: unknown,
  testMode: boolean,
): Promise<Record<string, any> | null> {
  const token = await accessToken();
  if (!token) throw new Error('Sign in to continue.');

  let res: Response;
  try {
    res = await fetch(`/api/maxelpay${endpoint}`, {
      method,
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
      body: method === 'POST' ? JSON.stringify({ payload, mode: testMode ? 'test' : 'live' }) : undefined,
    });
  } catch {
    return null;
  }

  if (res.status === 404 || res.status === 405) return null;

  const data = parseBody(await res.text());
  if (!res.ok) throw new Error(data.error || data.message || `Payment error (${res.status})`);
  return data;
}

async function viaSupabaseFunction(
  endpoint: string,
  method: 'GET' | 'POST',
  payload: unknown,
  testMode: boolean,
): Promise<Record<string, any>> {
  const token = await accessToken();
  const prel = await prelToken('maxelpay-proxy');

  const res = await fetch(`${SUPABASE_URL}/functions/v1/maxelpay-proxy`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token || SUPABASE_ANON_KEY}`,
      ...(prel ? { 'X-PREL-Token': prel } : {}),
    },
    body: JSON.stringify({ endpoint, method, payload, mode: testMode ? 'test' : 'live' }),
  });

  const data = parseBody(await res.text());
  if (!res.ok) {
    if (data.code === 'KZA_PREL_MISSING') {
      throw new Error('Payments are not available right now. Please try again later.');
    }
    throw new Error(data.error || data.message || `Payment error (${res.status})`);
  }
  return data;
}

async function callProxy(
  endpoint: string,
  method: 'GET' | 'POST',
  payload: unknown,
  testMode = false,
): Promise<Record<string, any>> {
  const viaRoute = await viaAppRoute(endpoint, method, payload, testMode);
  if (viaRoute) return viaRoute;
  return viaSupabaseFunction(endpoint, method, payload, testMode);
}

export interface MaxelPaySession {
  sessionId: string;
  hostedCheckoutUrl: string;
  status: string;
  paymentUrl?: string;
  checkoutUrl?: string;
  url?: string;
  data?: {
    paymentUrl: string;
    sessionId: string;
    status: string;
  };
}

export interface MaxelPayWebhookPayload {
  event: 'payment.completed' | 'payment.partial' | 'payment.overpaid' | 'payment.expired';
  timestamp: string;
  data: {
    sessionId: string;
    orderId: string;
    status: string;
    amount: number;
    currency: string;
    paidAmount: number;
    totalPaidUsd: number;
    txHash: string;
    network: string;
    tokenSymbol: string;
    customerEmail?: string;
    metadata?: Record<string, string>;
  };
}

export async function createPaymentSession(params: {
  orderId: string;
  amount: number;
  currency: string;
  description: string;
  successUrl: string;
  cancelUrl: string;
  callbackUrl: string;
}, testMode = false): Promise<MaxelPaySession> {
  return callProxy('/payments/sessions', 'POST', params, testMode) as Promise<MaxelPaySession>;
}

export async function getSessionStatus(sessionId: string, testMode = false): Promise<MaxelPaySession> {
  return callProxy(
    `/payments/sessions/${encodeURIComponent(sessionId)}/status`,
    'GET',
    null,
    testMode,
  ) as Promise<MaxelPaySession>;
}
