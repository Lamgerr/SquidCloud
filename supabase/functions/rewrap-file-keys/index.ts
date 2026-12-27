import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// Moves escrowed file keys from the service-role-derived master key to the
// independent SQUIDVEIL_MASTER_KEY. Idempotent and dry-run first: a row already
// wrapped under the env key is counted as already_v2 and skipped.

const encoder = new TextEncoder();
const decoder = new TextDecoder();
const TOKEN = Deno.env.get("REWRAP_TOKEN") || Deno.env.get("BACKFILL_TOKEN") || "";

const fromHex = (hex: string): Uint8Array => {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  return out;
};
const toHex = (bytes: Uint8Array): string =>
  Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
const b64 = (bytes: Uint8Array): string => btoa(String.fromCharCode(...bytes));
const unb64 = (s: string): Uint8Array => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));

async function sha256Hex(data: Uint8Array): Promise<string> {
  return toHex(new Uint8Array(await crypto.subtle.digest("SHA-256", data)));
}
async function hmacSha256Hex(key: Uint8Array, data: string): Promise<string> {
  const k = await crypto.subtle.importKey("raw", key, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return toHex(new Uint8Array(await crypto.subtle.sign("HMAC", k, encoder.encode(data))));
}
const envMaster = (): Uint8Array | null => {
  const raw = Deno.env.get("SQUIDVEIL_MASTER_KEY");
  return raw && /^[0-9a-f]{64}$/i.test(raw) ? fromHex(raw) : null;
};
const derivedMaster = async (serviceKey: string) =>
  fromHex(await sha256Hex(encoder.encode("squidveil-master-v1:" + serviceKey)));

async function kekFrom(master: Uint8Array): Promise<Uint8Array> {
  return fromHex(await hmacSha256Hex(master, "file-key-vault-v1"));
}

async function unwrap(wrapped: string, iv: string, key: Uint8Array): Promise<string> {
  const k = await crypto.subtle.importKey("raw", key, { name: "AES-GCM" }, false, ["decrypt"]);
  const pt = await crypto.subtle.decrypt({ name: "AES-GCM", iv: unb64(iv) }, k, unb64(wrapped));
  return decoder.decode(pt);
}

async function wrap(plaintext: string, key: Uint8Array): Promise<{ wrapped: string; iv: string }> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const k = await crypto.subtle.importKey("raw", key, { name: "AES-GCM" }, false, ["encrypt"]);
  const ct = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, k, encoder.encode(plaintext));
  return { wrapped: b64(new Uint8Array(ct)), iv: b64(iv) };
}

const constantTimeEq = (a: string, b: string): boolean => {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
};

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204 });
  const json = (body: unknown, status = 200) =>
    new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

  let body: {
    token?: string;
    dry_run?: boolean;
    batch?: number;
    max_rows?: number;
    cursor?: string | null;
  } = {};
  try { body = await req.json(); } catch { /* ignore */ }
  if (!TOKEN || !body.token || !constantTimeEq(body.token, TOKEN)) return json({ error: "forbidden" }, 403);

  const master = envMaster();
  if (!master) {
    // Without the env key there is nothing to migrate to; refuse rather than
    // silently rewrite rows with the legacy key and label them v2.
    return json({ error: "SQUIDVEIL_MASTER_KEY is not set or malformed" }, 412);
  }

  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const supabase = createClient(Deno.env.get("SUPABASE_URL")!, serviceKey);
  const envKek = await kekFrom(master);
  const legacyKek = await kekFrom(await derivedMaster(serviceKey));

  // The edge worker is CPU capped: a full 2,460-row pass dies mid-flight. Work
  // is therefore resumable by file_id cursor, with a hard cap per invocation.
  const dryRun = body.dry_run !== false;
  const batch = Math.min(Math.max(body.batch ?? 100, 1), 200);
  const maxRows = Math.min(Math.max(body.max_rows ?? 200, 1), 400);
  const stats = { scanned: 0, already_v2: 0, would_rewrap: 0, rewrapped: 0, unreadable: 0, failed: 0 };
  let cursor: string | null = body.cursor ?? null;
  let lastSeen: string | null = cursor;
  let exhausted = false;

  while (stats.scanned < maxRows && !exhausted) {
    let query = supabase
      .from("file_key_vault")
      .select("file_id, wrapped_key, iv, key_version")
      .order("file_id", { ascending: true })
      .limit(batch);
    if (cursor) query = query.gt("file_id", cursor);

    const { data: rows, error } = await query;
    if (error) return json({ error: "read failed", detail: error.message }, 500);
    if (!rows || rows.length === 0) break;
    if (rows.length < batch) exhausted = true;

    for (const row of rows) {
      lastSeen = row.file_id;
      stats.scanned++;
      let plain: string | null = null;
      try { plain = await unwrap(row.wrapped_key, row.iv, envKek); } catch { plain = null; }

      if (plain) {
        stats.already_v2++;
        if (!dryRun && row.key_version !== 2) {
          await supabase.from("file_key_vault").update({ key_version: 2 }).eq("file_id", row.file_id);
        }
        continue;
      }

      let legacyPlain: string | null = null;
      try { legacyPlain = await unwrap(row.wrapped_key, row.iv, legacyKek); } catch { legacyPlain = null; }
      if (!legacyPlain) { stats.unreadable++; continue; }

      if (dryRun) { stats.would_rewrap++; continue; }

      try {
        const next = await wrap(legacyPlain, envKek);
        const check = await unwrap(next.wrapped, next.iv, envKek);
        if (check !== legacyPlain) throw new Error("roundtrip mismatch");
        const { error: updErr } = await supabase
          .from("file_key_vault")
          .update({ wrapped_key: next.wrapped, iv: next.iv, key_version: 2 })
          .eq("file_id", row.file_id);
        if (updErr) throw new Error(updErr.message);
        stats.rewrapped++;
      } catch {
        stats.failed++;
      }
    }

    cursor = lastSeen;
  }

  return json({ ok: true, dry_run: dryRun, ...stats, next_cursor: lastSeen, done: exhausted });
});
