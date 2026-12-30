import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { getIpIntel } from "../_shared/net-intel.ts";
import { clientIp } from "../_shared/client-ip.ts";

// Pre-signup gate. Runs before auth.signUp, so it must stay callable without a
// session; the per-IP decision cap is what keeps it from being a free oracle.
// Denies: disposable mail, duplicate identities, VPN/proxy, hosting IPs, and
// geo-fenced regions. Every decision is recorded for later KZA scoring.

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const EMAIL_RE = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;
const DECISIONS_PER_IP = 20;
const DECISION_WINDOW = "10 minutes";

let socketIp = "";

serve(async (req: Request, info?: { remoteAddr?: { hostname?: string } }) => {
  socketIp = info?.remoteAddr?.hostname ?? socketIp;
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  const json = (body: unknown, status = 200) =>
    new Response(JSON.stringify(body), { status, headers: { ...CORS, "Content-Type": "application/json" } });

  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const ip = clientIp(req, socketIp);

  let email = "";
  try {
    const body = await req.json();
    email = String(body?.email ?? "").trim().toLowerCase();
  } catch {
    return json({ error: "invalid_body" }, 400);
  }
  if (!EMAIL_RE.test(email)) return json({ allowed: false, reasons: ["invalid_email"] }, 200);

  const { count } = await supabase
    .from("kza_signup_decisions")
    .select("id", { head: true, count: "exact" })
    .eq("ip", ip)
    .gt("created_at", new Date(Date.now() - 10 * 60 * 1000).toISOString());
  if ((count ?? 0) >= DECISIONS_PER_IP) {
    return json({ allowed: false, reasons: ["rate_limited"] }, 429);
  }

  const { data: settings } = await supabase.from("kza_settings").select("key, value");
  const flag = (key: string, fallback: boolean): boolean => {
    const row = (settings ?? []).find((s: { key: string }) => s.key === key);
    if (!row) return fallback;
    const raw = row.value;
    return typeof raw === "boolean" ? raw : String(raw).replace(/"/g, "") === "true";
  };

  const domain = email.split("@")[1] ?? "";
  const reasons: string[] = [];
  let score = 0;

  const { data: blocked } = await supabase
    .from("kza_blocked_email_domains")
    .select("domain")
    .in("domain", [domain, domain.split(".").slice(-2).join(".")])
    .limit(1);
  if ((blocked ?? []).length > 0) {
    reasons.push("disposable_email");
    score += 100;
  }

  const { data: taken } = await supabase.rpc("kza_email_taken", { p_email: email });
  if (taken === true) {
    reasons.push("duplicate_identity");
    score += 80;
  }

  const intel = await getIpIntel(supabase, ip);
  if (intel.is_proxy && flag("vpn_block", true)) {
    reasons.push("vpn_or_proxy");
    score += 100;
  }
  if (intel.is_hosting && flag("datacenter_block", true)) {
    reasons.push("datacenter_ip");
    score += 60;
  }

  // Only the resolved IP-intel country is trusted. cf-ipcountry is a client
  // header on this runtime and must not be able to pick an allowed region.
  const country = intel.country;
  if (country) {
    const { data: geo } = await supabase.rpc("kza_geo_evaluate", { p_country: country, p_context: "signup" });
    if (geo?.blocked === true) {
      reasons.push("region_blocked");
      score += 100;
    }
  }

  const emailHash = (await supabase.rpc("kza_email_norm_hash", { p_email: email }))?.data ?? null;

  // Only hard bans stop a signup. Shadow bans stay invisible on purpose: they
  // degrade quietly in sentinel rather than telling an abuser they were caught.
  const hasHardBan = async (entityType: string, value: string | null) => {
    if (!value) return false;
    const { data } = await supabase
      .from("kza_banned_entities")
      .select("id")
      .eq("is_active", true)
      .eq("shadow", false)
      .eq("entity_type", entityType)
      .eq("entity_value", value)
      .or("banned_until.is.null,banned_until.gt.now()")
      .limit(1);
    return (data?.length ?? 0) > 0;
  };

  if ((await hasHardBan("IP", ip)) || (await hasHardBan("EMAIL", emailHash))) {
    reasons.push("banned_entity");
    score = 100;
  }

  const allowed = reasons.length === 0;

  if (!emailHash) {
    return json({ allowed: false, reasons: ["guard_unavailable"] }, 503);
  }

  const { error: decisionError } = await supabase.from("kza_signup_decisions").insert({
    email_hash: emailHash,
    email_domain: domain,
    ip,
    country,
    allow: allowed,
    score,
    reasons,
  });

  // The auth.users trigger requires this row for an allowed signup. Never
  // return allowed when the decision was not durably recorded.
  if (decisionError) {
    console.error("[signup-guard] decision insert failed", decisionError.message);
    return json({ allowed: false, reasons: ["guard_unavailable"] }, 503);
  }

  return json({
    allowed,
    reasons,
    score,
    country,
    intel: { hosting: intel.is_hosting, proxy: intel.is_proxy, source: intel.source },
  });
});
