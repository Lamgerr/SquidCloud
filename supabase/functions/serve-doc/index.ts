import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// Public, read-only docs endpoint. The apidoc bucket is private, so every read
// goes through here: fixed allowlist, GET/HEAD only, per-IP cap, CDN caching.
const ALLOWED = new Set([
  "api-docs-for-ai-agents.md",
  "api-docs-for-humans.md",
]);
const PER_IP_LIMIT = 60;
const WINDOW = "1 minute";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, OPTIONS",
};

let socketIp = "";
serve(async (req: Request, info?: { remoteAddr?: { hostname?: string } }) => {
  socketIp = info?.remoteAddr?.hostname ?? socketIp;
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
  if (req.method !== "GET" && req.method !== "HEAD") {
    return new Response("Method Not Allowed", { status: 405, headers: cors });
  }

  const url = new URL(req.url);
  const name = decodeURIComponent(url.pathname.split("/").filter(Boolean).pop() ?? "");
  if (!ALLOWED.has(name)) return new Response("Not Found", { status: 404, headers: cors });

  const ip = socketIp
    || (req.headers.get("cf-connecting-ip") ?? "").split(",")[0].trim()
    || (req.headers.get("x-forwarded-for") ?? "").split(",")[0].trim()
    || "unknown";

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: allowed } = await supabase.rpc("doc_fetch_allowed", {
    p_ip: ip,
    p_limit: PER_IP_LIMIT,
    p_window: WINDOW,
  });
  if (allowed === false) {
    return new Response(JSON.stringify({ error: "rate_limited" }), {
      status: 429,
      headers: { ...cors, "Content-Type": "application/json", "Retry-After": "60" },
    });
  }

  const { data: blob, error } = await supabase.storage.from("apidoc").download(name);
  if (error || !blob) return new Response("Not Found", { status: 404, headers: cors });

  void supabase.from("doc_fetch_log").insert({ ip, object_path: name });

  const body = req.method === "HEAD" ? null : await blob.arrayBuffer();
  return new Response(body, {
    status: 200,
    headers: {
      ...cors,
      "Content-Type": "text/markdown; charset=utf-8",
      "Cache-Control": "public, max-age=300, s-maxage=3600",
      "X-Content-Type-Options": "nosniff",
    },
  });
});
