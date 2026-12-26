import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { AwsClient } from "npm:aws4fetch";
import { withPrelGateway } from "../_shared/kza-prel.ts";
import { getProviderCredentials } from "../_shared/provider-vault.ts";
import { swkCheckUploadBan, swkVerifyToken } from "../_shared/swk-verify.ts";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-upload-chunkindex, x-upload-chunkcount, x-upload-totalchunks, x-upload-filename, x-upload-filetype, x-upload-totalsize, x-upload-userid, x-upload-path, x-upload-repo, x-upload-nodeid",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS, PUT, DELETE",
};

function jsonResponse(payload: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
  });
}

const createErrorResponse = (message: string, status = 500, details?: any) => {
  return jsonResponse(
    { error: message, ...(details !== undefined ? { details: JSON.stringify(details) } : {}) },
    status
  );
};

interface B2Cluster {
  id: string;
  client: AwsClient;
  endpoint: string;
  bucket: string;
  displayName: string;
  kind: "env" | "admin" | "user";
  ownerId?: string;
  limitBytes?: number | null;
  usedBytes?: number;
  // Read-only clusters (e.g. a full bucket) stay resolvable for downloads
  // but are skipped by upload rotation. Set via B2_ENV_READONLY=true.
  readOnly?: boolean;
}

// ============================================================
// BUCKET LOADING — env bucket + admin buckets + user buckets
// ============================================================

function getEndpointForProvider(providerType: string, customEndpoint?: string): string {
  if (customEndpoint) return customEndpoint;
  switch (providerType) {
    case 'tebi': return 'https://s3.tebi.io';
    case 'backblaze':
    case 'b2': return 'https://s3.us-east-0.backblazeb2.com';
    case 'wasabi': return 'https://s3.us-east-2.wasabisys.com';
    default: return '';
  }
}

// Sanity-check a bucket before it's used for signing. A dead key, a bucket
// name/region mismatch, or a broken endpoint 403s on every upload — so it
// must be skipped instead of rotated into.
async function isClusterHealthy(cluster: B2Cluster): Promise<boolean> {
  try {
    const controller = new AbortController();
    const t = setTimeout(() => controller.abort(), 8000);
    const res = await fetch(`${cluster.endpoint.replace(/\/$/, '')}/${cluster.bucket}`, {
      method: 'HEAD',
      signal: controller.signal,
    });
    clearTimeout(t);
    // 200 = bucket exists and is reachable. 403 can also mean "reachable,
    // wrong credentials" — those are auth errors, not dead-bucket errors.
    return res.ok || res.status === 403;
  } catch {
    return false; // DNS/timeout/TLS failure — definitely dead
  }
}

