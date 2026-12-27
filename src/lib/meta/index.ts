import { ChainError, openSegment, sealSegment } from './segment.ts'
import type { Entry, Op, SegmentPlain } from './segment.ts'
import type { IndexKeys } from './keys.ts'
import type { Head, SegmentStore } from './store.ts'

/** Every Nth epoch is a full snapshot, so opening never replays unbounded history. */
export const CHECKPOINT_EVERY = 50

export interface Pinned {
  epoch: number
  root: string | null
}

export interface OpenArgs {
  keys: IndexKeys
  store: SegmentStore
  pinned?: Pinned | null
  checkpointEvery?: number
}

export interface OpenResult {
  index: SealedMetadataIndex
  head: Head
  verified: number
}

export class SealedMetadataIndex {
  keys: IndexKeys
  store: SegmentStore
  head: Head
  checkpointEvery: number
  entries: Map<string, Entry>
  pending: Op[]

  constructor(args: { keys: IndexKeys; store: SegmentStore; head: Head; checkpointEvery: number; entries: Map<string, Entry> }) {
    this.keys = args.keys
    this.store = args.store
    this.head = args.head
    this.checkpointEvery = args.checkpointEvery
    this.entries = args.entries
    this.pending = []
  }

  static async open(args: OpenArgs): Promise<OpenResult> {
    const every = args.checkpointEvery ?? CHECKPOINT_EVERY
    const head = await args.store.head()
    const pinned = args.pinned ?? null

    if (pinned && head.epoch < pinned.epoch) {
      throw new ChainError('rollback', `server head ${head.epoch} is behind pinned ${pinned.epoch}`)
    }
    if (pinned && head.epoch === pinned.epoch && head.root !== pinned.root) {
      throw new ChainError('fork', `head at epoch ${head.epoch} has a different root`)
    }

    const entries = new Map<string, Entry>()
    if (head.epoch === 0) return { index: new SealedMetadataIndex({ keys: args.keys, store: args.store, head, checkpointEvery: every, entries }), head, verified: 0 }

    // Replay from the latest snapshot at or before the head.
    const base = Math.max(1, Math.floor(head.epoch / every) * every)
    const segments = await args.store.range(base, head.epoch)
    if (segments.length !== head.epoch - base + 1) {
      throw new ChainError('gap', `expected ${head.epoch - base + 1} segments from ${base}, got ${segments.length}`)
    }

    let prev: string | null = base === 1 ? null : (await args.store.range(base - 1, base - 1))[0]?.root ?? null
    for (const seg of segments) {
      if (seg.prevRoot !== prev) {
        throw new ChainError('fork', `segment ${seg.epoch} does not link to its predecessor`)
      }
      const plain = await openSegment(args.keys, seg)
      if (seg.epoch % every === 0 && !plain.base) {
        throw new ChainError('tamper', `segment ${seg.epoch} is not a snapshot`)
      }
      for (const op of plain.ops) {
        if (op.t === 'put') entries.set(op.e.id, op.e)
        else entries.delete(op.id)
      }
      prev = seg.root
    }

    if (prev !== head.root) throw new ChainError('tamper', 'replayed root does not match the server head')
    if (pinned && pinned.epoch >= base) {
      const checkpoint = segments.find((s) => s.epoch === pinned.epoch)
      if (checkpoint && checkpoint.root !== pinned.root) {
        throw new ChainError('fork', `segment ${pinned.epoch} changed under a pinned root`)
      }
    }

    return {
      index: new SealedMetadataIndex({ keys: args.keys, store: args.store, head, checkpointEvery: every, entries }),
      head,
      verified: segments.length,
    }
  }

  put(entry: Entry): void {
    this.entries.set(entry.id, entry)
    this.pending.push({ t: 'put', id: entry.id, e: entry })
  }

  remove(id: string): void {
    this.entries.delete(id)
    this.pending.push({ t: 'del', id })
  }

  get(id: string): Entry | undefined {
    return this.entries.get(id)
  }

  list(parent?: string): Entry[] {
    const all = [...this.entries.values()]
    const scoped = parent === undefined ? all : all.filter((e) => e.parent === parent)
    return scoped.sort((a, b) => a.name.localeCompare(b.name))
  }

  search(query: string): Entry[] {
    const q = query.trim().toLowerCase()
    if (!q) return []
    return this.list().filter((e) => e.name.toLowerCase().includes(q))
  }

  /** Seals pending ops into the next epoch. Snapshot epochs carry the full map. */
  async commit(): Promise<Pinned> {
    const epoch = this.head.epoch + 1
    const base = epoch % this.checkpointEvery === 0
    const ops: Op[] = base
      ? [...this.entries.values()].map((e) => ({ t: 'put', id: e.id, e }) as Op)
      : this.pending
    if (!base && ops.length === 0) return { epoch: this.head.epoch, root: this.head.root }

    const plain: SegmentPlain = { v: 2, epoch, base, ops }
    let seg
    try {
      seg = await sealSegment(this.keys, { epoch, prevRoot: this.head.root, plain })
    } catch (error) {
      throw new ChainError('tamper', `sealing failed: ${String(error)}`)
    }
    await this.store.append(seg)
    this.head = { epoch, root: seg.root }
    this.pending = []
    return this.head
  }
}
