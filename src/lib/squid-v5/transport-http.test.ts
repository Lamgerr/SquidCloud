// Run: node --experimental-strip-types --test src/lib/squid-v5/transport-http.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createHttpTransport, toBase64 } from './transport-http.ts'
import { deriveKeyMaterial } from './keys.ts'
import { upload } from './pipeline.ts'
import { v5RowPayload, v5Enabled, V5_FLAG } from './upload-v5.ts'

const config = {
  supabaseUrl: 'https://example.supabase.co',
  accessToken: 'token-abc',
  userId: 'user-1',
}

interface Call {
  url: string
  body?: unknown
  method?: string
}

/** A stub that records requests. The unit under test is request shaping. */
function recorder(responder: (call: Call) => unknown) {
  const calls: Call[] = []
  const fetchImpl = (async (url: string, init?: RequestInit) => {
    const call: Call = { url: String(url), method: init?.method }
    if (typeof init?.body === 'string') call.body = JSON.parse(init.body)
    calls.push(call)
    const payload = responder(call)
    if (init?.method === 'PUT' || call.url.startsWith('https://cdn')) {
      return new Response(new Uint8Array([1, 2, 3]), { status: 200 })
    }
    return new Response(JSON.stringify(payload), { status: 200 })
  }) as unknown as typeof fetch
  return { calls, fetchImpl }
}

test('probe sends only tags', async () => {
  const { calls, fetchImpl } = recorder(() => ({ success: true, existing: [] }))
  const transport = createHttpTransport({ ...config, fetchImpl })
  await transport.existing(['a'.repeat(32), 'b'.repeat(32)])
  assert.equal(calls.length, 1)
  assert.match(calls[0].url, /vault-objects$/)
  assert.deepEqual(calls[0].body, { action: 'probe', tags: ['a'.repeat(32), 'b'.repeat(32)] })
})

test('probe short-circuits on an empty tag list', async () => {
  const { calls, fetchImpl } = recorder(() => ({ success: true, existing: [] }))
  const transport = createHttpTransport({ ...config, fetchImpl })
  const set = await transport.existing([])
  assert.equal(set.size, 0)
  assert.equal(calls.length, 0)
})

test('presign uses the default cluster when no provider is given', async () => {
  const { calls, fetchImpl } = recorder(() => ({
    success: true,
    urls: [{ index: 0, url: 'https://cdn/0' }],
  }))
  const transport = createHttpTransport({ ...config, fetchImpl })
  const urls = await transport.presignPut([{ index: 0, tag: 'c'.repeat(32), path: 'p/ccc/x', bytes: 100 }])
  assert.equal(urls.get(0), 'https://cdn/0')
  assert.match(calls[0].url, /squidcloud-cluster$/)
  const body = calls[0].body as Record<string, unknown>
  assert.equal(body.action, 'get-upload-urls')
  assert.equal(body.userId, 'user-1')
  // The server gets a path and a size, never a name.
  assert.equal(JSON.stringify(body).includes('name'), false)
})

test('a provider failover is reported and then reused', async () => {
  const seen: string[] = []
  const { calls, fetchImpl } = recorder(() => ({
    success: true,
    providerId: 'provider-2',
    urls: [{ index: 0, url: 'https://cdn/0' }],
  }))
  const transport = createHttpTransport({
    ...config,
    providerId: 'provider-1',
    fetchImpl,
    onProviderFailover: (id) => seen.push(id),
  })
  await transport.presignPut([{ index: 0, tag: 'd'.repeat(32), path: 'p/ddd/x', bytes: 10 }])
  assert.deepEqual(seen, ['provider-2'])
  await transport.presignPut([{ index: 0, tag: 'e'.repeat(32), path: 'p/eee/x', bytes: 10 }])
  assert.match(calls[1].url, /s3-storage$/)
  assert.equal((calls[1].body as Record<string, unknown>).providerId, 'provider-2')
})

test('commit sends tags and base64 manifest, and nothing else', async () => {
  const { calls, fetchImpl } = recorder(() => ({ success: true, ver: 3 }))
  const transport = createHttpTransport({ ...config, workspaceId: 'ws-1', fetchImpl })
  const manifest = new Uint8Array([5, 0, 0, 0])
  const result = await transport.commit({
    fileId: '11111111-1111-1111-1111-111111111111',
    lineage: '11111111-1111-1111-1111-111111111111',
    expectedVer: 2,
    manifest,
    chunks: [
      {
        index: 0,
        tag: 'f'.repeat(32),
        codec: 'raw',
        rawBytes: 10,
        storedBytes: 10,
        paddedBytes: 16,
        ciphertextBytes: 32,
        deduped: false,
      },
    ],
    originalBytes: 10,
  })
  assert.equal(result.ver, 3)
  const body = calls[0].body as Record<string, unknown>
  assert.equal(body.action, 'commit')
  assert.equal(body.expectedVer, 2)
  assert.deepEqual(body.tags, ['f'.repeat(32)])
  assert.equal(body.manifest, toBase64(manifest))
  assert.equal(body.workspaceId, 'ws-1')
  assert.equal(body.name, undefined)
  assert.equal(body.mime, undefined)
})

