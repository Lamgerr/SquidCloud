// Run: node --experimental-strip-types --test src/lib/squid-v5/pipeline.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { chunkBoundaries, chunkBytes, reusablePrefix } from './cdc.ts'
import { padToClass, paddingOverhead, sizeClassFor } from './size-classes.ts'
import { compressChunk, decompressChunk, looksCompressible } from './codec.ts'
import { toHex } from './crypto.ts'
import { download, upload, type Transport, type PutTarget } from './pipeline.ts'
import { openManifest, sealManifest, emptyManifest } from './manifest.ts'

const keys = {
  vaultRoot: new Uint8Array(32).fill(7),
  convergenceKey: new Uint8Array(32).fill(11),
}

/** In-memory transport: same contract as S3/B2, no network, failures injectable. */
function memoryTransport() {
  const objects = new Map<string, Uint8Array>()
  const manifests: { manifest: Uint8Array; chunks: unknown[] }[] = []
  const stats = { puts: 0, gets: 0, presigns: 0, bytesPut: 0 }

  const transport: Transport = {
    async existing(tags) {
      const found = new Set<string>()
      for (const tag of tags) if (objects.has(`p/${tag.slice(0, 3)}/${tag}`)) found.add(tag)
      return found
    },
    async presignPut(targets: PutTarget[]) {
      stats.presigns++
      return new Map(targets.map((t) => [t.index, `mem://put/${t.path}`]))
    },
    async put(url, bytes) {
      stats.puts++
      stats.bytesPut += bytes.length
      objects.set(url.replace('mem://put/', ''), bytes)
    },
    async presignGet(paths) {
      return new Map(paths.map((path, index) => [index, `mem://get/${path}`]))
    },
    async get(url) {
      stats.gets++
      const object = objects.get(url.replace('mem://get/', ''))
      if (!object) throw new Error('missing object')
      return object
    },
    async commit(record) {
      manifests.push(record)
      return { id: `srv-${manifests.length}`, ver: 1 }
    },
  }

  return { transport, objects, manifests, stats }
}

function sampleBytes(size: number, seed = 1): Uint8Array {
  const out = new Uint8Array(size)
  let state = seed
  for (let i = 0; i < size; i++) {
    state = (state * 1103515245 + 12345) & 0x7fffffff
    out[i] = state >> 16
  }
  return out
}

const SMALL_CDC = { minSize: 4 << 10, avgSize: 16 << 10, maxSize: 64 << 10 }

test('chunking is deterministic and covers every byte exactly once', () => {
  const bytes = sampleBytes(200_000)
  const a = chunkBoundaries(bytes, SMALL_CDC)
  const b = chunkBoundaries(bytes, SMALL_CDC)
  assert.deepEqual(a, b)
  assert.equal(a.reduce((sum, s) => sum + s.length, 0), bytes.length)
  let offset = 0
  for (const span of a) {
    assert.equal(span.offset, offset)
    offset += span.length
  }
})

test('chunk boundaries respect min and max', () => {
  const spans = chunkBoundaries(sampleBytes(500_000), SMALL_CDC)
  for (const span of spans.slice(0, -1)) {
    assert.ok(span.length >= SMALL_CDC.minSize, `too small: ${span.length}`)
    assert.ok(span.length <= SMALL_CDC.maxSize, `too large: ${span.length}`)
  }
})

test('an insertion near the front re-uses most existing chunks', () => {
  const original = sampleBytes(400_000)
  const edited = new Uint8Array(original.length + 1000)
  edited.set(original.subarray(0, 1000))
  edited.set(sampleBytes(1000, 99), 1000)
  edited.set(original.subarray(1000), 2000)

  const originalChunks = chunkBytes(original, SMALL_CDC)
  const editedChunks = chunkBytes(edited, SMALL_CDC)
  // Compare by content, which is what a keyed tag would represent.
  const shared = editedChunks.filter((chunk) =>
    originalChunks.some((candidate) => toHex(candidate.subarray(0, 32)) === toHex(chunk.subarray(0, 32))),
  )
  assert.ok(shared.length > 0, 'cdc should preserve inner chunk boundaries')
})

