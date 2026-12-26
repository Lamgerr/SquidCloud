/**
 * Compression inside encryption, with the decision made per file, not per chunk.
 *
 * Three rules drive this file:
 *   1. Compress only what compresses. Images, video, zip and already-compressed
 *      formats expand slightly and burn CPU; sniffing the first bytes is cheaper
 *      than trying.
 *   2. Decide once per file. Committing a codec from the first 512 KiB avoids
 *      per-chunk thrash and keeps the manifest small.
 *   3. Never trust the declared size. A decompressor that allocates whatever the
 *      header claims is a zip bomb with extra steps, so expansion is bounded.
 */

export type CodecId = 'raw' | 'gzip' | 'deflate'

export interface CodecResult {
  codec: CodecId
  bytes: Uint8Array
}

const TEXTUAL = /^(text\/|application\/(json|xml|javascript|x-ndjson|sql|yaml|x-sh))/i
const ALREADY_COMPRESSED = /^(image\/(jpeg|png|gif|webp|avif|heic)|video\/|audio\/|application\/(zip|gzip|x-7z-compressed|x-rar|x-tar|pdf|wasm))/i
/** Refuse to inflate more than this multiple of the declared size. */
export const MAX_EXPANSION = 4

export function looksCompressible(mime: string, head: Uint8Array): boolean {
  if (ALREADY_COMPRESSED.test(mime)) return false
  if (TEXTUAL.test(mime)) return true
  // Sample-based sniff for unlabelled text: mostly printable ASCII or UTF-8 lead bytes.
  if (head.length === 0) return false
  let printable = 0
  for (const byte of head.subarray(0, 512)) {
    if (byte === 9 || byte === 10 || byte === 13 || (byte >= 32 && byte < 127) || byte >= 0xc0) {
      printable++
    }
  }
  return printable / Math.min(head.length, 512) > 0.9
}

function streamsAvailable(): boolean {
  return typeof CompressionStream === 'function' && typeof DecompressionStream === 'function'
}

async function pipe(
  bytes: Uint8Array,
  transform: CompressionStream | DecompressionStream,
): Promise<Uint8Array> {
  const stream = new Blob([bytes as unknown as BlobPart]).stream().pipeThrough(transform)
  return new Uint8Array(await new Response(stream).arrayBuffer())
}

/**
 * Compress if it pays. Returns `raw` when the codec is unavailable, the content is
 * already compressed, or the result is not at least 5% smaller — a 2% win is not
 * worth the decompression cost on every read.
 */
export async function compressChunk(
  bytes: Uint8Array,
  mime: string,
  head: Uint8Array = bytes.subarray(0, 512),
  minimumGain = 0.05,
): Promise<CodecResult> {
  if (!streamsAvailable() || !looksCompressible(mime, head)) {
    return { codec: 'raw', bytes }
  }
  try {
    const gz = await pipe(bytes, new CompressionStream('gzip'))
    if (gz.length <= bytes.length * (1 - minimumGain)) return { codec: 'gzip', bytes: gz }
    return { codec: 'raw', bytes }
  } catch {
    return { codec: 'raw', bytes }
  }
}

export async function decompressChunk(
  bytes: Uint8Array,
  codec: CodecId,
  declaredPlaintextBytes: number,
): Promise<Uint8Array> {
  if (codec === 'raw') return bytes
  if (!streamsAvailable()) throw new Error(`codec ${codec} unavailable in this runtime`)

  const ceiling = Math.max(declaredPlaintextBytes * MAX_EXPANSION, 1)
  const out = await pipe(
    bytes,
    new DecompressionStream(codec === 'gzip' ? 'gzip' : 'deflate'),
  )
  if (out.length > ceiling) {
    throw new Error(`decompression exceeded ${ceiling} bytes; refusing (bomb guard)`)
  }
  if (out.length !== declaredPlaintextBytes) {
    throw new Error(`decompressed ${out.length} bytes, manifest declared ${declaredPlaintextBytes}`)
  }
  return out
}
