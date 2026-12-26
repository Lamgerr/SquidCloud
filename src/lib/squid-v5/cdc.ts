/**
 * Content-defined chunking (gear hash, FastCDC-shaped).
 *
 * Fixed-size chunking shifts every boundary after an insertion, so one byte at
 * the front of a 4 GB file re-uploads everything. Content-defined boundaries
 * survive edits: a boundary depends only on the bytes before it, so an insertion
 * disturbs two chunks, not the whole file.
 *
 * Deterministic by design: same input, same boundaries, on every device and in
 * every test run. No randomness in the boundary decision.
 */

const GEAR_SEED = 0x9e3779b97f4a7c15n
const MASK64 = 0xffffffffffffffffn

/** 256-entry gear table, derived from the seed so it is reproducible and auditable. */
const GEAR: Uint32Array = (() => {
  const table = new Uint32Array(256)
  let state = GEAR_SEED
  for (let i = 0; i < 256; i++) {
    state = (state + 0x9e3779b97f4a7c15n) & MASK64
    let z = state
    z = ((z ^ (z >> 30n)) * 0xbf58476d1ce4e5b9n) & MASK64
    z = ((z ^ (z >> 27n)) * 0x94d049bb133111ebn) & MASK64
    z = z ^ (z >> 31n)
    table[i] = Number(z & 0xffffffffn)
  }
  return table
})()

export interface CdcOptions {
  /** Smallest chunk, in bytes. Bounds the metadata overhead. */
  minSize: number
  /** Target average chunk size, in bytes. Drives the dedup granularity. */
  avgSize: number
  /** Largest chunk, in bytes. Bounds the memory a single chunk can cost. */
  maxSize: number
}

/** 4 MiB average: a 1 GiB file becomes ~256 chunks, ~6 KB of manifest. */
export const DEFAULT_CDC: CdcOptions = {
  minSize: 1 << 20,
  avgSize: 4 << 20,
  maxSize: 16 << 20,
}

export interface ChunkSpan {
  index: number
  offset: number
  length: number
}

function maskBits(size: number): number {
  let bits = 0
  while (1 << bits < size) bits++
  return bits
}

/**
 * Boundaries only after minSize, before maxSize, and at a gear-hash cut point in
 * between. Two masks (easy then hard) keep the average near `avgSize` instead of
 * drifting toward `maxSize`, which is what a single mask does on text.
 */
export function chunkBoundaries(
  input: Uint8Array,
  options: Partial<CdcOptions> = {},
): ChunkSpan[] {
  const { minSize, avgSize, maxSize } = { ...DEFAULT_CDC, ...options }
  if (minSize <= 0 || avgSize < minSize || maxSize < avgSize) {
    throw new Error('invalid cdc options: need 0 < min <= avg <= max')
  }

  const spans: ChunkSpan[] = []
  const easyMask = (1 << (maskBits(avgSize) - 1)) - 1
  const hardMask = (1 << maskBits(avgSize)) - 1

  let start = 0
  while (start < input.length) {
    const remaining = input.length - start
    if (remaining <= minSize) {
      spans.push({ index: spans.length, offset: start, length: remaining })
      break
    }

    const limit = Math.min(start + maxSize, input.length)
    const easyEnd = Math.min(start + avgSize, limit)
    let cut = limit

    let hash = 0
    for (let i = start + minSize; i < easyEnd; i++) {
      hash = ((hash << 1) + GEAR[input[i]]) >>> 0
      if ((hash & easyMask) === 0) {
        cut = i + 1
        break
      }
    }

    if (cut === limit) {
      hash = 0
      for (let i = start + minSize; i < limit; i++) {
        hash = ((hash << 1) + GEAR[input[i]]) >>> 0
        if ((hash & hardMask) === 0) {
          cut = i + 1
          break
        }
      }
    }

    spans.push({ index: spans.length, offset: start, length: cut - start })
    start = cut
  }

  return spans
}

/** Convenience: the chunk payloads, for callers that want bytes not offsets. */
export function chunkBytes(input: Uint8Array, options: Partial<CdcOptions> = {}): Uint8Array[] {
  return chunkBoundaries(input, options).map((span) =>
    input.subarray(span.offset, span.offset + span.length),
  )
}

/**
 * How many leading chunks are unchanged. Lets an edited file skip re-uploading
 * its untouched regions; the server never needs to see the diff.
 */
export function reusablePrefix(previousTags: string[], nextTags: string[]): number {
  let i = 0
  while (i < previousTags.length && i < nextTags.length && previousTags[i] === nextTags[i]) i++
  return i
}

export function reusableSuffix(previousTags: string[], nextTags: string[]): number {
  let i = 0
  while (
    i < previousTags.length && i < nextTags.length &&
    previousTags[previousTags.length - 1 - i] === nextTags[nextTags.length - 1 - i]
  ) i++
  return i
}