async function loadAllBuckets(
  supabase: any,
  userId?: string
): Promise<B2Cluster[]> {
  const clusters: B2Cluster[] = [];
  const seen = new Set<string>();
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";

  // 1. Env-main bucket (always available, backwards compatible)
  const envKeyId = Deno.env.get("B2_ACCESS_KEY_ID");
  const envAppKey = Deno.env.get("B2_SECRET_ACCESS_KEY");
  if (envKeyId && envAppKey) {
    const bucketName = Deno.env.get("B2_BUCKET_NAME");
    const envEndpoint = Deno.env.get("B2_ENDPOINT")!;
    // Region must match the endpoint's region or S3 signatures 403. Derive
    // it from the endpoint hostname (s3.<region>.backblazeb2.com) instead of
    // trusting a stale env default.
    const endpointRegion = (() => {
      try {
        const host = new URL(envEndpoint).hostname;
        const m = host.match(/^s3\.([^.]+)\./);
        return m ? m[1] : null;
      } catch {
        return null;
      }
    })();
    const envRegion = Deno.env.get("B2_REGION") || endpointRegion || "us-east-005";
    if (bucketName && !seen.has(bucketName)) {
      clusters.push({
        id: "env_main",
        client: new AwsClient({
          accessKeyId: envKeyId,
          secretAccessKey: envAppKey,
          region: envRegion,
          service: "s3",
        }),
        endpoint: envEndpoint,
        bucket: bucketName,
        displayName: bucketName,
        kind: "env",
        readOnly: (Deno.env.get("B2_ENV_READONLY") ?? "").toLowerCase() === "true",
      });
      seen.add(bucketName);
    }
  }

  // 2. Admin-managed buckets
  const { data: adminBuckets } = await supabase
    .from("squidcloud_b2_buckets")
    .select("*")
    .eq("is_enabled", true);

  for (const b of adminBuckets || []) {
    if (seen.has(b.bucket_name)) continue;
    clusters.push({
      id: b.id,
      client: new AwsClient({
        accessKeyId: b.access_key_id,
        secretAccessKey: b.secret_access_key,
        region: b.bucket_region,
        service: "s3",
      }),
        endpoint: b.bucket_endpoint,
        bucket: b.bucket_name,
        displayName: b.bucket_name,
        kind: "admin",
        limitBytes: b.storage_limit_bytes ?? null,
        usedBytes: b.storage_used_bytes ?? 0,
      });
    seen.add(b.bucket_name);
  }

  // 3. User-owned + public buckets (decentralized / shared pool)
  try {
    let providersQuery = supabase
      .from("storage_providers")
      .select("*")
      .eq("is_enabled", true);

    if (userId) {
      providersQuery = providersQuery.or(`user_id.eq.${userId},is_public.eq.true`);
    } else {
      providersQuery = providersQuery.eq("is_public", true);
    }
    providersQuery = providersQuery.limit(100);

    const { data: providers } = await providersQuery;
    for (const p of providers || []) {
      if (seen.has(p.bucket_name)) continue;
      try {
        const creds = await getProviderCredentials(supabase, serviceKey, p);
        const endpoint = p.bucket_endpoint || getEndpointForProvider(p.provider_type, creds?.accountId);
        const bucketName = p.bucket_name || creds?.bucketName;
        if (!bucketName || !creds?.accessKeyId || !creds?.secretAccessKey) continue;
        clusters.push({
          id: p.id,
          client: new AwsClient({
            accessKeyId: creds.accessKeyId,
            secretAccessKey: creds.secretAccessKey,
            region: p.bucket_region || "auto",
            service: "s3",
          }),
          endpoint,
          bucket: bucketName,
        displayName: bucketName,
        kind: "user",
        ownerId: p.user_id,
        limitBytes: p.storage_limit_bytes ?? null,
        usedBytes: p.storage_used_bytes ?? 0,
      });
        seen.add(bucketName);
      } catch (err: any) {
        console.error(`[cluster] skip provider ${p?.id} (${p?.bucket_name}):`, err?.message || err);
      }
    }
  } catch (err) {
    console.error("[cluster] failed to load user buckets:", err);
  }

  return clusters;
}

function resolveBucketCount(fileSize: number, available: number): number {
  if (available <= 0) return 0;
  if (available === 1) return 1;
  const mb = fileSize / (1024 * 1024);
  if (fileSize <= 0) return 1;
  if (mb < 5) return 1;
  if (mb < 50) return 2;
  return Math.min(4, available); // hidden cap: 4 buckets
}

async function signUrl(
  cluster: B2Cluster,
  path: string,
  method: string
): Promise<string> {
  const url = new URL(`${cluster.endpoint}/${cluster.bucket}/${path}`);
  const signedReq = await cluster.client.sign(url.toString(), {
    method,
    headers: method === "PUT" ? { "Content-Type": "application/octet-stream" } : undefined,
    aws: { signQuery: true },
  });
  return signedReq.url;
}

async function resolveClusterByBucket(
  clusters: B2Cluster[],
  bucket?: string,
  clusterId?: string
): Promise<B2Cluster | undefined> {
  if (bucket) {
    const found = clusters.find(c => c.bucket === bucket);
    if (found) return found;
  }
  if (clusterId && clusters.length > 1) {
    return clusters.find(c => c.id === clusterId);
  }
  return undefined;
}

