/**
 * The manifest is the file. Delete it and storage is a pile of unlinkable blobs.
 *
 * It carries everything the server must not learn: name, mime, tags, chunk order,
 * codecs, sizes, lineage. It is sealed under the manifest key (MK), which is
 * derived from the vault root, so the server stores it but cannot read it.
 *
 * Version rule: a manifest is immutable once committed. "Editing" a file means
 * writing a new version with `ver + 1` and the same `lineage`, and the server
 * accepts it only if `ver` matched what it had (compare-and-swap). That is what
 * makes concurrent edits from two devices a 409 instead of silent data loss.
 */

const enc = new TextEncoder()
const dec = new TextDecoder()

export const MANIFEST_VERSION = 5

export interface ManifestChunk {
  index: number
  tag: string
  codec: string
  /** Bytes before compression — the decompression target. */
  rawBytes: number
  /** Bytes after compression, the meaningful payload before padding. */
  storedBytes: number
  paddedBytes: number
  ciphertextBytes: number
  deduped: boolean
}

export interface FileManifest {
  version: typeof MANIFEST_VERSION
  fileId: string
  lineage: string
  ver: number
  name: string
  mime: string
  originalBytes: number
  createdAt: string
  epoch: number
  /** Hex; seeds the per-file key together with the file id. Not secret. */
  fileSalt?: string
  chunks: ManifestChunk[]
  tags?: string[]
  parent?: string | null
  /** Set when a share was minted; the key material itself never appears here. */
  shareRef?: string | null
}

async function manifestKey(vaultRoot: Uint8Array): Promise<CryptoKey> {
  const base = await crypto.subtle.importKey('raw', vaultRoot as unknown as BufferSource, 'HKDF', false, ['deriveBits'])
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: enc.encode('squidcloud-manifest-salt-v1') as unknown as BufferSource,
      info: enc.encode('squidcloud-manifest-v5') as unknown as BufferSource,
    },
    base,
    256,
  )
  return crypto.subtle.importKey('raw', bits, 'AES-GCM', false, ['encrypt', 'decrypt'])
}

export async function sealManifest(
  vaultRoot: Uint8Array,
  manifest: FileManifest,
): Promise<{ ciphertext: Uint8Array; aad: string }> {
  const key = await manifestKey(vaultRoot)
  const aad = `${manifest.fileId}|${manifest.ver}|${manifest.lineage}`
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ct = new Uint8Array(
    await crypto.subtle.encrypt(
      {
        name: 'AES-GCM',
        iv: iv as unknown as BufferSource,
        additionalData: enc.encode(aad) as unknown as BufferSource,
      },
      key,
      enc.encode(JSON.stringify(manifest)) as unknown as BufferSource,
    ),
  )
  const out = new Uint8Array(1 + iv.length + ct.length)
  out[0] = MANIFEST_VERSION
  out.set(iv, 1)
  out.set(ct, 1 + iv.length)
  return { ciphertext: out, aad }
}

export async function openManifest(
  vaultRoot: Uint8Array,
  ciphertext: Uint8Array,
  expected: { fileId: string; ver: number; lineage: string },
): Promise<FileManifest> {
  if (ciphertext[0] !== MANIFEST_VERSION) {
    throw new Error(`manifest version ${ciphertext[0]} not supported`)
  }
  const key = await manifestKey(vaultRoot)
  const iv = ciphertext.subarray(1, 13)
  const body = ciphertext.subarray(13)
  const aad = `${expected.fileId}|${expected.ver}|${expected.lineage}`
  const pt = await crypto.subtle.decrypt(
    {
      name: 'AES-GCM',
      iv: iv as unknown as BufferSource,
      additionalData: enc.encode(aad) as unknown as BufferSource,
    },
    key,
    body as unknown as BufferSource,
  )
  const manifest = JSON.parse(dec.decode(pt)) as FileManifest
  // The AAD already binds id/ver/lineage; this catches a caller that passed the
  // wrong expectations before the mismatch reaches storage.
  if (manifest.fileId !== expected.fileId || manifest.ver !== expected.ver) {
    throw new Error('manifest does not match expected identity')
  }
  return manifest
}

/** Plaintext byte total the manifest claims — checked against chunks on read. */
export function manifestRawBytes(manifest: FileManifest): number {
  return manifest.chunks.reduce((sum, chunk) => sum + chunk.rawBytes, 0)
}

export function emptyManifest(input: {
  fileId: string
  lineage?: string
  name: string
  mime: string
  originalBytes: number
  createdAt?: string
}): FileManifest {
  return {
    version: MANIFEST_VERSION,
    fileId: input.fileId,
    lineage: input.lineage ?? input.fileId,
    ver: 1,
    name: input.name,
    mime: input.mime,
    originalBytes: input.originalBytes,
    createdAt: input.createdAt ?? new Date().toISOString(),
    epoch: 1,
    chunks: [],
    tags: [],
    parent: null,
    shareRef: null,
  }
}
