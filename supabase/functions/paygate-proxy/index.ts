import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") as string;
const SUPABASE_ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") as string;
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") as string;

const API = (Deno.env.get("PAYGATE_API_ENDPOINT") || "").replace(/\/+$/, "");
const CALLBACK_BASE =
  Deno.env.get("PAYGATE_CALLBACK_URL") || `${SUPABASE_URL}/functions/v1/paygate-webhook`;
const CALLBACK_SECRET = Deno.env.get("PAYGATE_CALLBACK_SECRET") || "";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

/* One EVM address receives payouts for every EVM chain PayGate supports. */
const EVM_CHAINS = new Set([
  "eth", "erc20", "bep20", "arbitrum", "avax-c", "polygon", "bera", "base",
  "optimism", "linea", "monad", "arc", "robinhood",
]);

/* A payout wallet is read from the first PAYGATE_WALLET_* secret that exists,
   so a chain can be named however you naturally write it: BNB Smart Chain,
   BSC or BEP20 all resolve to the same secret. EVM chains fall back to the
   shared PAYGATE_WALLET_EVM address. */
const WALLET_ALIASES: Record<string, string[]> = {
  eth: ["ETHEREUM", "ETH", "ERC20"],
  erc20: ["ETHEREUM", "ETH", "ERC20"],
  bep20: ["BNB_SMART_CHAIN", "BSC", "BEP20", "BNB"],
  polygon: ["POLYGON", "POL", "MATIC"],
  arbitrum: ["ARBITRUM", "ARB"],
  "avax-c": ["AVALANCHE", "AVAX_C", "AVAX"],
  base: ["BASE"],
  optimism: ["OPTIMISM", "OP"],
  linea: ["LINEA"],
  monad: ["MONAD"],
  bera: ["BERACHAIN", "BERA"],
  arc: ["ARC"],
  robinhood: ["ROBINHOOD"],
  btc: ["BTC", "BITCOIN"],
  bch: ["BITCOINCASH", "BCH", "BITCOIN_CASH"],
  ltc: ["LTC", "LITECOIN"],
  doge: ["DOGE", "DOGECOIN"],
  zec: ["ZEC", "ZCASH"],
  xmr: ["XMR", "MONERO"],
  xrp: ["XRP"],
  ton: ["TON", "TONCOIN"],
  trc20: ["TRC20", "TRON", "TRX"],
  trx: ["TRC20", "TRON", "TRX"],
  sol: ["SOLANA", "SOL"],
};

/* API paths take the slash form for tokens (crypto/bep20/usdt/wallet.php);
   only the callback coin parameter uses the underscore form. */
const CHECKOUT_DOMAIN = Deno.env.get("PAYGATE_CHECKOUT_DOMAIN") || "squidcloud.vercel.app";

/* Hosted multi-coin mode keys, each backed by the first network that has a wallet. */
const HOSTED_WALLETS: Array<[string, ...string[]]> = [
  ["evm", "eth", "erc20", "bep20", "arbitrum", "polygon", "avax-c", "base", "optimism", "linea", "monad", "bera", "arc", "robinhood"],
  ["btc", "btc"],
  ["bitcoincash", "bch"],
  ["trc20", "trc20", "trx"],
  ["solana", "sol"],
  ["ton", "ton"],
  ["xrp", "xrp"],
  ["ltc", "ltc"],
  ["doge", "doge"],
  ["zec", "zec"],
  ["xmr", "xmr"],
];

/* Address minting is per network and PayGate turns networks on and off without
   notice (wallet.php answers 400 "Bad request method!" while fees/convert/info
   keep working). Probe each family's real ticker, retry once on failure, and
   keep the answer for a few minutes so the UI can list every coin truthfully
   and the catalogue heals itself once the gateway recovers. */
const HEALTH_TTL_MS = 5 * 60 * 1000;
const PROBE_COIN: Record<string, string> = {
  evm: "erc20/usdt",
  bnb: "bep20/usdt",
  trc20: "trc20/usdt",
  solana: "sol/sol",
  btc: "btc",
  bitcoincash: "bch",
  ltc: "ltc",
  doge: "doge",
  zec: "zec",
  xmr: "xmr",
  xrp: "xrp",
  ton: "ton/usdt",
};

export interface FamilyStatus {
  ok: boolean;
  checkedAt: number;
  reason: string;
}

let healthCache: { at: number; families: Record<string, FamilyStatus> } | null = null;

