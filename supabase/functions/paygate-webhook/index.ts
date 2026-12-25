import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { verifyPaygateSignature } from "../_shared/paygate-signature.ts";
import { sendSignal } from "../_shared/signals.ts";
import {
  sendEmail,
  buildReceiptEmailHtml,
  buildWelcomeEmailHtml,
} from "../_shared/gmail-email.ts";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") as string;
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") as string;
const CALLBACK_SECRET = Deno.env.get("PAYGATE_CALLBACK_SECRET") || "";
const CALLBACK_BASE = (Deno.env.get("PAYGATE_CALLBACK_URL") || "").split("?")[0];

const OK = () => new Response("ok", { status: 200, headers: { "Content-Type": "text/plain" } });

function displayName(profile: Record<string, unknown> | null): string {
  if (!profile) return "there";
  return String(profile.display_name || profile.full_name || profile.username || "there");
}

function expiryFor(billing: string): string {
  const now = Date.now();
  const days = billing === "weekly" ? 7 : billing === "annual" ? 365 : 30;
  return new Date(now + days * 86_400_000).toISOString();
}

function parseOrder(orderId: string): { planId: string; billing: string; userId: string } | null {
  const parts = orderId.split("_");
  if (parts.length < 3) return null;
  const billing = ["weekly", "monthly", "annual"].includes(parts[1]) ? parts[1] : "monthly";
  const start = parts[1] === billing ? 2 : 1;
  const userId = parts.slice(start, -1).join("_");
  if (!userId) return null;
  return { planId: parts[0], billing, userId };
}

async function verify(orderId: string, signature: string): Promise<boolean> {
  // Fail closed once the shared secret is configured.
  if (!CALLBACK_SECRET) return true;
  if (!signature) return false;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(CALLBACK_SECRET),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const mac = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(orderId));
  const expected = Array.from(new Uint8Array(mac))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
  if (expected.length !== signature.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) diff |= expected.charCodeAt(i) ^ signature.charCodeAt(i);
  return diff === 0;
}

