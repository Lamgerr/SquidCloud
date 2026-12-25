import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { escapeHtml, sendEmail } from "../_shared/gmail-email.ts";

const INBOX = "bug+hellosquidcloud@gmail.com";
const MIN_DESCRIPTION = 12;
const MAX_DESCRIPTION = 4000;
const MAX_PAGE = 300;
const MAX_UA = 300;
const MAX_CONSOLE = 40;
const MAX_NETWORK = 60;
const MAX_DEVICE_KEYS = 24;
const WINDOW_HOUR_MS = 60 * 60 * 1000;
const WINDOW_DAY_MS = 24 * WINDOW_HOUR_MS;
const PER_USER_HOUR = 3;
const PER_USER_DAY = 10;
const PER_IP_HOUR = 5;

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") || "";
const SUPABASE_ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") || "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

/* Strips control characters and collapses the runaway whitespace a paste can
   carry, while leaving newlines intact for the description. */
function clean(value: unknown, max: number): string {
  if (typeof value !== "string") return "";
  return value
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, "")
    .replace(/[ \t]{2,}/g, " ")
    .replace(/\n{3,}/g, "\n\n")
    .trim()
    .slice(0, max);
}

interface Diagnostics {
  capturedAt: string;
  route: string;
  build: string | null;
  console: Array<{ level: string; message: string; at: string }>;
  network: Array<{ method: string; url: string; status: number | null; ms: number; at: string; error?: string }>;
  device: Record<string, string | number | boolean | null>;
}

/* Everything below came off a client, so it is capped, flattened and stripped
   of control characters before it is stored or mailed. */
function sanitizeDiagnostics(input: unknown): Diagnostics | null {
  if (!input || typeof input !== "object") return null;
  const raw = input as Record<string, unknown>;
  const list = <T>(value: unknown, limit: number): T[] => (Array.isArray(value) ? value.slice(-limit) : []);

  const consoleEntries = list<Record<string, unknown>>(raw.console, MAX_CONSOLE)
    .map((entry) => ({
      level: entry?.level === "warn" ? "warn" : "error",
      message: clean(entry?.message, 300),
      at: clean(entry?.at, 40),
    }))
    .filter((entry) => entry.message.length > 0);

  const network = list<Record<string, unknown>>(raw.network, MAX_NETWORK)
    .map((entry) => ({
      method: clean(entry?.method, 8).toUpperCase() || "GET",
      url: clean(entry?.url, 180),
      status: typeof entry?.status === "number" ? Math.trunc(entry.status) : null,
      ms: typeof entry?.ms === "number" ? Math.round(entry.ms) : 0,
      at: clean(entry?.at, 40),
      error: clean(entry?.error, 120) || undefined,
    }))
    .filter((entry) => entry.url.length > 0);

  const device: Record<string, string | number | boolean | null> = {};
  if (raw.device && typeof raw.device === "object") {
    for (const [key, value] of Object.entries(raw.device as Record<string, unknown>).slice(0, MAX_DEVICE_KEYS)) {
      if (!/^[a-zA-Z]{1,20}$/.test(key)) continue;
      device[key] = typeof value === "number" || typeof value === "boolean"
        ? value
        : value === null
          ? null
          : clean(value, 120);
    }
  }

  return {
    capturedAt: clean(raw.capturedAt, 40),
    route: clean(raw.route, 300),
    build: clean(raw.build, 40) || null,
    console: consoleEntries,
    network,
    device,
  };
}

