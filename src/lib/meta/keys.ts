/** Purpose-bound keys for the sealed metadata index. */
const SALT = 'squidcloud-meta-index-v1'

export interface IndexKeys {
  aes: CryptoKey
  mac: CryptoKey
}

async function derive(master: Uint8Array, info: string): Promise<ArrayBuffer> {
  const base = await crypto.subtle.importKey('raw', new Uint8Array(master), 'HKDF', false, ['deriveBits'])
  return crypto.subtle.deriveBits(
    { name: 'HKDF', hash: 'SHA-256', salt: new TextEncoder().encode(SALT), info: new TextEncoder().encode(info) },
    base,
    256,
  )
}

export async function deriveIndexKeys(master: Uint8Array): Promise<IndexKeys> {
  const [aesBits, macBits] = await Promise.all([derive(master, 'aes'), derive(master, 'mac')])
  const aes = await crypto.subtle.importKey('raw', aesBits, 'AES-GCM', false, ['encrypt', 'decrypt'])
  const mac = await crypto.subtle.importKey('raw', macBits, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return { aes, mac }
}
