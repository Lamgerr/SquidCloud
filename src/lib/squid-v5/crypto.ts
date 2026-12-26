/**
 * Chunk crypto for the v5 pipeline.
 *
 *   CK    = HKDF(VRK, salt = fileSalt ‖ fileId)              — encrypts content
 *   K_tag = HKDF(K_conv, salt = 'squidcloud-chunk-tag-v1')   — names chunks
 *
 * Nonce = HMAC(nonceKey, tag)[0:12]. Deriving it from the chunk's *content tag*
 * rather than its index is what makes deduplication possible at all: identical
 * plaintext must produce identical ciphertext, or a second copy of the same bytes
 * cannot reuse the first copy's object. Index-bound nonces would also mean two
 * identical chunks inside one file collide on the same path with different
 * ciphertext — a bug this design had until a test caught it.
 *
 * Ordering is therefore guaranteed by the manifest, not by the chunk AAD: the
 * manifest is AEAD-sealed under the vault key and names the tag sequence, so a
 * server that reorders or substitutes chunks breaks the AAD (tag mismatch) or the
 * manifest check, and cannot forge either without the key.
 *
 * AAD binds the tag and the three byte counts, so a chunk cannot be re-labelled,
 * truncated, padding-stripped, or codec-swapped.
 */

const enc = new TextEncoder()

/** TS 5.7 narrowed BufferSource; these views are always byte-aligned. */
const bs = (bytes: Uint8Array): BufferSource => bytes as unknown as BufferSource

export interface ChunkAad {
  /** The keyed content tag: the chunk's identity and its storage name. */
  tag: string
  /** Bytes after compression, before padding. Detects a codec swap. */
  storedBytes: number
  /** Bytes before compression. Detects a moved decompression target. */
  rawBytes: number
  paddedBytes: number
  codec: string
}

function aadBytes(aad: ChunkAad): Uint8Array {
  return enc.encode(
    `v5|${aad.tag}|${aad.rawBytes}|${aad.storedBytes}|${aad.paddedBytes}|${aad.codec}`,
  )
}

async function hkdf(
  ikm: Uint8Array,
  salt: Uint8Array,
  info: string,
  length = 32,
): Promise<Uint8Array> {
  const base = await crypto.subtle.importKey('raw', bs(ikm), 'HKDF', false, ['deriveBits'])
  const bits = await crypto.subtle.deriveBits(
    { name: 'HKDF', hash: 'SHA-256', salt: bs(salt), info: bs(enc.encode(info)) },
    base,
    length * 8,
  )
  return new Uint8Array(bits)
}

export interface FileKeys {
  /** Content key. Non-extractable: an XSS bug cannot export it. */
  ck: CryptoKey
  /** Separate key for nonce derivation, so CK never has to be exported. */
  nonceKey: CryptoKey
}

export async function deriveFileKeys(
  vaultRoot: Uint8Array,
  fileSalt: Uint8Array,
  fileId: string,
): Promise<FileKeys> {
  const salt = new Uint8Array(fileSalt.length + fileId.length)
  salt.set(fileSalt, 0)
  salt.set(enc.encode(fileId), fileSalt.length)
  const raw = await hkdf(vaultRoot, salt, 'squidcloud-file-key-v5')
  const nonceRaw = await hkdf(vaultRoot, salt, 'squidcloud-nonce-key-v5')
  return {
    ck: await crypto.subtle.importKey('raw', bs(raw), 'AES-GCM', false, ['encrypt', 'decrypt']),
    nonceKey: await crypto.subtle.importKey('raw', bs(nonceRaw), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']),
  }
}

export async function deriveTagKey(convergenceKey: Uint8Array): Promise<CryptoKey> {
  const raw = await hkdf(convergenceKey, enc.encode('squidcloud-tag-salt-v1'), 'squidcloud-chunk-tag-v1')
  return crypto.subtle.importKey('raw', bs(raw), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
}

async function nonceFor(nonceKey: CryptoKey, tag: string): Promise<Uint8Array> {
  const mac = new Uint8Array(await crypto.subtle.sign('HMAC', nonceKey, bs(enc.encode(`nonce|${tag}`))))
  return mac.subarray(0, 12)
}

/**
 * Keyed chunk name. 128-bit truncation: collisions are cheaper to survive than
 * plaintext hashes, and a keyed tag cannot be brute-forced by someone who only has
 * the ciphertext.
 */
export async function chunkTag(tagKey: CryptoKey, plaintext: Uint8Array): Promise<string> {
  const mac = new Uint8Array(await crypto.subtle.sign('HMAC', tagKey, bs(plaintext)))
  return toHex(mac.subarray(0, 16))
}

export async function sealChunk(
  keys: FileKeys,
  plaintext: Uint8Array,
  aad: ChunkAad,
): Promise<Uint8Array> {
  const nonce = await nonceFor(keys.nonceKey, aad.tag)
  const ct = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: bs(nonce), additionalData: bs(aadBytes(aad)) },
    keys.ck,
    bs(plaintext),
  )
  return new Uint8Array(ct)
}

export async function openChunk(
  keys: FileKeys,
  ciphertext: Uint8Array,
  aad: ChunkAad,
): Promise<Uint8Array> {
  const nonce = await nonceFor(keys.nonceKey, aad.tag)
  const pt = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: bs(nonce), additionalData: bs(aadBytes(aad)) },
    keys.ck,
    bs(ciphertext),
  )
  const out = new Uint8Array(pt)
  if (out.length !== aad.paddedBytes) {
    throw new Error(`chunk ${aad.tag}: length ${out.length} != declared ${aad.paddedBytes}`)
  }
  return out
}

export async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', bs(bytes))
  return toHex(new Uint8Array(digest))
}

export function toHex(bytes: Uint8Array): string {
  let out = ''
  for (const byte of bytes) out += byte.toString(16).padStart(2, '0')
  return out
}

export function fromHex(hex: string): Uint8Array {
  const out = new Uint8Array(hex.length / 2)
  for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16)
  return out
}

/** Constant-time compare for tags and MACs; `===` on strings leaks timing. */
export function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false
  let diff = 0
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i)
  return diff === 0
}