async function probeFamily(
  family: string,
  wallet: string,
  coin: string,
): Promise<FamilyStatus> {
  const callback = `${CALLBACK_BASE}?order=probe_${family}_${Date.now()}`;
  const url = `${API}/crypto/${coin}/wallet.php?address=${encodeURIComponent(wallet)}` +
    `&callback=${encodeURIComponent(callback)}&pending=1`;

  let reason = "Gateway did not return an address.";
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      const res = await fetch(url, { headers: { Accept: "application/json" } });
      const text = await res.text();
      if (res.ok && text.includes("address_in")) {
        return { ok: true, checkedAt: Date.now(), reason: "ok" };
      }
      reason = res.ok
        ? `Unexpected reply: ${text.slice(0, 60)}`
        : `Gateway answered ${res.status} ${text.slice(0, 60)}`.trim();
    } catch (error) {
      reason = error instanceof Error ? error.message : String(error);
    }
  }
  return { ok: false, checkedAt: Date.now(), reason };
}

const HEALTH_MIN_GAP_MS = 30 * 1000;

async function familyHealth(
  wallets: Record<string, string>,
  force = false,
): Promise<Record<string, FamilyStatus>> {
  const age = healthCache ? Date.now() - healthCache.at : Infinity;
  if (age < HEALTH_TTL_MS && !(force && age > HEALTH_MIN_GAP_MS)) {
    return healthCache!.families;
  }

  const families: Record<string, FamilyStatus> = {};
  await Promise.all(
    HOSTED_WALLETS.map(async ([family, ...networks]) => {
      const network = networks.find((candidate) => walletFor(candidate, wallets));
      const wallet = network ? walletFor(network, wallets) : "";
      const coin = PROBE_COIN[family];
      if (!wallet || !coin) {
        families[family] = {
          ok: false,
          checkedAt: Date.now(),
          reason: wallet ? `No probe coin for ${family}` : `No payout wallet for ${family}`,
        };
        return;
      }
      families[family] = await probeFamily(family, wallet, coin);
    }),
  );
  healthCache = { at: Date.now(), families };
  return families;
}

function familyOfNetwork(network: string): string {
  for (const [family, ...networks] of HOSTED_WALLETS) {
    if (networks.includes(network)) return family;
  }
  return network;
}

const PREFERRED = [
  "btc", "eth", "erc20/usdc", "erc20/usdt", "bep20/usdt", "bep20/usdc",
  "trc20/usdt", "sol/sol", "ltc", "xrp", "bch", "doge", "ton/usdt", "trx", "ton", "zec",
];

function walletFor(network: string, wallets: Record<string, string>): string | undefined {
  const names = WALLET_ALIASES[network] || [network.toUpperCase().replace(/-/g, "_")];
  for (const name of names) {
    const value = wallets[`PAYGATE_WALLET_${name}`];
    if (value) return value;
  }
  return EVM_CHAINS.has(network) ? wallets.PAYGATE_WALLET_EVM : undefined;
}

async function loadWallets(): Promise<Record<string, string>> {
  const wallets: Record<string, string> = {};

  for (const [key, value] of Object.entries(Deno.env.toObject())) {
    if (key.startsWith("PAYGATE_WALLET_") && value) wallets[key] = value.trim();
  }

  // system_config wins so a wallet can be rotated without a redeploy.
  const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
  const { data } = await supabase
    .from("system_config")
    .select("key, value")
    .like("key", "PAYGATE_WALLET_%");
  for (const row of data || []) {
    if (row.value) wallets[row.key] = String(row.value).trim();
  }
  return wallets;
}