// Trust boundary: the acting user NEVER comes from the request body.
// - JWT-authenticated callers act as ctx.userId (a body userId is ignored).
// - Internal function-to-function calls present the service-role bearer and
//   may delegate for an explicit userId.
// - Everyone else gets the shared pool only (no private buckets).
function isServiceCall(req: Request): boolean {
  const authHeader = req.headers.get('Authorization') ?? '';
  const token = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
  const serviceRole = (Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '').trim();
  if (!serviceRole || !token || token.length !== serviceRole.length) return false;
  for (let i = 0; i < token.length; i++) {
    if (token.charCodeAt(i) !== serviceRole.charCodeAt(i)) return false;
  }
  return true;
}
function resolveActingUserId(
  req: Request,
  ctx: { userId: string },
  bodyUserId?: unknown
): string | undefined {
  if (ctx.userId && ctx.userId !== 'anonymous') return ctx.userId;
  const authHeader = req.headers.get('Authorization') ?? '';
  const token = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
  const serviceRole = (Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '').trim();
  if (serviceRole && token && token.length === serviceRole.length) {
    let match = true;
    for (let i = 0; i < token.length; i++) {
      if (token.charCodeAt(i) !== serviceRole.charCodeAt(i)) { match = false; break; }
    }
    if (match && typeof bodyUserId === 'string' && bodyUserId) return bodyUserId;
  }
  return undefined;
}

