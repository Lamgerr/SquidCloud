/**
 * v5 upload/download pipeline.
 *
 * Order matters and is not negotiable: chunk → compress → pad → tag → dedup →
 * encrypt → upload → commit. Compressing after encryption buys nothing; deduping
 * after encryption is impossible; padding before compression wastes the ratio.
 *
 * The pipeline talks to storage through `Transport`, so it is testable with an
 * in-memory store and swappable per provider (B2, S3, R2, GCS) without touching
 * this file. Everything the server sees is decided here, in one place, which is
 * the point: one auditable seam instead of 91.
 */

import { chunkBoundaries, reusablePrefix, reusableSuffix, type CdcOptions } from './cdc.ts'
import { compressChunk, decompressChunk, type CodecId } from './codec.ts'
import {
  chunkTag,
  deriveFileKeys,
  deriveTagKey,
  openChunk,
  sealChunk,
  timingSafeEqual,
  toHex,
} from './crypto.ts'
import { padToClass, paddingOverhead } from './size-classes.ts'
import {
  emptyManifest,
  manifestRawBytes,
  openManifest,
  sealManifest,
  type FileManifest,
  type ManifestChunk,
} from './manifest.ts'

export interface PutTarget {
  index: number
  tag: string
  path: string
  bytes: number
}

export interface Transport {
  /** Whether these tags already exist for this scope (dedup probe). */
  existing(tags: string[]): Promise<Set<string>>
  /** Presigned PUT targets, one per chunk, already keyed by tag. */
  presignPut(targets: PutTarget[]): Promise<Map<number, string>>
  put(url: string, bytes: Uint8Array, signal?: AbortSignal): Promise<void>
  presignGet(paths: string[]): Promise<Map<number, string>>
  get(url: string, signal?: AbortSignal): Promise<Uint8Array>
  commit(record: {
    fileId: string
    lineage: string
    /** Version this commit expects to replace; 0 means "no manifest yet". */
    expectedVer: number
    manifest: Uint8Array
    chunks: ManifestChunk[]
    originalBytes: number
  }): Promise<{ id: string; ver: number }>
}

export interface PipelineKeys {
  vaultRoot: Uint8Array
  convergenceKey: Uint8Array
}

export interface ProgressEvent {
  phase: 'chunking' | 'compressing' | 'encrypting' | 'uploading' | 'downloading' | 'committing' | 'done'
  completed: number
  total: number
}

export interface UploadCost {
  originalBytes: number
  uploadedBytes: number
  dedupedBytes: number
  paddingBytes: number
  paddingRatio: number
  chunks: number
  reusedChunks: number
}

export interface UploadOptions {
  fileId: string
  name: string
  mime: string
  lineage?: string
  ver?: number
  previousTags?: string[]
  cdc?: Partial<CdcOptions>
  concurrency?: number
  /** In-flight byte budget. Keeps a 4 GB queue from exhausting memory. */
  maxInflightBytes?: number
  retries?: number
  signal?: AbortSignal
  onProgress?: (event: ProgressEvent) => void
}

export interface UploadResult {
  manifest: FileManifest
  manifestCiphertext: Uint8Array
  cost: UploadCost
  server: { id: string; ver: number }
}

const DEFAULT_CONCURRENCY = 4
const DEFAULT_INFLIGHT = 64 << 20

