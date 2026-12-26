/**
 * HTTP transport for the v5 pipeline.
 *
 * Presigning is delegated to the endpoints that already exist (`s3-storage` for a
 * named provider, `squidcloud-cluster` for the default fleet), so provider
 * failover, CORS healing and SWK tokens keep one implementation. Only dedup and
 * commit are new, and they live in `vault-objects`.
 *
 * The transport returns bytes it has not verified: verification is the pipeline's
 * job, because only the pipeline has the keys.
 */

import type { PutTarget, Transport } from './pipeline.ts'

export interface HttpTransportConfig {
  supabaseUrl: string
  accessToken: string
  userId: string
  /** Named storage provider; omitted means the default cluster. */
  providerId?: string | null
  workspaceId?: string | null
  /** Injected for tests and for non-browser runtimes. */
  fetchImpl?: typeof fetch
  onProviderFailover?: (providerId: string) => void
}

interface InvokeResult {
  success?: boolean
  error?: string
  [key: string]: unknown
}

async function invoke<T extends InvokeResult = InvokeResult>(
  config: HttpTransportConfig,
  path: string,
  body: unknown,
): Promise<T> {
  const doFetch = config.fetchImpl ?? fetch
  const response = await doFetch(`${config.supabaseUrl}/functions/v1/${path}`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${config.accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(body),
  })

  const text = await response.text()
  let parsed: T
  try {
    parsed = text ? (JSON.parse(text) as T) : ({} as T)
  } catch {
    throw new Error(`${path}: non-JSON response (${response.status})`)
  }
  if (!response.ok || parsed.success === false) {
    const detail = parsed.error ?? `HTTP ${response.status}`
    const error = new Error(`${path}: ${detail}`) as Error & { status?: number }
    error.status = response.status
    throw error
  }
  return parsed
}

export function createHttpTransport(config: HttpTransportConfig): Transport {
  let providerId = config.providerId ?? null

  return {
    async existing(tags) {
      if (tags.length === 0) return new Set<string>()
      const result = await invoke<InvokeResult & { existing: string[] }>(config, 'vault-objects', {
        action: 'probe',
        tags,
      })
      return new Set(result.existing ?? [])
    },

    async presignPut(targets: PutTarget[]) {
      // Paths carry the tag, so the server's URL is keyed by ciphertext identity
      // and never by a name.
      const chunks = targets.map((target) => ({
        path: target.path,
        index: target.index,
        size: target.bytes,
      }))
      const totalSize = targets.reduce((sum, target) => sum + target.bytes, 0)

      const result = providerId
        ? await invoke<InvokeResult & { urls: { index: number; url: string }[]; providerId?: string }>(
            config,
            's3-storage',
            { action: 'get-upload-urls', providerId, chunks, totalSize },
          )
        : await invoke<InvokeResult & { urls: { index: number; url: string }[]; providerId?: string }>(
            config,
            'squidcloud-cluster',
            { action: 'get-upload-urls', userId: config.userId, chunks, totalSize },
          )

      if (result.providerId && result.providerId !== providerId) {
        providerId = result.providerId
        config.onProviderFailover?.(result.providerId)
      }

      const map = new Map<number, string>()
      for (const entry of result.urls ?? []) map.set(entry.index, entry.url)
      return map
    },

    async put(url, bytes) {
      const doFetch = config.fetchImpl ?? fetch
      const response = await doFetch(url, {
        method: 'PUT',
        body: bytes as unknown as BodyInit,
        headers: { 'Content-Type': 'application/octet-stream' },
      })
      if (!response.ok) throw new Error(`PUT failed: ${response.status}`)
    },

    async presignGet(paths) {
      const map = new Map<number, string>()
      // One call per path keeps this compatible with both endpoints; the pipeline
      // runs these in parallel, so latency stays bounded by concurrency, not count.
      await Promise.all(
        paths.map(async (path, index) => {
          const result = providerId
            ? await invoke<InvokeResult & { downloadUrl: string }>(config, 's3-storage', {
                action: 'get-download-url',
                providerId,
                path,
              })
            : await invoke<InvokeResult & { downloadUrl: string }>(config, 'squidcloud-cluster', {
                action: 'get-download-url',
                userId: config.userId,
                path,
              })
          map.set(index, result.downloadUrl)
        }),
      )
      return map
    },

    async get(url) {
      const doFetch = config.fetchImpl ?? fetch
      const response = await doFetch(url)
      if (!response.ok) throw new Error(`GET failed: ${response.status}`)
      return new Uint8Array(await response.arrayBuffer())
    },

    async commit({ fileId, lineage, expectedVer, manifest, chunks, originalBytes }) {
      void originalBytes
      const result = await invoke<InvokeResult & { ver: number }>(config, 'vault-objects', {
        action: 'commit',
        fileId,
        lineage,
        expectedVer,
        // Tags only: no name, no mime, no size of the plaintext.
        tags: chunks.map((chunk) => chunk.tag),
        manifest: toBase64(manifest),
        workspaceId: config.workspaceId ?? null,
      })
      if (typeof result.ver !== 'number') throw new Error('vault-objects: commit returned no version')
      return { id: fileId, ver: result.ver }
    },
  }
}

/**
 * Fetches the sealed manifest for a file. Used on a device that has never seen the
 * file: the bytes arrive encrypted, so the local cache never holds plaintext.
 */
export async function fetchManifest(
  config: HttpTransportConfig,
  fileId: string,
): Promise<{ ciphertext: Uint8Array; ver: number; lineage: string }> {
  const result = await invoke<InvokeResult & { manifest: string; ver: number; lineage: string }>(
    config,
    'vault-objects',
    { action: 'get', fileId },
  )
  const binary = atob(result.manifest)
  const ciphertext = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) ciphertext[i] = binary.charCodeAt(i)
  return { ciphertext, ver: result.ver, lineage: result.lineage }
}

export function toBase64(bytes: Uint8Array): string {
  let binary = ''
  const chunkSize = 0x8000
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize))
  }
  return btoa(binary)
}