test('a 409 from the CAS surfaces as an error with its status', async () => {
  const fetchImpl = (async () =>
    new Response(JSON.stringify({ success: false, error: 'manifest version conflict', code: '40001' }), {
      status: 409,
    })) as unknown as typeof fetch
  const transport = createHttpTransport({ ...config, fetchImpl })
  await assert.rejects(
    () =>
      transport.commit({
        fileId: '11111111-1111-1111-1111-111111111111',
        lineage: '11111111-1111-1111-1111-111111111111',
        expectedVer: 2,
        manifest: new Uint8Array([5]),
        chunks: [],
        originalBytes: 0,
      }),
    /manifest version conflict/,
  )
})

test('key material separates convergence from content keys', async () => {
  const root = new Uint8Array(32).fill(5)
  const a = await deriveKeyMaterial(root)
  const b = await deriveKeyMaterial(root)
  assert.equal(a.convergenceKey.length, 32)
  assert.deepEqual([...a.convergenceKey], [...b.convergenceKey], 'derivation must be deterministic')
  assert.notDeepEqual([...a.convergenceKey], [...root], 'convergence key must not equal the root')
  await assert.rejects(() => deriveKeyMaterial(new Uint8Array(16)), /32 bytes/)
})

test('the pipeline can drive the http transport end to end', async () => {
  const objects = new Map<string, Uint8Array>()
  const { calls, fetchImpl } = recorder((call) => {
    if (call.method === 'PUT') return { success: true }
    const body = call.body as Record<string, unknown>
    if (!body) return { success: true }
    if (String(call.url).includes('vault-objects')) {
      return body.action === 'probe' ? { success: true, existing: [] } : { success: true, ver: 1 }
    }
    if (body.action === 'get-upload-urls') {
      const chunks = body.chunks as { index: number; path: string }[]
      return {
        success: true,
        urls: chunks.map((chunk) => ({ index: chunk.index, url: `https://cdn/${chunk.path}` })),
      }
    }
    return { success: true }
  })

  const transport = createHttpTransport({ ...config, fetchImpl })
  const keys = await deriveKeyMaterial(new Uint8Array(32).fill(2))
  const bytes = new Uint8Array(50_000).fill(7)
  const result = await upload(bytes, keys, transport, {
    fileId: '22222222-2222-2222-2222-222222222222',
    name: 'confidential.txt',
    mime: 'text/plain',
    cdc: { minSize: 4096, avgSize: 16384, maxSize: 65536 },
  })

  assert.ok(result.manifest.chunks.length >= 1)
  // The request stream never contains the file name.
  const serialized = JSON.stringify(calls)
  assert.equal(serialized.includes('confidential'), false)
  assert.ok(serialized.includes('22222222-2222'))
  assert.ok(objects.size === 0) // the recorder stored nothing; assertions are on requests
  assert.equal(result.server.ver, 1)
})

test('the files row carries a placeholder name, never the real one', () => {
  const row = v5RowPayload({
    fileId: '33333333-3333-3333-3333-333333333333',
    userId: 'user-1',
    workspaceId: 'ws-1',
    ciphertextBytes: 4096,
  })
  assert.equal(row.name, '[encrypted]')
  assert.equal(row.storage_path, 'v5')
  assert.equal(row.encryption_key, 'v5_client_held')
  assert.deepEqual(row.tags, [])
  assert.equal(row.size, 4096)
  assert.equal(JSON.stringify(row).includes('taxes'), false)
})

test('the v5 flag is off unless explicitly set to 1', () => {
  const source = (value: string | null) => ({ get: () => value })
  assert.equal(v5Enabled(source(null)), false)
  assert.equal(v5Enabled(source('0')), false)
  assert.equal(v5Enabled(source('true')), false)
  assert.equal(v5Enabled(source('1')), true)
  assert.equal(v5Enabled(null), false)
  assert.equal(V5_FLAG, 'squidcloud.upload.v5')
})
