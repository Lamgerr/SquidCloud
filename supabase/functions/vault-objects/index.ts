// vault-objects: the only two server calls the v5 pipeline needs.
//
//   probe  — "which of these chunk tags do I already have?" (dedup)
//   commit — "here is the sealed manifest, and here are the tags it references"
//
// Deliberately small. Presigning stays in s3-storage / squidcloud-cluster, which
// already handle provider failover, CORS healing and SWK tokens; duplicating that
// here would mean two implementations of quota and two places to get signing wrong.
//
// What this function can see: keyed tags, ciphertext sizes, sealed manifests. What
// it cannot see: names, mime types, content, keys. That is the whole point, so the
// function refuses to accept anything that would widen that view.

import { serve } from 'https://deno.land/std@0.168.0/http/server.ts'
import { createClient } from 'https://esm.sh/@supabase/supabase-js@2'

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, 'Content-Type': 'application/json' },
  })

/** Tags are hex from HMAC-SHA256[0:16]; anything else is a bug or an attack. */
const TAG_RE = /^[0-9a-f]{32}$/
const MAX_TAGS_PER_PROBE = 512
const MAX_MANIFEST_BYTES = 8 << 20

interface ProbeBody {
  action: 'probe'
  tags?: unknown
}

interface GetBody {
  action: 'get'
  fileId?: unknown
}

interface CommitBody {
  action: 'commit'
  fileId?: unknown
  lineage?: unknown
  expectedVer?: unknown
  manifest?: unknown
  tags?: unknown
  workspaceId?: unknown
  name?: unknown
  mime?: unknown
}

type Body = ProbeBody | GetBody | CommitBody

function badRequest(message: string) {
  return json({ success: false, error: message }, 400)
}

serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS })
  if (req.method !== 'POST') return json({ success: false, error: 'POST only' }, 405)

  const authHeader = req.headers.get('Authorization') ?? ''
  if (!authHeader.startsWith('Bearer ')) return json({ success: false, error: 'Unauthorized' }, 401)

  const supabaseUrl = Deno.env.get('SUPABASE_URL')
  const anonKey = Deno.env.get('SUPABASE_ANON_KEY')
  if (!supabaseUrl || !anonKey) return json({ success: false, error: 'Server misconfigured' }, 500)

  // User-scoped client: every query below is subject to RLS, so a bug here cannot
  // read another tenant's tags even if the filter were forgotten.
  const supabase = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false },
  })

  const { data: userData, error: userError } = await supabase.auth.getUser()
  if (userError || !userData?.user) return json({ success: false, error: 'Unauthorized' }, 401)
  const userId = userData.user.id

  let body: Body
  try {
    body = (await req.json()) as Body
  } catch {
    return badRequest('invalid JSON')
  }

  if (body.action === 'probe') {
    if (!Array.isArray(body.tags)) return badRequest('tags must be an array')
    if (body.tags.length > MAX_TAGS_PER_PROBE) return badRequest('too many tags in one probe')
    const tags = body.tags.filter((tag): tag is string => typeof tag === 'string' && TAG_RE.test(tag))
    if (tags.length !== body.tags.length) return badRequest('tags must be 32-hex')

    const { data, error } = await supabase
      .from('vault_objects')
      .select('tag')
      .eq('user_id', userId)
      .in('tag', tags)
    if (error) return json({ success: false, error: 'probe failed' }, 500)

    return json({ success: true, existing: (data ?? []).map((row) => row.tag) })
  }

  if (body.action === 'get') {
    if (typeof body.fileId !== 'string' || !/^[0-9a-f-]{36}$/i.test(body.fileId)) {
      return badRequest('fileId must be a uuid')
    }
    const { data, error } = await supabase
      .from('vault_manifests')
      .select('ciphertext, ver, lineage')
      .eq('file_id', body.fileId)
      .eq('user_id', userId)
      .maybeSingle()
    if (error) return json({ success: false, error: 'manifest read failed' }, 500)
    if (!data) return json({ success: false, error: 'no manifest for this file' }, 404)
    // Ciphertext out, ciphertext in. The server has no way to open this.
    return json({ success: true, ver: data.ver, lineage: data.lineage, manifest: data.ciphertext })
  }

  if (body.action === 'commit') {
    if (typeof body.fileId !== 'string' || !/^[0-9a-f-]{36}$/i.test(body.fileId)) {
      return badRequest('fileId must be a uuid')
    }
    if (typeof body.lineage !== 'string' || !/^[0-9a-f-]{36}$/i.test(body.lineage)) {
      return badRequest('lineage must be a uuid')
    }
    const expectedVer = Number(body.expectedVer ?? 0)
    if (!Number.isInteger(expectedVer) || expectedVer < 0) return badRequest('expectedVer must be an integer')

    // Refuse anything that looks like plaintext metadata. The request shape is the
    // boundary: if a client sends a name, it is a client bug, and failing loudly is
    // how it gets found.
    if (body.name !== undefined || body.mime !== undefined) {
      return badRequest('names and mime types belong in the sealed manifest, not in the request')
    }

    if (!Array.isArray(body.tags)) return badRequest('tags must be an array')
    const tags = body.tags.filter((tag): tag is string => typeof tag === 'string' && TAG_RE.test(tag))
    if (tags.length !== body.tags.length) return badRequest('tags must be 32-hex')

    let manifest: Uint8Array
    try {
      if (typeof body.manifest !== 'string') throw new Error('manifest must be base64')
      const raw = atob(body.manifest)
      manifest = new Uint8Array(raw.length)
      for (let i = 0; i < raw.length; i++) manifest[i] = raw.charCodeAt(i)
    } catch {
      return badRequest('manifest must be base64')
    }
    if (manifest.length === 0 || manifest.length > MAX_MANIFEST_BYTES) {
      return badRequest('manifest size out of range')
    }
    // v5 manifests start with the version byte. Rejecting anything else keeps this
    // table from becoming a generic blob store.
    if (manifest[0] !== 5) return badRequest('unsupported manifest version')

    // Compare-and-swap through the definer function, which pins auth.uid().
    const { data: ver, error: casError } = await supabase.rpc('vault_manifest_cas', {
      p_file_id: body.fileId,
      p_lineage: body.lineage,
      p_expected_ver: expectedVer,
      p_ciphertext: body.manifest,
      p_workspace_id: typeof body.workspaceId === 'string' ? body.workspaceId : null,
    })

    if (casError) {
      // 40001 = serialization failure from the CAS: a concurrent writer won.
      const status = casError.code === '40001' ? 409 : 500
      return json({ success: false, error: casError.message, code: casError.code }, status)
    }

    // Register the tags this manifest references. Idempotent, so a retried commit
    // after a timeout does not create duplicates or drop references.
    if (tags.length > 0) {
      const rows = tags.map((tag) => ({
        user_id: userId,
        tag,
        ciphertext_bytes: 1,
      }))
      const { error: tagError } = await supabase
        .from('vault_objects')
        .upsert(rows, { onConflict: 'user_id,tag', ignoreDuplicates: true })
      if (tagError) {
        // The manifest is already committed; report it so the client can retry the
        // index update without rewriting the manifest.
        return json({ success: false, error: 'manifest committed, tag index failed', ver }, 500)
      }
    }

    return json({ success: true, ver })
  }

  return badRequest('unknown action')
})
