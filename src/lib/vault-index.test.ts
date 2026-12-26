// Run: node --experimental-strip-types --test src/lib/vault-index.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { leakReport, parseV4Tag, resolveEntries, resolveEntry, type FileRowLike } from './vault-index.ts'
import { emptyManifest, sealManifest } from './squid-v5/manifest.ts'
import { memoryManifestStore, type StoredManifest } from './squid-v5/manifest-store.ts'

const vaultRoot = new Uint8Array(32).fill(3)
const otherRoot = new Uint8Array(32).fill(9)

const row = (overrides: Partial<FileRowLike> = {}): FileRowLike => ({
  id: 'file-1',
  name: 'server-visible-name.pdf',
  type: 'application/pdf',
  size: 1234,
  created_at: '2026-12-01T00:00:00Z',
  tags: null,
  ...overrides,
})

async function storedFor(fileId: string, name: string, root = vaultRoot, ver = 1): Promise<StoredManifest> {
  const manifest = { ...emptyManifest({ fileId, name, mime: 'text/plain', originalBytes: 42 }), ver }
  const { ciphertext } = await sealManifest(root, manifest)
  return { fileId, ver, lineage: fileId, ciphertext, origin: 'local', updatedAt: new Date().toISOString() }
}

test('a manifest wins over the row and marks the name device-only', async () => {
  const store = memoryManifestStore([await storedFor('file-1', 'taxes-2026.pdf')])
  const entry = await resolveEntry(row(), { store, vaultRoot })
  assert.equal(entry.name, 'taxes-2026.pdf')
  assert.equal(entry.nameSource, 'manifest')
  assert.equal(entry.serverKnowsName, false)
  assert.equal(entry.size, 42)
  assert.equal(entry.decryptable, true)
})

test('a locked vault falls back to the row and says the server knows the name', async () => {
  const store = memoryManifestStore([await storedFor('file-1', 'taxes-2026.pdf')])
  const entry = await resolveEntry(row(), { store, vaultRoot: null })
  assert.equal(entry.name, 'server-visible-name.pdf')
  assert.equal(entry.nameSource, 'row')
  assert.equal(entry.serverKnowsName, true)
  assert.equal(entry.decryptable, false)
})

test('a manifest sealed under another key is ignored, not thrown', async () => {
  const store = memoryManifestStore([await storedFor('file-1', 'taxes-2026.pdf', otherRoot)])
  const entry = await resolveEntry(row(), { store, vaultRoot })
  assert.equal(entry.nameSource, 'row')
  assert.equal(entry.serverKnowsName, true)
})

test('v4 upload metadata supplies the name for legacy rows', async () => {
  const tags = [JSON.stringify({ fileName: 'v4-notes.txt', fileType: 'text/plain', fileSize: 99, v4: {} })]
  const entry = await resolveEntry(row({ tags }), { store: memoryManifestStore(), vaultRoot })
  assert.equal(entry.name, 'v4-notes.txt')
  assert.equal(entry.nameSource, 'v4-tag')
  assert.equal(entry.size, 99)
  // The tag is plaintext in the DB, so the server still reads this name.
  assert.equal(entry.serverKnowsName, true)
})

test('garbage tags do not break resolution', async () => {
  for (const tags of [['not json'], [''], [], null, ['{}']]) {
    const entry = await resolveEntry(row({ tags: tags as string[] | null }), {
      store: memoryManifestStore(),
      vaultRoot,
    })
    assert.equal(entry.name, 'server-visible-name.pdf')
    assert.equal(entry.nameSource, 'row')
  }
})

test('parseV4Tag is tolerant by contract', () => {
  assert.equal(parseV4Tag(null), null)
  assert.equal(parseV4Tag([]), null)
  assert.equal(parseV4Tag(['{bad']), null)
  assert.deepEqual(parseV4Tag(['{"fileName":"a"}']), { fileName: 'a' })
})

test('a store failure is not a resolution failure', async () => {
  const broken = {
    put: async () => {},
    get: async () => { throw new Error('quota exceeded') },
    all: async () => [],
    delete: async () => {},
  }
  const entry = await resolveEntry(row(), { store: broken, vaultRoot })
  assert.equal(entry.name, 'server-visible-name.pdf')
})

test('the leak report counts what the server can still read', async () => {
  const store = memoryManifestStore([
    await storedFor('a', 'local-a.txt'),
    await storedFor('b', 'local-b.txt'),
  ])
  const entries = await resolveEntries(
    [
      row({ id: 'a', name: 'a' }),
      row({ id: 'b', name: 'b' }),
      row({ id: 'c', name: 'c' }),
      row({ id: 'd', name: 'd', tags: [JSON.stringify({ fileName: 'd.txt' })] }),
    ],
    { store, vaultRoot },
  )
  const report = leakReport(entries)
  assert.equal(report.total, 4)
  assert.equal(report.namedLocally, 2)
  assert.equal(report.namedByServer, 2)
  assert.equal(report.serverNameRatio, 0.5)
  assert.deepEqual(report.bySource, { manifest: 2, 'v4-tag': 1, row: 1 })
})

test('every resolved entry keeps the original row for callers that need it', async () => {
  const original = row({ id: 'file-1', storage_path: 'res54_distributed' })
  const entry = await resolveEntry(original, { store: memoryManifestStore(), vaultRoot })
  assert.equal(entry.row, original)
  assert.equal(entry.storage_path, 'res54_distributed')
})
