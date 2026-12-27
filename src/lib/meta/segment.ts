import type { IndexKeys } from './keys.ts'

export const SEGMENT_VERSION = 2
export const BLOCK = 4096

export type Op =
  | { t: 'put'; id: string; e: Entry }
  | { t: 'del'; id: string }

export interface Entry {
  id: string
  name: string
  mime: string
  size: number
  parent: string
  createdAt: string
  updatedAt?: string
  provider?: string
  objectKey?: string
}

export interface SegmentPlain {
  v: number
  epoch: number
  base: boolean
  ops: Op[]
}

export interface StoredSegment {
  epoch: number
  root: string
  prevRoot: string | null
  iv: string
  payload: Uint8Array
}

export type ChainFailure = 'tamper' | 'gap' | 'rollback' | 'fork' | 'conflict'

export class ChainError extends Error {
  kind: ChainFailure
  constructor(kind: ChainFailure, message: string) {
    super(message)
    this.name = 'ChainError'
    this.kind = kind
  }
}

const enc = new TextEncoder()
const hex = (buf: ArrayBuffer): string =>
  [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, '0')).join('')

export function b64(bytes: Uint8Array): string {
  let s = ''
  for (const b of bytes) s += String.fromCharCode(b)
  return btoa(s)
}

export function unb64(text: string): Uint8Array {
  const raw = atob(text)
  const out = new Uint8Array(raw.length)
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}

/** root = HMAC(mac, "seg|v|epoch|prev|iv|ciphertext"). The server never holds mac. */
export async function computeRoot(
  keys: IndexKeys,
  header: { epoch: number; prevRoot: string | null; iv: string; ciphertext: Uint8Array },
): Promise<string> {
  const material = `seg|${SEGMENT_VERSION}|${header.epoch}|${header.prevRoot ?? ''}|${header.iv}|${b64(header.ciphertext)}`
  return hex(await crypto.subtle.sign('HMAC', keys.mac, enc.encode(material)))
}

/** Pads to whole 4 KiB blocks so ciphertext length does not narrow the entry count. */
function padToBlocks(text: string): Uint8Array {
  const raw = enc.encode(text)
  const target = Math.max(BLOCK, Math.ceil(raw.length / BLOCK) * BLOCK)
  const out = new Uint8Array(target)
  out.set(raw)
  out.fill(0x20, raw.length) // trailing spaces are valid JSON whitespace
  return out
}

export async function sealSegment(
  keys: IndexKeys,
  args: { epoch: number; prevRoot: string | null; plain: SegmentPlain },
): Promise<StoredSegment> {
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv },
      keys.aes,
      new Uint8Array(padToBlocks(JSON.stringify(args.plain))),
    ),
  )
  const ivB64 = b64(iv)
  const root = await computeRoot(keys, { epoch: args.epoch, prevRoot: args.prevRoot, iv: ivB64, ciphertext })
  return { epoch: args.epoch, root, prevRoot: args.prevRoot, iv: ivB64, payload: ciphertext }
}

export async function openSegment(keys: IndexKeys, seg: StoredSegment): Promise<SegmentPlain> {
  const expected = await computeRoot(keys, {
    epoch: seg.epoch,
    prevRoot: seg.prevRoot,
    iv: seg.iv,
    ciphertext: seg.payload,
  })
  if (expected !== seg.root) throw new ChainError('tamper', `segment ${seg.epoch} fails its root check`)
  let plainBytes: ArrayBuffer
  try {
    plainBytes = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(unb64(seg.iv)) }, keys.aes, new Uint8Array(seg.payload))
  } catch {
    throw new ChainError('tamper', `segment ${seg.epoch} does not decrypt`)
  }
  const plain = JSON.parse(new TextDecoder().decode(plainBytes)) as SegmentPlain
  if (plain.epoch !== seg.epoch) throw new ChainError('tamper', `segment ${seg.epoch} carries epoch ${plain.epoch}`)
  return plain
}