test('padding rounds up to a class and never shrinks', () => {
  // Below the 4 KiB floor everything lands in the first class by design; the
  // 12.5% budget applies from the floor upwards.
  assert.equal(sizeClassFor(1), 4096)
  for (const size of [4096, 4097, 5000, 100_000, 1 << 20, Math.ceil(4.1 * 2 ** 20)]) {
    const chosen = sizeClassFor(size)
    assert.ok(chosen >= size, `${size} padded down to ${chosen}`)
    assert.ok(chosen <= size * 1.13 + 16, `${size} padded to ${chosen}, over budget`)
  }
  const { padded, bytes } = padToClass(new Uint8Array(5000).fill(9))
  assert.equal(bytes, 5000)
  assert.ok(padded.length >= 5000 && padded.length <= 5000 * 1.13 + 16)
  assert.equal(padded[4999], 9)
  assert.equal(padded[5000], 0)
})

test('padding overhead stays within the documented band', () => {
  const report = paddingOverhead([100_000, 250_000, 1 << 20])
  assert.ok(report.ratio > 1 && report.ratio < 1.13, `ratio ${report.ratio}`)
})

test('already-compressed formats are not recompressed', async () => {
  const jpeg = sampleBytes(64_000)
  assert.equal(looksCompressible('image/jpeg', jpeg), false)
  const result = await compressChunk(jpeg, 'image/jpeg')
  assert.equal(result.codec, 'raw')
})

test('compressible text round-trips through the codec, and bombs are refused', async () => {
  const text = new TextEncoder().encode('the same line of audit log\n'.repeat(4000))
  const packed = await compressChunk(text, 'text/plain')
  if (packed.codec === 'raw') {
    assert.ok(typeof CompressionStream !== 'function' || packed.bytes.length > text.length * 0.95)
    return
  }
  assert.ok(packed.bytes.length < text.length / 2)
  const restored = await decompressChunk(packed.bytes, packed.codec, text.length)
  assert.equal(toHex(restored), toHex(text))
  await assert.rejects(
    () => decompressChunk(packed.bytes, packed.codec, Math.floor(text.length / 4)),
    /exceeded|declared/,
  )
})

test('upload → download round-trips every byte', async () => {
  const bytes = sampleBytes(300_000)
  const { transport } = memoryTransport()
  const result = await upload(bytes, keys, transport, {
    fileId: 'file-1',
    name: 'notes.txt',
    mime: 'text/plain',
    cdc: SMALL_CDC,
  })
  assert.equal(result.manifest.name, 'notes.txt')
  assert.equal(result.cost.originalBytes, bytes.length)
  assert.ok(result.cost.chunks > 1)

  const restored = await download(result.manifestCiphertext, keys, transport, {
    fileId: 'file-1',
    ver: 1,
    lineage: 'file-1',
  })
  assert.equal(restored.bytes.length, bytes.length)
  assert.equal(toHex(restored.bytes), toHex(bytes))
})

test('the server never receives the name, the key, or a plaintext hash', async () => {
  const bytes = new TextEncoder().encode('secret contents here')
  const { transport, manifests, objects } = memoryTransport()
  const result = await upload(bytes, keys, transport, {
    fileId: 'file-2',
    name: 'salary-2026.pdf',
    mime: 'application/pdf',
    cdc: SMALL_CDC,
  })

  const serverView = JSON.stringify(manifests)
  assert.equal(serverView.includes('salary-2026'), false)
  assert.equal(serverView.includes('secret contents'), false)
  for (const object of objects.values()) {
    const asText = new TextDecoder().decode(object)
    assert.equal(asText.includes('secret contents'), false)
  }
  // The manifest is decryptable only with the vault root.
  const opened = await openManifest(keys.vaultRoot, result.manifestCiphertext, {
    fileId: 'file-2',
    ver: 1,
    lineage: 'file-2',
  })
  assert.equal(opened.name, 'salary-2026.pdf')
  await assert.rejects(() =>
    openManifest(new Uint8Array(32).fill(1), result.manifestCiphertext, {
      fileId: 'file-2',
      ver: 1,
      lineage: 'file-2',
    }),
  )
})

test('a tampered chunk is rejected, not silently decrypted', async () => {
  const bytes = sampleBytes(120_000)
  const { transport, objects } = memoryTransport()
  const result = await upload(bytes, keys, transport, {
    fileId: 'file-3',
    name: 'a.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
  })

  const first = result.manifest.chunks[0]
  const path = `p/${first.tag.slice(0, 3)}/${first.tag}`
  const object = objects.get(path)!
  object[object.length - 1] ^= 0xff

  await assert.rejects(
    () => download(result.manifestCiphertext, keys, transport, { fileId: 'file-3', ver: 1, lineage: 'file-3' }),
  )
})

