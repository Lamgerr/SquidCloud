import { test } from 'node:test'
import assert from 'node:assert/strict'
import { memoryStore } from './store.ts'
import { openSealedIndex, sealedPut, sealedRemove, sealedCoverage, fetchAllFileRows } from './client.ts'
import type { PinStore } from './client.ts'
import { ChainError } from './segment.ts'
import type { Entry } from './segment.ts'
import type { FileRowLike } from './rows.ts'

const master = new Uint8Array(32).fill(9)
const USER = 'u-1'

const row = (id: string, name: string, parent: string | null = null): FileRowLike => ({
  id,
  name,
  type: 'application/pdf',
  size: 100,
  parent_folder: parent,
  created_at: '2026-12-01T00:00:00.000Z',
})

function pinStore(seed?: Record<string, string>): PinStore & { data: Record<string, string> } {
  const data: Record<string, string> = { ...(seed ?? {}) }
  return {
    data,
    getItem: (k) => data[k] ?? null,
    setItem: (k, v) => {
      data[k] = v
    },
  }
}

const entry = (id: string, name: string): Entry => ({
  id, name, mime: 'text/plain', size: 1, parent: '', createdAt: '2026-12-27T00:00:00.000Z',
})

test('bootstrap migrates every row into the chain', async () => {
  const store = memoryStore()
  const pins = pinStore()
  const rows = [row('a', 'passport.pdf'), row('b', 'taxes.xlsx', 'folder-1'), row('c', 'notes.txt')]
  const session = await openSealedIndex({
    userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows,
  })
  assert.equal(session.bootstrapped, true)
  assert.equal(session.index.head.epoch, 1)
  assert.deepEqual(sealedCoverage(session, rows), { sealed: 3, total: 3 })
  assert.equal(session.index.get('a')?.name, 'passport.pdf')
  assert.equal(session.index.list('folder-1').length, 1)
  assert.ok(pins.data[`squid.meta.pin.${USER}`])
})

test('second open verifies from the pin and does not rebootstrap', async () => {
  const store = memoryStore()
  const pins = pinStore()
  const rows = [row('a', 'one.pdf'), row('b', 'two.pdf')]
  await openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows })

  let loads = 0
  const again = await openSealedIndex({
    userId: USER, master, store, pinStore: pins,
    loadAllRows: async () => { loads++; return rows },
  })
  assert.equal(again.bootstrapped, false)
  assert.equal(loads, 0)
  assert.equal(again.index.get('b')?.name, 'two.pdf')
})

test('an empty account does not mint an empty chain', async () => {
  const store = memoryStore()
  const session = await openSealedIndex({
    userId: USER, master, store, pinStore: pinStore(), loadAllRows: async () => [],
  })
  assert.equal(session.index.head.epoch, 0)
  assert.equal(store.segments.length, 0)
})

test('a truncated server chain is refused on open', async () => {
  const store = memoryStore()
  const pins = pinStore()
  const rows = [row('a', 'one.pdf')]
  const session = await openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows })
  await sealedPut(session, [entry('b', 'two.pdf')], pins)
  store.truncate(session.pin.epoch - 1)
  await assert.rejects(
    () => openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows }),
    (error: unknown) => error instanceof ChainError && error.kind === 'rollback',
  )
})

test('new uploads append an epoch and survive reopen', async () => {
  const store = memoryStore()
  const pins = pinStore()
  const rows = [row('a', 'one.pdf')]
  const session = await openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows })
  const afterPut = await sealedPut(session, [entry('z', 'fresh.csv')], pins)
  assert.equal(afterPut.epoch, 2)

  const reopened = await openSealedIndex({
    userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows,
  })
  assert.equal(reopened.index.get('z')?.name, 'fresh.csv')
})

test('deletes leave a tombstone the reopen respects', async () => {
  const store = memoryStore()
  const pins = pinStore()
  const rows = [row('a', 'one.pdf'), row('b', 'two.pdf')]
  const session = await openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows })
  await sealedRemove(session, ['a'], pins)
  const reopened = await openSealedIndex({ userId: USER, master, store, pinStore: pins, loadAllRows: async () => rows })
  assert.deepEqual(reopened.index.list().map((e) => e.id), ['b'])
})

test('fetchAllFileRows pages past the 1000 row cap', async () => {
  const all = Array.from({ length: 2500 }, (_, i) => row(`id-${i}`, `f${i}.pdf`))
  const calls: Array<[number, number]> = []
  const client = {
    from() {
      const builder: any = {
        select: () => builder,
        eq: () => builder,
        order: () => builder,
        range: (from: number, to: number) => {
          calls.push([from, to])
          return Promise.resolve({ data: all.slice(from, to + 1), error: null })
        },
      }
      return builder
    },
  }
  const rows = await fetchAllFileRows(client, USER)
  assert.equal(rows.length, 2500)
  assert.deepEqual(calls, [[0, 999], [1000, 1999], [2000, 2999]])
})