async function signOrder(orderId: string): Promise<string> {
  if (!CALLBACK_SECRET) return "";
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(CALLBACK_SECRET),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(orderId));
  return Array.from(new Uint8Array(sig)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function upstream(path: string): Promise<Record<string, unknown>> {
  const res = await fetch(`${API}${path}`, { headers: { Accept: "application/json" } });
  const text = await res.text();
  if (!res.ok) throw new Error(`PayGate ${res.status}: ${text.slice(0, 160)}`);
  try {
    return JSON.parse(text);
  } catch {
    throw new Error(`PayGate returned non-JSON: ${text.slice(0, 160)}`);
  }
}

async function upstreamJson(path: string, payload: unknown): Promise<Record<string, unknown>> {
  const res = await fetch(`${API}${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify(payload),
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`PayGate ${res.status}: ${text.slice(0, 160)}`);
  try {
    return JSON.parse(text);
  } catch {
    throw new Error(`PayGate returned non-JSON: ${text.slice(0, 160)}`);
  }
}

async function callerId(req: Request): Promise<string | null> {
  const header = req.headers.get("Authorization") || "";
  if (!header) return null;
  const client = createClient(SUPABASE_URL, SUPABASE_ANON_KEY, {
    global: { headers: { Authorization: header } },
  });
  const { data, error } = await client.auth.getUser();
  if (error || !data.user) return null;
  return data.user.id;
}

function splitCoinId(id: string): [string, string] {
  const at = id.search(/[/_]/);
  return at === -1 ? [id, id] : [id.slice(0, at), id.slice(at + 1)];
}

function networkOf(id: string): string {
  return splitCoinId(id)[0];
}

function tickerOf(id: string): string {
  return splitCoinId(id)[1];
}

function parseOrder(orderId: string): { planId: string; billing: string } | null {
  const parts = orderId.split("_");
  if (parts.length < 3) return null;
  const billing = ["weekly", "monthly", "annual"].includes(parts[1]) ? parts[1] : "monthly";
  return { planId: parts[0], billing };
}

async function listCoins(wallets: Record<string, string>) {
  const raw = await upstream("/crypto/info.php");
  const coins: Array<Record<string, unknown>> = [];

  const push = (network: string, id: string, entry: Record<string, unknown>) => {
    if (!walletFor(network, wallets)) return;
    const ticker = String(entry.ticker || id).toLowerCase();
    coins.push({
      id,
      network,
      ticker,
      coin: entry.coin || ticker.toUpperCase(),
      logo: entry.logo || null,
      minimum: Number(entry.minimum_transaction_coin) || null,
    });
  };

  for (const [network, value] of Object.entries(raw)) {
    if (!value || typeof value !== "object") continue;
    const entry = value as Record<string, unknown>;
    if (entry.ticker) {
      push(network, String(entry.ticker).toLowerCase(), entry);
      continue;
    }
    for (const [ticker, nested] of Object.entries(entry)) {
      const coin = nested as Record<string, unknown>;
      if (coin && typeof coin === "object" && coin.ticker) {
        push(network, `${network}/${ticker}`, coin);
      }
    }
  }

  const rank = (id: string) => {
    const at = PREFERRED.indexOf(id);
    return at === -1 ? PREFERRED.length : at;
  };
  coins.sort(
    (a, b) => rank(String(a.id)) - rank(String(b.id)) || String(a.id).localeCompare(String(b.id)),
  );
  return coins;
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  const userId = await callerId(req);
  if (!userId) return json({ error: "Sign in to continue." }, 401);

  if (!API) return json({ error: "PAYGATE_API_ENDPOINT is not configured." }, 503);

  let body: Record<string, unknown> = {};
  try {
    body = await req.json();
  } catch {
    return json({ error: "Invalid JSON body." }, 400);
  }

  const action = String(body.action || "");

  try {
    const wallets = await loadWallets();

    if (action === "coins") {
      const coins = await listCoins(wallets);
      if (!coins.length) {
        return json({ coins: [], error: "No PayGate payout wallet is configured yet." });
      }
      const health = await familyHealth(wallets, body.refresh === true);
      const availability: Record<string, { ok: boolean; reason: string }> = {};
      for (const [family, status] of Object.entries(health)) {
        availability[family] = { ok: status.ok, reason: status.reason };
      }
      return json({
        coins: coins.map((coin) => ({
          ...coin,
          available: health[familyOfNetwork(String(coin.network))]?.ok === true,
        })),
        availability,
        checkedAt: healthCache?.at ?? Date.now(),
      });
    }

    if (action === "quote") {
      const id = String(body.id || "").toLowerCase();
      const amountUsd = Number(body.amountUsd);
      if (!/^[a-z0-9]+([/_-][a-z0-9.]+)?$/.test(id)) return json({ error: "Unsupported coin." }, 400);
      if (!Number.isFinite(amountUsd) || amountUsd <= 0 || amountUsd > 100000) {
        return json({ error: "Invalid amount." }, 400);
      }

      const conv = await upstream(`/crypto/${id}/convert.php?from=usd&value=${amountUsd}`);
      if (conv.status !== "success") {
        return json({ amountCoin: null, rate: null, error: "No rate for this coin right now." });
      }
      return json({ amountCoin: Number(conv.value_coin), rate: Number(conv.exchange_rate) });
    }

    if (action === "hosted") {
      const orderId = String(body.orderId || "");
      const amountUsd = Number(body.amountUsd);
      const currency = String(body.currency || "USD").toUpperCase();
      const order = parseOrder(orderId);

      if (!order) return json({ error: "Invalid order reference." }, 400);
      if (!Number.isFinite(amountUsd) || amountUsd < 1 || amountUsd > 100000) {
        return json({ error: "Invalid amount." }, 400);
      }

      const signature = await signOrder(orderId);
      const callback =
        `${CALLBACK_BASE}?order=${encodeURIComponent(orderId)}` + (signature ? `&t=${signature}` : "");

      // Hosted mode takes one wallet per network family, in PayGate's own key names.
      const payload: Record<string, string | number> = {
        fiat_amount: amountUsd,
        fiat_currency: currency,
        callback,
        domain: CHECKOUT_DOMAIN,
      };
      const health = await familyHealth(wallets);
      for (const [key, ...networks] of HOSTED_WALLETS) {
        if (!health[key]?.ok) continue;
        const wallet = networks.map((network) => walletFor(network, wallets)).find(Boolean);
        if (wallet) payload[key] = wallet;
      }
      if (!Object.keys(payload).some((key) => !["fiat_amount", "fiat_currency", "callback", "domain"].includes(key))) {
        return json({ error: "No coin can be paid right now. Please try again later." }, 503);
      }

      const created = await upstreamJson("/crypto/multi-hosted-wallet.php", payload);
      const token = String(created.payment_token || "");
      if (!token) throw new Error("PayGate did not return a payment token.");

      const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
      await supabase.from("payment_logs").insert({
        user_id: userId,
        plan: order.planId,
        plan_type: order.planId === "supporter-plus" ? "supporter-plus" : "supporter",
        billing_period: order.billing,
        amount_usd: amountUsd,
        currency,
        network: "multi",
        token: "hosted",
        session_id: orderId,
        status: "pending",
        description: "Awaiting crypto payment — hosted multi-coin page",
      });

      return json({
        token,
        amountUsd,
        // The hosted page must be served from our own domain (PayGate only
        // authorises registered checkout domains), and vercel.json proxies
        // /crypto/* through to the dedicated endpoint so its API calls resolve.
        url: `https://${CHECKOUT_DOMAIN}/crypto/hosted.php?payment_token=${token}&add_fees=1&domain=${CHECKOUT_DOMAIN}`,
      });
    }

    if (action === "address") {
      const id = String(body.id || "").toLowerCase();
      const orderId = String(body.orderId || "");
      const amountUsd = Number(body.amountUsd);
      const order = parseOrder(orderId);

      if (!/^[a-z0-9]+([/_-][a-z0-9.]+)?$/.test(id)) return json({ error: "Unsupported coin." }, 400);
      if (!order) return json({ error: "Invalid order reference." }, 400);
      if (!Number.isFinite(amountUsd) || amountUsd < 1 || amountUsd > 100000) {
        return json({ error: "Invalid amount." }, 400);
      }

      const network = networkOf(id);
      const wallet = walletFor(network, wallets);
      if (!wallet) {
        return json({ error: `No payout wallet configured for ${network.toUpperCase()}.` }, 503);
      }
      const signature = await signOrder(orderId);
      const callback =
        `${CALLBACK_BASE}?order=${encodeURIComponent(orderId)}` + (signature ? `&t=${signature}` : "");

      const mint = () =>
        upstream(
          `/crypto/${id}/wallet.php?address=${encodeURIComponent(wallet)}` +
            `&callback=${encodeURIComponent(callback)}&pending=1`,
        );

      // Health is advisory: always let the gateway answer for itself, then
      // report exactly what it said instead of refusing from cache.
      let created: Record<string, unknown>;
      try {
        created = await mint();
      } catch (first) {
        console.warn("PayGate mint failed, retrying once", first);
        try {
          created = await mint();
        } catch (second) {
          const family = familyOfNetwork(network);
          const reason = second instanceof Error ? second.message : String(second);
          if (healthCache) {
            healthCache.families[family] = { ok: false, checkedAt: Date.now(), reason };
          }
          return json({
            error: `${tickerOf(id).toUpperCase()} is not available at the gateway right now.`,
            code: "GATEWAY_PAUSED",
            network,
            reason,
          }, 503);
        }
      }
      const address = String(created.address_in || "");
      if (!address) throw new Error("PayGate did not return a receiving address.");

      let amountCoin: number | null = null;
      try {
        const conv = await upstream(`/crypto/${id}/convert.php?from=usd&value=${amountUsd}`);
        if (conv.status === "success") amountCoin = Number(conv.value_coin);
      } catch (e) {
        console.warn("PayGate convert failed", e);
      }

      const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
      await supabase.from("payment_logs").insert({
        user_id: userId,
        plan: order.planId,
        plan_type: order.planId === "supporter-plus" ? "supporter-plus" : "supporter",
        billing_period: order.billing,
        amount_usd: amountUsd,
        currency: "USD",
        network,
        token: id,
        session_id: orderId,
        status: "pending",
        description: `Awaiting crypto payment — ${id}`,
      });

      return json({
        id,
        network,
        ticker: tickerOf(id),
        coin: created.coin || null,
        address,
        amountUsd,
        amountCoin,
        qrUrl: `${API}/crypto/${id}/qrcode.php?address=${encodeURIComponent(address)}`,
      });
    }

    return json({ error: "Unknown action." }, 400);
  } catch (err) {
    console.error("paygate-proxy error", err);
    return json({ error: err instanceof Error ? err.message : "Payment provider error." }, 502);
  }
});