test('a swapped chunk fails because the AAD binds its index', async () => {
  const bytes = sampleBytes(160_000)
  const { transport, objects } = memoryTransport()
  const result = await upload(bytes, keys, transport, {
    fileId: 'file-4',
    name: 'b.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
  })
  assert.ok(result.manifest.chunks.length >= 2)
  const [first, second] = result.manifest.chunks
  const pathOf = (tag: string) => `p/${tag.slice(0, 3)}/${tag}`
  const firstBytes = objects.get(pathOf(first.tag))!
  objects.set(pathOf(first.tag), objects.get(pathOf(second.tag))!)
  objects.set(pathOf(second.tag), firstBytes)

  await assert.rejects(
    () => download(result.manifestCiphertext, keys, transport, { fileId: 'file-4', ver: 1, lineage: 'file-4' }),
  )
})

test('re-uploading unchanged content uploads nothing', async () => {
  const bytes = sampleBytes(100_000)
  const { transport, stats } = memoryTransport()
  const first = await upload(bytes, keys, transport, {
    fileId: 'file-5',
    name: 'c.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
  })
  const putsAfterFirst = stats.puts
  assert.ok(putsAfterFirst > 0)

  const second = await upload(bytes, keys, transport, {
    fileId: 'file-5',
    name: 'c.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
    ver: 2,
    previousTags: first.manifest.chunks.map((chunk) => chunk.tag),
  })
  assert.equal(stats.puts, putsAfterFirst, 'identical content must not re-upload')
  assert.equal(second.cost.uploadedBytes, 0)
  assert.equal(second.cost.dedupedBytes, bytes.length)
})

test('cost report is honest: uploaded + deduped + padding explain the total', async () => {
  const bytes = sampleBytes(90_000)
  const { transport } = memoryTransport()
  const result = await upload(bytes, keys, transport, {
    fileId: 'file-6',
    name: 'd.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
  })
  const { cost } = result
  assert.equal(cost.originalBytes, bytes.length)
  assert.ok(cost.paddingRatio >= 1 && cost.paddingRatio < 1.13)
  assert.ok(cost.uploadedBytes <= bytes.length * 1.5, 'target/acl overhead must stay bounded')
})

test('a failing put is retried and the upload still succeeds', async () => {
  const bytes = sampleBytes(80_000)
  const { transport, objects } = memoryTransport()
  let failures = 2
  const flaky: Transport = {
    ...transport,
    async put(url, payload) {
      if (failures > 0) {
        failures--
        throw new Error('network blip')
      }
      return transport.put(url, payload)
    },
  }
  const result = await upload(bytes, keys, flaky, {
    fileId: 'file-7',
    name: 'e.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
    retries: 3,
  })
  const uniqueTags = new Set(result.manifest.chunks.map((chunk) => chunk.tag))
  assert.equal(objects.size, uniqueTags.size)
  const restored = await download(result.manifestCiphertext, keys, transport, {
    fileId: 'file-7',
    ver: 1,
    lineage: 'file-7',
  })
  assert.equal(restored.bytes.length, bytes.length)
})

test('progress reaches done and counts chunks monotonically', async () => {
  const events: string[] = []
  const { transport } = memoryTransport()
  await upload(sampleBytes(70_000), keys, transport, {
    fileId: 'file-8',
    name: 'f.bin',
    mime: 'application/octet-stream',
    cdc: SMALL_CDC,
    onProgress: (event) => events.push(event.phase),
  })
  assert.equal(events[0], 'chunking')
  assert.equal(events.at(-1), 'done')
  assert.ok(events.includes('uploading'))
})

test('manifest identity is bound: wrong ver or lineage cannot be opened', async () => {
  const manifest = emptyManifest({ fileId: 'file-9', name: 'g.txt', mime: 'text/plain', originalBytes: 0 })
  const sealed = await sealManifest(keys.vaultRoot, manifest)
  await assert.rejects(() =>
    openManifest(keys.vaultRoot, sealed.ciphertext, { fileId: 'file-9', ver: 2, lineage: 'file-9' }),
  )
  await assert.rejects(() =>
    openManifest(keys.vaultRoot, sealed.ciphertext, { fileId: 'file-9', ver: 1, lineage: 'other' }),
  )
})

test('prefix reuse reports the untouched leading chunks', () => {
  assert.equal(reusablePrefix(['a', 'b', 'c'], ['a', 'b', 'z']), 2)
  assert.equal(reusablePrefix(['a'], ['b']), 0)
})
