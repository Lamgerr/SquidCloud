import { supabase } from '@/integrations/supabase/client';

export interface PaygateCoin {
  id: string;
  network: string;
  ticker: string;
  coin: string;
  logo: string | null;
  minimum: number | null;
  available?: boolean;
}

export interface PaygateAddress {
  id: string;
  network: string;
  ticker: string;
  coin: string | null;
  address: string;
  amountUsd: number;
  amountCoin: number | null;
  qrUrl: string;
}

export interface PaygateNetworkStatus {
  ok: boolean;
  reason: string;
}

export interface PaygateCatalogue {
  coins: PaygateCoin[];
  availability: Record<string, PaygateNetworkStatus>;
  checkedAt: number;
}

export class PaygateError extends Error {
  code?: string;
  network?: string;
  reason?: string;

  constructor(message: string, detail?: { code?: string; network?: string; reason?: string }) {
    super(message);
    this.name = 'PaygateError';
    this.code = detail?.code;
    this.network = detail?.network;
    this.reason = detail?.reason;
  }
}

async function invoke<T>(body: Record<string, unknown>): Promise<T> {
  const { data, error } = await supabase.functions.invoke('paygate-proxy', { body });
  if (error) {
    const detail = await (error as { context?: Response }).context?.json?.().catch(() => null);
    throw new PaygateError(
      (detail && typeof detail.error === 'string' && detail.error) || error.message || 'Payment service unavailable.',
      detail && typeof detail === 'object'
        ? { code: detail.code, network: detail.network, reason: detail.reason }
        : undefined,
    );
  }
  const payload = data as T & { error?: string };
  if (payload && typeof payload.error === 'string') throw new Error(payload.error);
  return payload as T;
}

let coinCache: PaygateCatalogue | null = null;

export async function listPaygateCoins(force = false): Promise<PaygateCatalogue> {
  if (coinCache && !force) return coinCache;
  const res = await invoke<PaygateCatalogue>({ action: 'coins', refresh: force });
  const catalogue: PaygateCatalogue = {
    coins: res.coins || [],
    availability: res.availability || {},
    checkedAt: res.checkedAt || Date.now(),
  };
  coinCache = catalogue;
  return catalogue;
}


export interface PaygateQuote {
  amountCoin: number | null;
  rate: number | null;
}

export async function quotePaygate(id: string, amountUsd: number): Promise<PaygateQuote> {
  return invoke<PaygateQuote>({ action: 'quote', id, amountUsd });
}

export async function createPaygateAddress(params: {
  id: string;
  orderId: string;
  amountUsd: number;
}): Promise<PaygateAddress> {
  return invoke<PaygateAddress>({ action: 'address', ...params });
}

export interface PaygateHosted {
  token: string;
  url: string;
  amountUsd: number;
}

export async function createPaygateHosted(params: {
  orderId: string;
  amountUsd: number;
  currency?: string;
}): Promise<PaygateHosted> {
  return invoke<PaygateHosted>({ action: 'hosted', ...params });
}

export async function readPaymentStatus(orderId: string, userId: string): Promise<'pending' | 'completed' | 'failed' | null> {
  const { data } = await supabase
    .from('payment_logs')
    .select('status')
    .eq('session_id', orderId)
    .eq('user_id', userId)
    .order('created_at', { ascending: false })
    .limit(1)
    .maybeSingle();
  return (data?.status as 'pending' | 'completed' | 'failed' | undefined) ?? null;
}

export function formatCoinAmount(value: number | null, ticker: string): string {
  if (value === null || !Number.isFinite(value)) return '—';
  const digits = value >= 1 ? 4 : value >= 0.01 ? 6 : 8;
  return `${value.toFixed(digits).replace(/0+$/, '').replace(/\.$/, '')} ${ticker.toUpperCase()}`;
}
