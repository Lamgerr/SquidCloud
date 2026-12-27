import { deriveIndexKeys } from './keys.ts'
import { SealedMetadataIndex } from './index.ts'
import type { Pinned } from './index.ts'
import { supabaseStore } from './store.ts'
import type { SegmentStore } from './store.ts'
import { entryFromRow } from './rows.ts'
import type { FileRowLike } from './rows.ts'
import type { Entry } from './segment.ts'

export interface PinStore {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
}

export interface SealedSession {
  userId: string
  index: SealedMetadataIndex
  pin: Pinned
  bootstrapped: boolean
  verified: number
}

const pinKey = (userId: string) => `squid.meta.pin.${userId}`

function readPin(store: PinStore | null | undefined, userId: string): Pinned | null {
  if (!store) return null
  try {
    const raw = store.getItem(pinKey(userId))
    if (!raw) return null
    const parsed = JSON.parse(raw) as Pinned
    return typeof parsed?.epoch === 'number' ? parsed : null
  } catch {
    return null
  }
}

export function persistPin(store: PinStore | null | undefined, userId: string, pin: Pinned): void {
  if (!store) return
  try {
    store.setItem(pinKey(userId), JSON.stringify(pin))
  } catch {
    // A full or blocked storage just means we re-verify from genesis next time.
  }
}

export interface OpenOptions {
  userId: string
  master: Uint8Array
  store: SegmentStore
  pinStore?: PinStore | null
  loadAllRows: () => Promise<FileRowLike[]>
}

/** Opens (or bootstraps) the user's chain. Safe to call on every navigation. */
export async function openSealedIndex(options: OpenOptions): Promise<SealedSession> {
  const keys = await deriveIndexKeys(options.master)
  const pinned = readPin(options.pinStore, options.userId)
  const opened = await SealedMetadataIndex.open({ keys, store: options.store, pinned })
  let bootstrapped = false

  if (opened.index.head.epoch === 0) {
    const rows = await options.loadAllRows()
    if (rows.length > 0) {
      for (const row of rows) opened.index.put(entryFromRow(row))
      await opened.index.commit()
      bootstrapped = true
    }
  }

  const pin: Pinned = { epoch: opened.index.head.epoch, root: opened.index.head.root }
  persistPin(options.pinStore, options.userId, pin)
  return {
    userId: options.userId,
    index: opened.index,
    pin,
    bootstrapped,
    verified: opened.verified,
  }
}

export async function sealedPut(
  session: SealedSession,
  entries: Entry[],
  pinStore?: PinStore | null,
): Promise<Pinned> {
  for (const entry of entries) session.index.put(entry)
  const pin = await session.index.commit()
  session.pin = pin
  persistPin(pinStore, session.userId, pin)
  return pin
}

export async function sealedRemove(
  session: SealedSession,
  ids: string[],
  pinStore?: PinStore | null,
): Promise<Pinned> {
  for (const id of ids) session.index.remove(id)
  const pin = await session.index.commit()
  session.pin = pin
  persistPin(pinStore, session.userId, pin)
  return pin
}

/** How much of what the server still serves by name is also in the chain. */
export function sealedCoverage(session: SealedSession, rows: FileRowLike[]): { sealed: number; total: number } {
  let sealed = 0
  for (const row of rows) if (session.index.get(row.id)) sealed++
  return { sealed, total: rows.length }
}

export interface SupabaseLike {
  from(table: string): any
}

/** Pages through every row for the user; PostgREST caps a response at 1000. */
export async function fetchAllFileRows(client: SupabaseLike, userId: string, pageSize = 1000): Promise<FileRowLike[]> {
  const rows: FileRowLike[] = []
  for (let from = 0; ; from += pageSize) {
    const { data, error } = await client
      .from('files')
      .select('id,name,type,size,parent_folder,created_at,storage_provider_id')
      .eq('user_id', userId)
      .order('created_at', { ascending: true })
      .range(from, from + pageSize - 1)
    if (error) throw new Error(error.message)
    const page = (data ?? []) as FileRowLike[]
    rows.push(...page)
    if (page.length < pageSize) return rows
  }
}

export function segmentStoreFor(client: SupabaseLike, userId: string): SegmentStore {
  return supabaseStore(client, userId)
}