serve(async (req) => {
  const url = new URL(req.url);
  const params = url.searchParams;

  const orderId = params.get("order") || params.get("order_id") || "";
  const orderSignature = params.get("t") || params.get("sig") || "";
  const pending = params.get("pending") === "1";
  const txHash = params.get("txid_in") || "";
  const coin = params.get("coin") || "";
  const valueCoin = params.get("value_coin") || "";
  // PayGate reports token tickers as bep20_usdt; API paths use bep20/usdt.
  const coinId = coin.replace("_", "/");
  const network = coinId.split("/")[0];

  if (!orderId) return new Response("missing order", { status: 400 });
  if (!(await verify(orderId, orderSignature))) {
    console.warn("paygate-webhook: bad signature for", orderId);
    return new Response("forbidden", { status: 403 });
  }

  // PayGate's own signature is the proof that the request came from them. It
  // covers the exact URL they called, so it has to be rebuilt from our own
  // callback base plus the raw query string, never from parsed params.
  const paygateSignature = req.headers.get("x-paygate-signature");
  if (paygateSignature && CALLBACK_BASE) {
    const keyId = req.headers.get("x-paygate-key-id") || "v1";
    const ok = await verifyPaygateSignature(`${CALLBACK_BASE}${url.search}`, paygateSignature, keyId);
    if (!ok) {
      console.warn("paygate-webhook: PayGate signature rejected for", orderId, "key", keyId);
      return new Response("forbidden", { status: 403 });
    }
  }

  const order = parseOrder(orderId);
  if (!order) return new Response("bad order", { status: 400 });

  const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
  const planType = order.planId === "supporter-plus" ? "supporter-plus" : "supporter";

  const { data: rows } = await supabase
    .from("payment_logs")
    .select("id, status, amount_usd")
    .eq("session_id", orderId)
    .order("created_at", { ascending: false })
    .limit(5);

  const existing = rows?.find((r) => r.status === "completed") || rows?.[0] || null;
  if (existing?.status === "completed") return OK();

  const amountUsd = Number(existing?.amount_usd) || 0;

  if (pending) {
    if (!existing) {
      await supabase.from("payment_logs").insert({
        user_id: order.userId,
        plan: order.planId,
        plan_type: planType,
        billing_period: order.billing,
        amount_usd: amountUsd,
        currency: "USD",
        network,
        token: coinId,
        tx_hash: txHash,
        session_id: orderId,
        status: "pending",
        description: `Crypto payment seen on chain — ${valueCoin} ${coin}`,
      });
    }
    return OK();
  }

  const now = new Date().toISOString();
  const expiresAt = expiryFor(order.billing);

  await supabase
    .from("profiles")
    .update({
      is_premium: true,
      tier: planType,
      subscription_starts_at: now,
      subscription_expires_at: expiresAt,
      updated_at: now,
    })
    .eq("id", order.userId);

  if (existing) {
    await supabase
      .from("payment_logs")
      .update({
        status: "completed",
        paid_at: now,
        tx_hash: txHash,
        network,
        token: coinId,
        description: `Payment completed — ${planType} ${order.billing} (${valueCoin} ${coin})`,
      })
      .eq("id", existing.id);
  } else {
    await supabase.from("payment_logs").insert({
      user_id: order.userId,
      plan: order.planId,
      plan_type: planType,
      billing_period: order.billing,
      amount_usd: amountUsd,
      currency: "USD",
      network,
      token: coinId,
      tx_hash: txHash,
      session_id: orderId,
      paid_at: now,
      status: "completed",
      description: `Payment completed — ${planType} ${order.billing} (${valueCoin} ${coin})`,
    });
  }

  await supabase.from("subscription_events").insert({
    user_id: order.userId,
    event_type: "purchased",
    plan_type: planType,
    billing_period: order.billing,
    metadata: {
      plan_id: order.planId,
      amount: amountUsd,
      tx_hash: txHash,
      coin,
      value_coin: valueCoin,
      session_id: orderId,
      expires_at: expiresAt,
    },
  });

  const [profileRow, authUser] = await Promise.all([
    supabase.from("profiles").select("username, display_name, full_name, email").eq("id", order.userId).maybeSingle(),
    supabase.auth.admin.getUserById(order.userId),
  ]);
  const recipient = profileRow.data?.email || authUser.data?.user?.email || "";
  const planName = planType === "supporter-plus" ? "Supporter+" : "Supporter";

  if (recipient) {
    const username = displayName(profileRow.data as Record<string, unknown> | null);
    try {
      await sendEmail(
        recipient,
        `Your ${planName} subscription is now active`,
        `Hi ${username}, thank you for choosing SquidCloud. Your ${planName} subscription is active until ${expiresAt}.`,
        buildWelcomeEmailHtml(planType, username, expiresAt, order.billing),
      );
    } catch (e) {
      console.error("welcome email failed", e);
    }
    try {
      await sendEmail(
        recipient,
        `Receipt for your ${planName} plan`,
        `Payment received. Transaction ${txHash}.`,
        buildReceiptEmailHtml({
          username,
          userId: order.userId,
          planType,
          billingPeriod: order.billing,
          startsAt: now,
          expiresAt,
          amount: amountUsd,
          currency: "USD",
          txHash,
          paymentMode: "crypto",
        }),
      );
    } catch (e) {
      console.error("receipt email failed", e);
    }
  }

  void sendSignal({
    service_id: "cloudbliss",
    user_id: order.userId,
    type: "payment_success",
    severity: "info",
    title: "Payment successful",
    body: `Your ${planType} ${order.billing} plan is now active.`,
    link: "/dashboard",
    idempotency_key: `payment_success:${orderId}`,
  });

  console.log(`paygate-webhook: credited ${order.userId} for ${orderId} (${coin} ${valueCoin})`);
  return OK();
});
