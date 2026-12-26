/**
 * v5 upload entry point, behind a flag.
 *
 * The flag defaults off. When it is off nothing changes: res54 remains the live
 * path, and this module is dead code that the tests still exercise. Turning it on
 * requires two things the caller must already have done — an unlocked vault and a
 * v5 transport — because a upload without a client-held key is exactly what the
 * escrow guard refuses.
 *
 * The requirement that keeps this honest: on success, no name or key has left the
 * device, and the manifest is cached locally as ciphertext so the Dashboard index
 * can render the name without asking the server for it.
 */

import { upload, download, type Transport, type UploadCost } from './pipeline.ts'
import { sharedManifestStore } from './manifest-store.ts'
import type { FileManifest } from './manifest.ts'
import { deriveKeyMaterial } from './keys.ts'

export interface V5FlagSource {
  /** localStorage or an env shim; injected so tests do not need a browser. */
  get(key: string): string | null
}

export const V5_FLAG = 'squidcloud.upload.v5'

export function v5Enabled(source: V5FlagSource | null = defaultFlagSource()): boolean {
  try {
    return source?.get(V5_FLAG) === '1'
  } catch {
    return false
  }
}

function defaultFlagSource(): V5FlagSource | null {
  try {
    if (typeof localStorage === 'undefined') return null
    return { get: (key) => localStorage.getItem(key) }
  } catch {
    return null
  }
}

export interface V5UploadInput {
  file: File
  fileId: string
  vaultRoot: Uint8Array
  workspaceId?: string | null
  transport: Transport
  concurrency?: number
  signal?: AbortSignal
  onProgress?: (fraction: number, phase: string) => void
}

export interface V5UploadOutput {
  fileId: string
  ver: number
  manifest: FileManifest
  cost: UploadCost
}

/**
 * Uploads through the v5 pipeline and caches the sealed manifest locally.
 *
 * `mime` and `name` go into the manifest, never into the commit request; the
 * transport is not given them at all.
 */
export async function uploadV5(input: V5UploadInput): Promise<V5UploadOutput> {
  const bytes = new Uint8Array(await input.file.arrayBuffer())
  const keys = await deriveKeyMaterial(input.vaultRoot)

  const result = await upload(
    bytes,
    keys,
    input.transport,
    {
      fileId: input.fileId,
      name: input.file.name,
      mime: input.file.type || 'application/octet-stream',
      concurrency: input.concurrency,
      signal: input.signal,
      onProgress: (event) => {
        const fraction = event.total === 0 ? 0 : event.completed / event.total
        input.onProgress?.(fraction, event.phase)
      },
    },
  )

  const store = await sharedManifestStore()
  await store.put({
    fileId: input.fileId,
    ver: result.server.ver,
    lineage: result.manifest.lineage,
    ciphertext: result.manifestCiphertext,
    origin: 'local',
    updatedAt: new Date().toISOString(),
  })

  return {
    fileId: input.fileId,
    ver: result.server.ver,
    manifest: result.manifest,
    cost: result.cost,
  }
}

/**
 * The `files` row for a v5 upload.
 *
 * The name column gets a placeholder on purpose: the real name is inside the
 * manifest, and writing it here would put it back in the server's hands. `size` is
 * the ciphertext total, which is what the server can already count; storing the
 * plaintext size would undo the padding.
 */
export function v5RowPayload(input: {
  fileId: string
  userId: string
  workspaceId: string
  parentFolder?: string | null
  ciphertextBytes: number
}): Record<string, unknown> {
  return {
    id: input.fileId,
    user_id: input.userId,
    workspace_id: input.workspaceId,
    parent_folder: input.parentFolder ?? null,
    name: '[encrypted]',
    type: 'application/octet-stream',
    size: input.ciphertextBytes,
    storage_path: 'v5',
    encryption_key: 'v5_client_held',
    tags: [],
    encrypted: true,
    is_deleted: false,
  }
}

export interface V5DownloadInput {
  fileId: string
  vaultRoot: Uint8Array
  transport: Transport
  /** Called when this device has no cached manifest; must return ciphertext. */
  fetchManifest?: (fileId: string) => Promise<{ ciphertext: Uint8Array; ver: number; lineage: string }>
  signal?: AbortSignal
}

/**
 * Reads the manifest from the local cache when present, otherwise from the server
 * row the caller fetched. The cache is ciphertext, so a missing cache costs a
 * round trip and nothing else.
 */
export async function downloadV5(input: V5DownloadInput): Promise<{ bytes: Uint8Array; manifest: FileManifest }> {
  const store = await sharedManifestStore()
  let stored = await store.get(input.fileId)

  if (!stored) {
    if (!input.fetchManifest) {
      throw new Error('no manifest for this file on this device; fetch it first')
    }
    const fetched = await input.fetchManifest(input.fileId)
    stored = {
      fileId: input.fileId,
      ver: fetched.ver,
      lineage: fetched.lineage,
      ciphertext: fetched.ciphertext,
      origin: 'remote',
      updatedAt: new Date().toISOString(),
    }
    await store.put(stored)
  }

  return download(stored.ciphertext, await deriveKeyMaterial(input.vaultRoot), input.transport, {
    fileId: stored.fileId,
    ver: stored.ver,
    lineage: stored.lineage,
    signal: input.signal,
  })
}
