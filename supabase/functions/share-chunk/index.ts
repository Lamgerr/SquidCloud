import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(payload: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

interface SharedChunk {
  path: string;
  repo?: string;
  bucket?: string;
  clusterId?: string;
}

/** Share tags are JSON strings inside a JSON array, sometimes double encoded. */
function collectChunks(value: unknown, out: SharedChunk[], depth = 0): void {
  if (depth > 8 || value == null) return;
  if (typeof value === "string") {
    const text = value.trim();
    if (text.startsWith("{") || text.startsWith("[")) {
      try { collectChunks(JSON.parse(text), out, depth + 1); } catch { /* not json */ }
    }
    return;
  }
  if (Array.isArray(value)) {
    for (const item of value) collectChunks(item, out, depth + 1);
    return;
  }
  if (typeof value !== "object") return;
  const row = value as Record<string, unknown>;
  if (typeof row.path === "string" && row.path) {
    out.push({
      path: row.path,
      repo: typeof row.repo === "string" ? row.repo : undefined,
      bucket: typeof row.bucket === "string" ? row.bucket : undefined,
      clusterId: typeof row.clusterId === "string" ? row.clusterId : undefined,
    });
  }
  for (const child of Object.values(row)) collectChunks(child, out, depth + 1);
}

function chunkMatches(
  chunk: SharedChunk,
  path: string,
  repo?: string,
  bucket?: string,
  clusterId?: string,
): boolean {
  if (chunk.path !== path) return false;
  if (repo && chunk.repo && chunk.repo !== repo) return false;
  if (bucket && chunk.bucket && chunk.bucket !== bucket) return false;
  if (clusterId && chunk.clusterId && chunk.clusterId !== clusterId) return false;
  return true;
}

/**
 * Anonymous share chunk resolver. It validates the share and proves the
 * requested object belongs to the shared file/folder, then asks the internal
 * storage cluster to sign the read as the owner. The cluster itself stays
 * behind its JWT/PREL gate; only this path-aware endpoint is public.
 */
serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });
  if (req.method !== "POST") return jsonResponse({ error: "Method not allowed" }, 405);

  let body: any;
  try { body = await req.json(); } catch { return jsonResponse({ error: "Invalid JSON" }, 400); }
  const shareId = typeof body?.shareId === "string" ? body.shareId : "";
  const path = typeof body?.path === "string" ? body.path : "";
  if (!shareId || !path) return jsonResponse({ error: "shareId and path are required" }, 400);

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceKey) return jsonResponse({ error: "Server configuration error" }, 500);
  const admin = createClient(supabaseUrl, serviceKey);

  const { data: access, error: accessError } = await admin.rpc("check_share_access", {
    p_share_id: shareId,
    p_password: typeof body.password === "string" ? body.password : null,
    p_country: typeof body.country === "string" ? body.country : null,
    p_device_fingerprint: typeof body.deviceFingerprint === "string" ? body.deviceFingerprint : null,
  });
  if (accessError) return jsonResponse({ error: accessError.message }, 500);
  if (!access?.allowed) return jsonResponse({ error: access?.reason || "access_denied" }, 403);
  if (access.view_only) return jsonResponse({ error: "This link is view only" }, 403);

  const { data: share, error: shareError } = await admin
    .from("shares")
    .select("file_id, folder_id, is_active, expires_at")
    .eq("share_id", shareId)
    .maybeSingle();
  if (shareError) return jsonResponse({ error: shareError.message }, 500);
  if (!share || share.is_active === false) return jsonResponse({ error: "This share is no longer active" }, 403);
  if (share.expires_at && new Date(share.expires_at).getTime() <= Date.now()) {
    return jsonResponse({ error: "This share has expired" }, 403);
  }

  const fileColumns = "id, user_id, tags, storage_path, parent_folder, is_deleted";
  let files: any[] = [];
  let ownerId = "";
  if (share.file_id) {
    const { data: file } = await admin.from("files").select(fileColumns).eq("id", share.file_id).maybeSingle();
    if (!file || file.is_deleted) return jsonResponse({ error: "File not found" }, 404);
    files = [file];
    ownerId = file.user_id || "";
  } else if (share.folder_id) {
    const { data: folder } = await admin
      .from("folders")
      .select("id, path, user_id")
      .eq("id", share.folder_id)
      .maybeSingle();
    if (!folder) return jsonResponse({ error: "Folder not found" }, 404);
    ownerId = folder.user_id || "";
    const { data: folderFiles } = await admin
      .from("files")
      .select(fileColumns)
      .eq("user_id", folder.user_id)
      .eq("parent_folder", folder.path)
      .eq("is_deleted", false)
      .limit(1000);
    files = folderFiles || [];
  } else {
    return jsonResponse({ error: "This share has no file" }, 403);
  }
  if (!ownerId || files.length === 0) return jsonResponse({ error: "File not found" }, 404);

  const repo = typeof body.repo === "string" ? body.repo : undefined;
  const bucket = typeof body.bucket === "string" ? body.bucket : undefined;
  const clusterId = typeof body.clusterId === "string" ? body.clusterId : undefined;
  let allowed = false;
  for (const file of files) {
    const chunks: SharedChunk[] = [];
    collectChunks(file.tags, chunks);
    if (chunks.some((chunk) => chunkMatches(chunk, path, repo, bucket, clusterId))) {
      allowed = true;
      break;
    }
    if (file.storage_path === path && (!repo || repo === "b2")) {
      allowed = true;
      break;
    }
  }
  if (!allowed) return jsonResponse({ error: "That object is not part of this share" }, 403);

  // The cluster keeps its JWT/PREL gate; the service bearer is an internal
  // function-to-function call, and the owner id lets it resolve private buckets.
  const clusterRes = await fetch(`${supabaseUrl}/functions/v1/squidcloud-cluster`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${serviceKey}`,
      apikey: serviceKey,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      action: "download",
      path,
      repo: repo || "b2",
      clusterId,
      bucket,
      shareId,
      userId: ownerId,
    }),
  });
  const text = await clusterRes.text();
  if (!clusterRes.ok) {
    return new Response(text, {
      status: clusterRes.status,
      headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
    });
  }
  return new Response(text, {
    status: 200,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
});