function diagnosticsText(diagnostics: Diagnostics): string {
  const lines = [
    "— device —",
    ...Object.entries(diagnostics.device).map(([key, value]) => `${key}: ${value}`),
  ];
  if (diagnostics.console.length) {
    lines.push("", "— console (last errors and warnings) —");
    for (const entry of diagnostics.console) lines.push(`${entry.at} ${entry.level}: ${entry.message}`);
  }
  if (diagnostics.network.length) {
    lines.push("", "— failed requests —");
    for (const entry of diagnostics.network) {
      lines.push(`${entry.at} ${entry.method} ${entry.url} ${entry.status ?? entry.error ?? "failed"} (${entry.ms}ms)`);
    }
  }
  return lines.join("\n");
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

function clientIp(req: Request): string {
  const forwarded = req.headers.get("x-forwarded-for") || "";
  return forwarded.split(",")[0].trim().slice(0, 64) || "unknown";
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });
  if (req.method !== "POST") return json({ error: "Method not allowed." }, 405);

  const userId = await callerId(req);
  if (!userId) return json({ error: "Sign in to send a report." }, 401);

  let body: Record<string, unknown> = {};
  try {
    body = await req.json();
  } catch {
    return json({ error: "Invalid JSON body." }, 400);
  }

  const description = clean(body.description, MAX_DESCRIPTION);
  if (description.length < MIN_DESCRIPTION) {
    return json({ error: `Please describe the bug in at least ${MIN_DESCRIPTION} characters.` }, 400);
  }

  const page = clean(body.page, MAX_PAGE) || "unknown";
  const diagnostics = sanitizeDiagnostics(body.diagnostics);
  const userAgent = clean(req.headers.get("user-agent"), MAX_UA) || "unknown";
  const ip = clientIp(req);

  const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
  const since = (ms: number) => new Date(Date.now() - ms).toISOString();

  const [{ count: userHour }, { count: userDay }, { count: ipHour }] = await Promise.all([
    supabase.from("bug_reports").select("id", { count: "exact", head: true })
      .eq("user_id", userId).gte("created_at", since(WINDOW_HOUR_MS)),
    supabase.from("bug_reports").select("id", { count: "exact", head: true })
      .eq("user_id", userId).gte("created_at", since(WINDOW_DAY_MS)),
    supabase.from("bug_reports").select("id", { count: "exact", head: true })
      .eq("ip", ip).gte("created_at", since(WINDOW_HOUR_MS)),
  ]);

  if ((userHour || 0) >= PER_USER_HOUR || (ipHour || 0) >= PER_IP_HOUR) {
    return json({ error: "You have sent several reports already. Please wait an hour." }, 429);
  }
  if ((userDay || 0) >= PER_USER_DAY) {
    return json({ error: "Daily report limit reached. Email support if it is urgent." }, 429);
  }

  const { data: inserted, error: insertError } = await supabase
    .from("bug_reports")
    .insert({
      user_id: userId,
      description,
      page,
      user_agent: userAgent,
      ip,
      status: "new",
      build: diagnostics?.build ?? null,
      diagnostics,
    })
    .select("id")
    .single();

  if (insertError) {
    console.error("bug_reports insert failed", insertError.message);
    return json({ error: "Could not record the report." }, 500);
  }

  const { data: profile } = await supabase
    .from("profiles")
    .select("email, display_name")
    .eq("id", userId)
    .maybeSingle();

  const reporter = profile?.email || "unknown";
  const reporterName = profile?.display_name || "—";
  const subject = `Bug report — ${page} — ${reporter}`;
  const textBody = [
    `Reporter: ${reporter} (${reporterName})`,
    `User id: ${userId}`,
    `Page: ${page}`,
    `Report id: ${inserted?.id}`,
    `Time: ${new Date().toISOString()}`,
    `IP: ${ip}`,
    `User agent: ${userAgent}`,
    `Build: ${diagnostics?.build ?? "unknown"}`,
    "",
    description,
    "",
    diagnostics ? diagnosticsText(diagnostics) : "No diagnostics attached.",
  ].join("\n");

  const htmlBody = `<div style="font-family:system-ui,-apple-system,Segoe UI,sans-serif;font-size:14px;line-height:1.6;color:#111">
  <p style="margin:0 0 12px"><strong>New bug report</strong></p>
  <table cellpadding="0" cellspacing="0" style="border-collapse:collapse;margin:0 0 16px">
    <tr><td style="padding:2px 12px 2px 0;color:#666">Reporter</td><td>${escapeHtml(reporter)} (${escapeHtml(reporterName)})</td></tr>
    <tr><td style="padding:2px 12px 2px 0;color:#666">User id</td><td>${escapeHtml(userId)}</td></tr>
    <tr><td style="padding:2px 12px 2px 0;color:#666">Page</td><td>${escapeHtml(page)}</td></tr>
    <tr><td style="padding:2px 12px 2px 0;color:#666">Report id</td><td>${escapeHtml(String(inserted?.id || ""))}</td></tr>
    <tr><td style="padding:2px 12px 2px 0;color:#666">Build</td><td>${escapeHtml(diagnostics?.build ?? "unknown")}</td></tr>
    <tr><td style="padding:2px 12px 2px 0;color:#666">User agent</td><td>${escapeHtml(userAgent)}</td></tr>
  </table>
  <div style="white-space:pre-wrap;border-left:3px solid #ddd;padding:8px 0 8px 12px">${escapeHtml(description)}</div>
  ${diagnostics ? `<pre style="margin:16px 0 0;padding:12px;background:#f6f6f6;border-radius:6px;font-size:12px;line-height:1.55;white-space:pre-wrap;word-break:break-word">${escapeHtml(diagnosticsText(diagnostics))}</pre>` : ""}
</div>`;

  let delivered = true;
  try {
    await sendEmail(INBOX, subject, textBody, htmlBody);
  } catch (error) {
    delivered = false;
    console.error("bug report email failed", String(error).slice(0, 200));
  }

  await supabase.from("bug_reports").update({ status: delivered ? "sent" : "mail_failed" })
    .eq("id", inserted?.id);

  if (!delivered) {
    return json({ error: "Report saved but the mail relay failed. We still have it." }, 502);
  }

  return json({ ok: true, id: inserted?.id });
});
