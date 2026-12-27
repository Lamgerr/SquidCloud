import { ChainError } from './segment.ts'
import type { StoredSegment } from './segment.ts'

export interface Head {
  epoch: number
  root: string | null
}

/** Append-only segment transport. Implementations must refuse to fork the chain. */
export interface SegmentStore {
  head(): Promise<Head>
  append(seg: StoredSegment): Promise<void>
  range(from: number, to: number): Promise<StoredSegment[]>
}

export interface MemoryStore extends SegmentStore {
  segments: StoredSegment[]
  rewrite(epoch: number, mutate: (seg: StoredSegment) => void): void
  truncate(toEpoch: number): void
}

/** Test double that enforces the same linearity the database trigger enforces. */
export function memoryStore(): MemoryStore {
  const segments: StoredSegment[] = []
  return {
    segments,
    async head() {
      const last = segments[segments.length - 1]
      return last ? { epoch: last.epoch, root: last.root } : { epoch: 0, root: null }
    },
    async append(seg) {
      const last = segments[segments.length - 1]
      const epoch = last ? last.epoch : 0
      const root = last ? last.root : null
      if (seg.epoch !== epoch + 1) throw new ChainError('conflict', `epoch ${seg.epoch} does not follow ${epoch}`)
      if (seg.prevRoot !== root) throw new ChainError('conflict', 'prev_root does not match head')
      segments.push(seg)
    },
    async range(from, to) {
      return segments.filter((s) => s.epoch >= from && s.epoch <= to)
    },
    rewrite(epoch, mutate) {
      const seg = segments.find((s) => s.epoch === epoch)
      if (seg) mutate(seg)
    },
    truncate(toEpoch) {
      segments.splice(0, segments.length, ...segments.filter((s) => s.epoch <= toEpoch))
    },
  }
}

interface SupabaseLike {
  from(table: string): any
}

const toBytea = (bytes: Uint8Array): string =>
  '\\x' + [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('')

function fromBytea(value: unknown): Uint8Array {
  if (value instanceof Uint8Array) return value
  const text = String(value ?? '')
  if (text.startsWith('\\x')) {
    const hex = text.slice(2)
    const out = new Uint8Array(hex.length / 2)
    for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16)
    return out
  }
  const raw = atob(text)
  const out = new Uint8Array(raw.length)
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i)
  return out
}

export function supabaseStore(client: SupabaseLike, userId: string): SegmentStore {
  return {
    async head() {
      const { data, error } = await client
        .from('meta_heads')
        .select('epoch,root')
        .eq('user_id', userId)
        .maybeSingle()
      if (error) throw new ChainError('conflict', error.message)
      return { epoch: Number(data?.epoch ?? 0), root: (data?.root as string | null) ?? null }
    },
    async append(seg) {
      const { error } = await client.from('meta_segments').insert({
        user_id: userId,
        epoch: seg.epoch,
        root: seg.root,
        prev_root: seg.prevRoot,
        iv: seg.iv,
        payload: toBytea(seg.payload),
      })
      // The trigger rejects any append that does not extend the head.
      if (error) throw new ChainError('conflict', error.message)
    },
    async range(from, to) {
      const { data, error } = await client
        .from('meta_segments')
        .select('epoch,root,prev_root,iv,payload')
        .eq('user_id', userId)
        .gte('epoch', from)
        .lte('epoch', to)
        .order('epoch', { ascending: true })
      if (error) throw new ChainError('conflict', error.message)
      return (data ?? []).map((row: any) => ({
        epoch: Number(row.epoch),
        root: row.root,
        prevRoot: row.prev_root,
        iv: row.iv,
        payload: fromBytea(row.payload),
      }))
    },
  }
}
