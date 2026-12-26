/**
 * Key material derivation for the v5 pipeline.
 *
 * One root (the vault root, unlocked on this device) expands into two keys:
 *   convergence key  — every chunk tag under this vault, so identical content is
 *                      deduplicated within a tenant and nowhere else
 *   file keys        — derived per file inside the pipeline, from VRK + salt + id
 *
 * The convergence key is derived with its own HKDF info string rather than reused
 * as the file key: a tag and a ciphertext must never share key material, or a tag
 * oracle becomes a content oracle.
 */

const enc = new TextEncoder()

export interface KeyMaterial {
  vaultRoot: Uint8Array
  convergenceKey: Uint8Array
}

function bs(bytes: Uint8Array): BufferSource {
  return bytes as unknown as BufferSource
}

export async function deriveKeyMaterial(vaultRoot: Uint8Array): Promise<KeyMaterial> {
  if (vaultRoot.length !== 32) throw new Error('vault root must be 32 bytes')
  const base = await crypto.subtle.importKey('raw', bs(vaultRoot), 'HKDF', false, ['deriveBits'])
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: bs(enc.encode('squidcloud-convergence-salt-v1')),
      info: bs(enc.encode('squidcloud-convergence-v1')),
    },
    base,
    256,
  )
  return { vaultRoot, convergenceKey: new Uint8Array(bits) }
}