function backoff(attempt: number): number {
  // 250 ms, 500, 1000, 2000 … capped, with jitter so a fleet does not thunder.
  const base = Math.min(250 * 2 ** attempt, 8_000)
  return base + Math.floor(Math.random() * 250)
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

async function withRetry<T>(
  fn: () => Promise<T>,
  retries: number,
  isRetryable: (error: unknown) => boolean = () => true,
): Promise<T> {
  let lastError: unknown
  for (let attempt = 0; attempt <= retries; attempt++) {
    try {
      return await fn()
    } catch (error) {
      lastError = error
      if (attempt === retries || !isRetryable(error)) break
      await sleep(backoff(attempt))
    }
  }
  throw lastError
}

/** Runs tasks with a concurrency cap and a byte budget, preserving order. */
async function runPool<T, R>(
  items: T[],
  sizeOf: (item: T) => number,
  limit: number,
  budget: number,
  worker: (item: T) => Promise<R>,
): Promise<R[]> {
  const results: R[] = new Array(items.length)
  let cursor = 0
  let inflight = 0

  const next = async (): Promise<void> => {
    while (cursor < items.length) {
      const index = cursor++
      const item = items[index]
      while (inflight + sizeOf(item) > budget && inflight > 0) await sleep(5)
      inflight += sizeOf(item)
      try {
        results[index] = await worker(item)
      } finally {
        inflight -= sizeOf(item)
      }
    }
  }

  const workers = Array.from({ length: Math.max(1, Math.min(limit, items.length)) }, next)
  await Promise.all(workers)
  return results
}

export async function upload(
  bytes: Uint8Array,
  keys: PipelineKeys,
  transport: Transport,
  options: UploadOptions,
): Promise<UploadResult> {
  const total = bytes.length
  options.onProgress?.({ phase: 'chunking', completed: 0, total })

  const spans = chunkBoundaries(bytes, options.cdc)
  const fileSalt = crypto.getRandomValues(new Uint8Array(32))
  const fileKeys = await deriveFileKeys(keys.vaultRoot, fileSalt, options.fileId)
  const tagKey = await deriveTagKey(keys.convergenceKey)
  const epoch = 1

  // Chunk 0 supplies the compression decision for the whole file: one codec per
  // file keeps the manifest small and avoids per-chunk thrash.
  const head = bytes.subarray(0, Math.min(512, bytes.length))
  const prepared: {
    index: number
    tag: string
    codec: CodecId
    rawBytes: number
    storedBytes: number
    padded: Uint8Array
  }[] = []

  for (const span of spans) {
    const raw = bytes.subarray(span.offset, span.offset + span.length)
    const { codec, bytes: compressed } = await compressChunk(raw, options.mime, head)
    const { padded } = padToClass(compressed)
    const tag = await chunkTag(tagKey, raw)
    prepared.push({
      index: span.index,
      tag,
      codec,
      rawBytes: raw.length,
      storedBytes: compressed.length,
      padded,
    })
    options.onProgress?.({ phase: 'compressing', completed: prepared.length, total: spans.length })
  }

  const existing = await transport.existing(prepared.map((chunk) => chunk.tag))
  const reusedFromPrefix = options.previousTags
    ? reusablePrefix(options.previousTags, prepared.map((c) => c.tag))
    : 0
  const reusedFromSuffix = options.previousTags
    ? reusableSuffix(options.previousTags, prepared.map((c) => c.tag))
    : 0

  // Duplicates *inside* one file share a path and a ciphertext (content-derived
  // nonce), so only the first copy is written. Without this, a file of repeated
  // pages uploads the same object N times and the last writer wins.
  const seen = new Set<string>()
  const toUpload = prepared.filter((chunk) => {
    if (existing.has(chunk.tag)) return false
    if (seen.has(chunk.tag)) return false
    seen.add(chunk.tag)
    return true
  })

  const targets: PutTarget[] = toUpload.map((chunk) => ({
    index: chunk.index,
    tag: chunk.tag,
    path: `p/${chunk.tag.slice(0, 3)}/${chunk.tag}`,
    bytes: chunk.padded.length + 16,
  }))

  const urls = targets.length > 0 ? await transport.presignPut(targets) : new Map<number, string>()

  const sealed = new Map<number, Uint8Array>()
  for (const chunk of toUpload) {
    const aad = {
      tag: chunk.tag,
      rawBytes: chunk.rawBytes,
      storedBytes: chunk.storedBytes,
      paddedBytes: chunk.padded.length,
      codec: chunk.codec,
    }
    sealed.set(chunk.index, await sealChunk(fileKeys, chunk.padded, aad))
    options.onProgress?.({ phase: 'encrypting', completed: sealed.size, total: toUpload.length })
  }

  await runPool(
    toUpload,
    (chunk) => chunk.padded.length,
    options.concurrency ?? DEFAULT_CONCURRENCY,
    options.maxInflightBytes ?? DEFAULT_INFLIGHT,
    async (chunk) => {
      const url = urls.get(chunk.index)
      if (!url) throw new Error(`no presigned url for chunk ${chunk.index}`)
      const payload = sealed.get(chunk.index)!
      await withRetry(
        () => transport.put(url, payload, options.signal),
        options.retries ?? 3,
      )
      options.onProgress?.({ phase: 'uploading', completed: chunk.index + 1, total: prepared.length })
    },
  )

  // A reused chunk needs to stay referenced but not re-uploaded: the tag is the
  // address, so the manifest only has to name it.
  const chunks: ManifestChunk[] = prepared.map((chunk) => ({
    index: chunk.index,
    tag: chunk.tag,
    codec: chunk.codec,
    rawBytes: chunk.rawBytes,
    storedBytes: chunk.storedBytes,
    paddedBytes: chunk.padded.length,
    ciphertextBytes: chunk.padded.length + 16,
    deduped: existing.has(chunk.tag),
  }))

  const manifest = {
    ...emptyManifest({
      fileId: options.fileId,
      lineage: options.lineage,
      name: options.name,
      mime: options.mime,
      originalBytes: total,
    }),
    ver: options.ver ?? 1,
    epoch,
    chunks,
    fileSalt: toHex(fileSalt),
  }

  const { ciphertext } = await sealManifest(keys.vaultRoot, manifest)
  options.onProgress?.({ phase: 'committing', completed: 0, total: 1 })
  const server = await withRetry(
    () =>
      transport.commit({
        fileId: options.fileId,
        lineage: manifest.lineage,
        expectedVer: Math.max(0, (options.ver ?? 1) - 1),
        manifest: ciphertext,
        chunks,
        originalBytes: total,
      }),
    options.retries ?? 3,
  )

  const uploadedBytes = toUpload.reduce((sum, chunk) => sum + chunk.padded.length + 16, 0)
  const padded = paddingOverhead(prepared.map((chunk) => chunk.storedBytes))
  const cost: UploadCost = {
    originalBytes: total,
    uploadedBytes,
    dedupedBytes: prepared
      .filter((chunk) => existing.has(chunk.tag))
      .reduce((sum, chunk) => sum + chunk.rawBytes, 0),
    paddingBytes: padded.padded - padded.original,
    paddingRatio: padded.ratio,
    chunks: prepared.length,
    reusedChunks: Math.max(reusedFromPrefix, reusedFromSuffix),
  }

  options.onProgress?.({ phase: 'done', completed: prepared.length, total: prepared.length })
  return { manifest, manifestCiphertext: ciphertext, cost, server }
}

export interface DownloadOptions {
  fileId: string
  ver: number
  lineage: string
  concurrency?: number
  retries?: number
  signal?: AbortSignal
  onProgress?: (event: ProgressEvent) => void
}

/**
 * Reads the manifest, then every chunk, restoring order by `index` rather than by
 * arrival. Tags are verified against the manifest before decryption, so a
 * substituted chunk is detected even if it happens to decrypt.
 */
export async function download(
  manifestCiphertext: Uint8Array,
  keys: PipelineKeys,
  transport: Transport,
  options: DownloadOptions,
): Promise<{ bytes: Uint8Array; manifest: FileManifest }> {
  const manifest = await openManifest(keys.vaultRoot, manifestCiphertext, {
    fileId: options.fileId,
    ver: options.ver,
    lineage: options.lineage,
  })

  const salt = manifest.fileSalt
  if (!salt) throw new Error('manifest carries no file salt')
  const fileKeys = await deriveFileKeys(
    keys.vaultRoot,
    Uint8Array.from(salt.match(/../g)!.map((pair) => parseInt(pair, 16))),
    options.fileId,
  )
  const tagKey = await deriveTagKey(keys.convergenceKey)

  const paths = manifest.chunks.map((chunk) => `p/${chunk.tag.slice(0, 3)}/${chunk.tag}`)
  const urls = await transport.presignGet(paths)

  const parts = await runPool(
    manifest.chunks,
    (chunk) => chunk.ciphertextBytes,
    options.concurrency ?? DEFAULT_CONCURRENCY,
    DEFAULT_INFLIGHT,
    async (chunk) => {
      const url = urls.get(chunk.index)
      if (!url) throw new Error(`no presigned url for chunk ${chunk.index}`)
      const ciphertext = await withRetry(
        () => transport.get(url, options.signal),
        options.retries ?? 3,
      )
      const aad = {
        tag: chunk.tag,
        rawBytes: chunk.rawBytes,
        storedBytes: chunk.storedBytes,
        paddedBytes: chunk.paddedBytes,
        codec: chunk.codec,
      }
      const padded = await openChunk(fileKeys, ciphertext, aad)
      const compressed = padded.subarray(0, chunk.storedBytes)
      const plain = await decompressChunk(compressed, chunk.codec as CodecId, chunk.rawBytes)
      const tag = await chunkTag(tagKey, plain)
      if (!timingSafeEqual(tag, chunk.tag)) {
        throw new Error(`chunk ${chunk.index} failed its tag check`)
      }
      options.onProgress?.({
        phase: 'downloading',
        completed: chunk.index + 1,
        total: manifest.chunks.length,
      })
      return plain
    },
  )

  const totalBytes = parts.reduce((sum, part) => sum + part.length, 0)
  if (totalBytes !== manifest.originalBytes || manifestRawBytes(manifest) !== manifest.originalBytes) {
    throw new Error(
      `assembled ${totalBytes} bytes (chunks claim ${manifestRawBytes(manifest)}), manifest promised ${manifest.originalBytes}`,
    )
  }

  const bytes = new Uint8Array(totalBytes)
  let offset = 0
  for (const part of parts) {
    bytes.set(part, offset)
    offset += part.length
  }
  return { bytes, manifest }
}
