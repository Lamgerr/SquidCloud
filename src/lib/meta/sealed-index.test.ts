// Run: node --experimental-strip-types --test src/lib/meta/sealed-index.test.ts
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { deriveIndexKeys } from './keys.ts'
import { memoryStore } from './store.ts'
import { SealedMetadataIndex } from './index.ts'
import { ChainError } from './segment.ts'
import type { Entry } from './segment.ts'

const master = new Uint8Array(32).fill(7)
const entry = (id: string, name: string, parent = ''): Entry => ({
  id,
  name,
  mime: 'application/pdf',
  size: 2048,
  parent,
  createdAt: '2026-12-27T00:00:00.000Z',
})

const boot = async (checkpointEvery = 50) => {
  const keys = await deriveIndexKeys(master)
  const store = memoryStore()
  const opened = await SealedMetadataIndex.open({ keys, store, checkpointEvery })
  return { keys, store, index: opened.index }
}

test('empty chain opens with no entries', async () => {
  const { index } = await boot()
  assert.equal(index.head.epoch, 0)
  assert.deepEqual(index.list(), [])
})

test('entry round-trips through seal and reopen', async () => {
  const { keys, store, index } = await boot()
  index.put(entry('a', 'tax-return-2025.pdf'))
  const pinned = await index.commit()

  const reopened = await SealedMetadataIndex.open({ keys, store, pinned })
  assert.equal(reopened.index.list().length, 1)
  assert.equal(reopened.index.get('a')?.name, 'tax-return-2025.pdf')
  assert.equal(pinned.epoch, 1)
})

test('ciphertext carries no filename', async () => {
  const { store, index } = await boot()
  index.put(entry('a', 'very-distinctive-name.pdf'))
  await index.commit()
  const bytes = store.segments[0].payload
  const text = Buffer.from(bytes).toString('latin1')
  assert.equal(text.includes('very-distinctive'), false)
  assert.equal((bytes.length - 16) % 4096, 0) // minus the fixed GCM tag
})

test('altered payload fails the root check', async () => {
  const { keys, store, index } = await boot()
  index.put(entry('a', 'a.pdf'))
  await index.commit()
  store.rewrite(1, (seg) => {
    seg.payload[16] ^= 0xff
  })
  await assert.rejects(
    () => SealedMetadataIndex.open({ keys, store }),
    (error: unknown) => error instanceof ChainError && (error.kind === 'tamper' || error.kind === 'fork'),
  )
})

test('server rolling the head back is detected', async () => {
  const { keys, store, index } = await boot()
  index.put(entry('a', 'a.pdf'))
  await index.commit()
  index.put(entry('b', 'b.pdf'))
  const pinned = await index.commit()
  store.truncate(1)
  await assert.rejects(
    () => SealedMetadataIndex.open({ keys, store, pinned }),
    (error: unknown) => error instanceof ChainError && error.kind === 'rollback',
  )
})

test('two different roots at the same epoch are detected', async () => {
  const { keys, store, index } = await boot()
  index.put(entry('a', 'a.pdf'))
  const pinned = await index.commit()
  store.rewrite(pinned.epoch, (seg) => {
    seg.root = 'f'.repeat(64)
  })
  await assert.rejects(
    () => SealedMetadataIndex.open({ keys, store, pinned }),
    (error: unknown) => error instanceof ChainError && error.kind === 'fork',
  )
})

test('a missing middle segment is detected', async () => {
  const { keys, store, index } = await boot()
  for (const id of ['a', 'b', 'c']) {
    index.put(entry(id, `${id}.pdf`))
    await index.commit()
  }
  store.segments.splice(1, 1)
  await assert.rejects(
    () => SealedMetadataIndex.open({ keys, store }),
    (error: unknown) => error instanceof ChainError && error.kind === 'gap',
  )
})

test('snapshot epochs rebuild full state without history struggle', async () => {
  const { keys, store, index } = await boot(3)
  for (const id of ['a', 'b', 'c']) {
    index.put(entry(id, `${id}.pdf`))
    await index.commit()
  }
  index.remove('b')
  await index.commit() // epoch 4
  const reopened = await SealedMetadataIndex.open({ keys, store, pinned: null, checkpointEvery: 3 })
  assert.deepEqual(reopened.index.list().map((e) => e.id), ['a', 'c'])
  assert.equal(reopened.verified, 2) // snapshot at 3 plus delta 4
})

test('list and search stay client-side and respect folders', async () => {
  const { index } = await boot()
  index.put(entry('a', 'budget.xlsx', 'finance'))
  index.put(entry('b', 'avatar.png', 'media'))
  index.put(entry('c', 'budget-2024.xlsx', 'finance'))
  assert.deepEqual(index.list('finance').map((e) => e.name), ['budget-2024.xlsx', 'budget.xlsx'])
  assert.deepEqual(index.search('BUDGET').map((e) => e.name), ['budget-2024.xlsx', 'budget.xlsx'])
  assert.equal(index.search('').length, 0)
})

test('a second writer at the same head is refused', async () => {
  const { keys, store, index } = await boot()
  index.put(entry('a', 'a.pdf'))
  await index.commit()
  const other = (await SealedMetadataIndex.open({ keys, store, pinned: await store.head() })).index
  index.put(entry('b', 'b.pdf'))
  await index.commit()
  other.put(entry('c', 'c.pdf'))
  await assert.rejects(
    () => other.commit(),
    (error: unknown) => error instanceof ChainError && error.kind === 'conflict',
  )
})