serve(async (req) => {
  return withPrelGateway(req, { functionId: 'squidcloud-cluster', operation: 'default' }, async (ctx) => {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }

  try {
    const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
    const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!SUPABASE_URL || !SUPABASE_SERVICE_ROLE_KEY) {
      return createErrorResponse("Supabase configuration not complete.", 500);
    }

    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);

    const reqUrl = new URL(req.url);

    // GET /?action=get-cluster-info — list cluster info
    if (req.method === "GET" && reqUrl.searchParams.get("action") === "get-cluster-info") {
      const clusters = await loadAllBuckets(supabase, ctx.userId !== 'anonymous' ? ctx.userId : undefined);
      return jsonResponse({
        totalNodes: clusters.length,
        nodes: clusters.map(c => ({
          id: c.id,
          bucket: c.bucket,
          endpoint: c.endpoint,
          kind: c.kind,
        })),
      });
    }

    // CORS fix trigger
    if (req.method === "GET" && reqUrl.searchParams.get("action") === "fix-cors") {
      const clusters = await loadAllBuckets(supabase);
      const results: any[] = [];

      for (const cluster of clusters) {
        const corsXml = `<CORSConfiguration>
          <CORSRule>
            <AllowedOrigin>https://squidcloud.vercel.app</AllowedOrigin>
            <AllowedOrigin>https://*.vercel.app</AllowedOrigin>
            <AllowedOrigin>http://localhost:5173</AllowedOrigin>
            <AllowedOrigin>http://localhost:3000</AllowedOrigin>
            <AllowedMethod>PUT</AllowedMethod>
            <AllowedMethod>POST</AllowedMethod>
            <AllowedMethod>GET</AllowedMethod>
            <AllowedMethod>HEAD</AllowedMethod>
            <AllowedHeader>*</AllowedHeader>
            <MaxAgeSeconds>3000</MaxAgeSeconds>
          </CORSRule>
        </CORSConfiguration>`;

        const xmlBuffer = new TextEncoder().encode(corsXml);
        const hashBuffer = await crypto.subtle.digest("SHA-256", xmlBuffer);
        const hashBase64 = btoa(String.fromCharCode(...new Uint8Array(hashBuffer)));

        const url = new URL(`${cluster.endpoint}/${cluster.bucket}?cors`);
        const signedReq = await cluster.client.sign(url.toString(), {
          method: "PUT",
          headers: { "Content-Type": "application/xml", "x-amz-checksum-sha256": hashBase64 },
          body: corsXml,
        });

        const res = await fetch(signedReq);
        results.push({ bucket: cluster.bucket, status: res.status });
      }

      return new Response(`CORS Fix Results: ${JSON.stringify(results)}`, { headers: CORS_HEADERS });
    }

    if (req.method !== "POST") {
      return createErrorResponse("Method not allowed. Use POST.", 405);
    }

    const requestData = await req.json();
    const { action, ...body } = requestData;
    if (action === "download" || action === "resolve-download") {
      console.log(`[cluster] ${action}: path=${(body as any)?.path || '-'} repo=${(body as any)?.repo || '-'} bucket=${(body as any)?.bucket || '-'} chunks=${Array.isArray((body as any)?.chunks) ? (body as any).chunks.length : '-'}`);
    }

    // ===== GET UPLOAD URLS (smart round-robin across buckets) =====
    if (action === "get-upload-urls") {
      const { userId: bodyUserId, chunks, totalSize, preferBucket } = body;
      const userId = resolveActingUserId(req, ctx, bodyUserId);

      if (!userId || !chunks || !Array.isArray(chunks)) {
        return createErrorResponse("Missing required fields for URL generation", 400);
      }

      const fileSize = typeof totalSize === "number" ? totalSize : 0;

      // ===== S-HAWK UPLOAD SUSPENSION (hard stop for suspended users) =====
      {
        const ban = await swkCheckUploadBan(supabase, userId);
        if (!ban.ok) return createErrorResponse(ban.error || "Uploads suspended", ban.status);
      }

      // ===== S-HAWK VERDICT TOKEN (metadata screening gate) =====
      // Direct client mints must present a kza-swk verdict token. Internal
      // platform mints (service-role bearer + internalMint flag) move bytes
      // the platform already accepted at entry — the entry point enforced
      // the token. Only service-key holders can set internalMint.
      {
        const internal = isServiceCall(req) && (body as any).internalMint === true;
        if (!internal) {
          const gate = await swkVerifyToken(supabase, {
            userId,
            token: String((body as any).swkToken || ""),
            manifestHash: String((body as any).swkManifestHash || ""),
            sizeBytes: fileSize,
          });
          if (!gate.ok) return createErrorResponse(gate.error || "S-Hawk screening required", gate.status);
        }
      }

      // ===== PLAN FILE-SIZE ENFORCEMENT (server-side; client checks are bypassable) =====
      if (fileSize > 0) {
        const { data: sizeCheck, error: sizeErr } = await supabase.rpc("check_upload_file_size", {
          user_id: userId,
          file_size_bytes: fileSize,
        });
        if (sizeErr) {
          console.error("[cluster] check_upload_file_size error:", sizeErr.message);
        } else if (sizeCheck && (sizeCheck as any).allowed === false) {
          return createErrorResponse(
            (sizeCheck as any).reason || "File size exceeds your plan limit",
            413
          );
        }
      }

      let clusters = await loadAllBuckets(supabase, userId);
      // Prefer the caller's own buckets first (stable — shared pool order unchanged).
      if (userId) {
        clusters.sort((a, b) => Number(b.ownerId === userId) - Number(a.ownerId === userId));
      }
      // Full / retired buckets stay readable but leave upload rotation.
      const writable = clusters.filter(c => !c.readOnly);
      if (writable.length > 0) {
        clusters = writable;
      } else if (clusters.length > 0) {
        return createErrorResponse("No writable storage buckets available (all buckets are read-only)", 503);
      }
      // Explicit bucket choice bypasses the cap (deliberate); rotation skips
      // buckets already at/over their configured limit (uncapped when null).
      const preferred = preferBucket
        ? clusters.find(c => c.bucket === preferBucket)
        : undefined;
      if (!preferred) {
        const healthy: B2Cluster[] = [];
        for (const c of clusters) {
          if (c.limitBytes == null || (c.usedBytes ?? 0) + fileSize <= c.limitBytes) {
            healthy.push(c);
          }
        }
        if (healthy.length > 0) {
          const probes = await Promise.all(healthy.map(isClusterHealthy));
          const live = healthy.filter((_, i) => probes[i]);
          if (live.length > 0) clusters = live;
        }
      }
      if (!preferred && clusters.length === 0) {
        return createErrorResponse("No storage buckets available (none configured or all at capacity)", 503);
      }

      const bucketCount = resolveBucketCount(fileSize, clusters.length);

      // Deterministic-ish rotation so the first bucket isn't always identical
      const rotationOffset = Math.floor(Math.random() * clusters.length);
      const selected: B2Cluster[] = [];
      for (let b = 0; b < bucketCount; b++) {
        const cluster = clusters[(rotationOffset + b) % clusters.length];
        selected.push(cluster);
      }

      const signedUrls = await Promise.all(
        chunks.map(async (chunk: { path: string; index: number }, i: number) => {
          let cluster: B2Cluster;
          if (preferred) {
            cluster = preferred;
          } else if (selected.length === 1) {
            cluster = selected[0];
          } else {
            cluster = selected[i % selected.length];
          }
          const uploadUrl = await signUrl(cluster, chunk.path, "PUT");
          return {
            path: chunk.path,
            index: chunk.index,
            uploadUrl,
            clusterId: cluster.id,
            bucket: cluster.bucket,
            kind: cluster.kind,
          };
        })
      );

      return jsonResponse({
        success: true,
        urls: signedUrls,
        clusterCount: bucketCount,
        bucketAssignments: Object.fromEntries(
          signedUrls.map(u => [u.index, u.bucket] as [number, string])
        ),
      });
    }

    // ===== RESOLVE DOWNLOAD URLS (per-chunk bucket-aware) =====
    if (action === "resolve-download") {
      const { userId: bodyUserId, chunks } = body;
      const userId = resolveActingUserId(req, ctx, bodyUserId);

      if (!Array.isArray(chunks) || chunks.length === 0) {
        return createErrorResponse("chunks array is required", 400);
      }

      const clusters = await loadAllBuckets(supabase, userId);
      if (clusters.length === 0) {
        return createErrorResponse("No storage buckets configured", 503);
      }

      console.log(`[cluster] resolve-download: ${clusters.length} clusters, buckets: ${clusters.map(c => c.bucket).join(', ')}`);

      const results = await Promise.all(
        chunks.map(async (chunk: { path: string; index: number; bucket?: string; clusterId?: string }, i: number) => {
          const cluster =
            (await resolveClusterByBucket(clusters, chunk.bucket, chunk.clusterId)) ||
            clusters[0];
          if (!cluster) {
            throw new Error(`No cluster found for bucket=${chunk.bucket} clusterId=${chunk.clusterId}`);
          }
          console.log(`[cluster] resolve chunk ${i}: path=${chunk.path} bucket=${cluster.bucket} endpoint=${cluster.endpoint}`);
          const downloadUrl = await signUrl(cluster, chunk.path, "GET");
          return {
            index: typeof chunk.index === "number" ? chunk.index : i,
            path: chunk.path,
            downloadUrl,
            bucket: cluster.bucket,
            clusterId: cluster.id,
          };
        })
      );

      return jsonResponse({ success: true, urls: results });
    }

    // ===== DOWNLOAD HANDLER =====
    if (action === "download") {
      const { path, repo, clusterId, nodeId, shareId, userId: bodyUserId, bucket } = body;
      const userId = resolveActingUserId(req, ctx, bodyUserId);

      if (shareId) {
        const { data: shareData, error: shareError } = await supabase.rpc("get_shared_file_info", {
          share_id_param: shareId,
        });
        if (shareError || !shareData || !shareData[0]) {
          return createErrorResponse("Invalid or expired share link", 403);
        }
      }

      // Legacy GitHub fallback. Old chunk metadata stores only a repo name and
      // an account index — not the repo owner — so the owner has to be resolved
      // at read time. Try the dedicated storage account first (that is where the
      // bulk of legacy chunks live), then the requesting user's own GitHub
      // connection, then the three legacy indexed accounts, then public access.
      if (repo && repo !== "b2") {
        const candidates: { token?: string; user?: string }[] = [
          { token: Deno.env.get("LEGACY_STORAGE_GITHUB_TOKEN"), user: Deno.env.get("LEGACY_STORAGE_GITHUB_USERNAME") },
        ];
        try {
          const { data: conn } = await supabase
            .from("github_connections")
            .select("github_username, access_token")
            .eq("user_id", userId)
            .limit(1);
          if (conn?.[0]?.github_username) {
            candidates.push({ user: conn[0].github_username, token: conn[0].access_token });
          }
        } catch { /* connections are an optional extra route */ }

        const GITHUB_TOKENS = [
          Deno.env.get("GITHUB_TOKEN"), Deno.env.get("GITHUB_TOKEN_2"), Deno.env.get("GITHUB_TOKEN_3"),
        ];
        const GITHUB_USERS = [
          Deno.env.get("GITHUB_USERNAME"), Deno.env.get("GITHUB_USERNAME_2"), Deno.env.get("GITHUB_USERNAME_3"),
        ];
        const nodeIndex = Math.min(nodeId || 0, 2);
        candidates.push({ token: GITHUB_TOKENS[nodeIndex] || GITHUB_TOKENS[0], user: GITHUB_USERS[nodeIndex] || GITHUB_USERS[0] });
        for (let i = 0; i < 3; i++) candidates.push({ token: GITHUB_TOKENS[i], user: GITHUB_USERS[i] });
        candidates.push({}); // public / unauthenticated

        let lastStatus = 404;
        for (const c of candidates) {
          if (!c.user) continue;
          const fetchUrl = `https://api.github.com/repos/${encodeURIComponent(c.user)}/${encodeURIComponent(repo)}/contents/${path}`;
          const headers: Record<string, string> = { Accept: "application/vnd.github.v3+json", "User-Agent": "Squidcloud" };
          if (c.token) headers.Authorization = `Bearer ${c.token}`;
          try {
            const response = await fetch(fetchUrl, { headers });
            lastStatus = response.status;
            if (!response.ok) continue;
            const data = await response.json();
            if (!data?.content) continue;
            return jsonResponse({ success: true, content: data.content, legacy: true });
          } catch { /* try the next account */ }
        }
        return createErrorResponse(`Legacy GitHub chunk not found (last status ${lastStatus})`, 404);
      }

      // B2 — pick a cluster by bucket name, clusterId, or fallback
      const clusters = await loadAllBuckets(supabase, userId);
      if (clusters.length === 0) {
        return createErrorResponse("No storage buckets configured", 503);
      }
      console.log(`[cluster] download: path=${path} repo=${repo} bucket=${bucket ?? ''} clusterId=${clusterId ?? ''}`);
      const exactCluster = await resolveClusterByBucket(clusters, bucket, clusterId);
      const cluster = exactCluster || clusters[0];

      const downloadUrl = await signUrl(cluster, path, "GET");
      return jsonResponse({ success: true, downloadUrl, bucket: cluster.bucket, legacy: false, resolvedClusterId: cluster.id, requestedBucket: bucket ?? null, fallbackUsed: !exactCluster });
    }

    // ===== DELETE HANDLER =====
    if (action === "delete") {
      const { path, repo, clusterId, bucket, userId: bodyUserId } = body;
      const userId = resolveActingUserId(req, ctx, bodyUserId);

      if (repo !== "b2") return jsonResponse({ success: true, message: "Legacy delete skipped" });

      const clusters = await loadAllBuckets(supabase, userId);
      if (clusters.length === 0) {
        return createErrorResponse("No storage buckets configured", 503);
      }
      const cluster =
        (await resolveClusterByBucket(clusters, bucket, clusterId)) ||
        clusters[0];

      const url = new URL(`${cluster.endpoint}/${cluster.bucket}/${path}`);
      const signedReq = await cluster.client.sign(url.toString(), {
        method: "DELETE",
        aws: { signQuery: true },
      });

      await fetch(signedReq);
      return jsonResponse({ success: true, message: "File deleted", bucket: cluster.bucket });
    }

    return createErrorResponse("Unknown action", 400);
  } catch (error: any) {
    console.error('[cluster] error:', error);
    return createErrorResponse(`Internal server error: ${error.message}`);
  }
  });
});