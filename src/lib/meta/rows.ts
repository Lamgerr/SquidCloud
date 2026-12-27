import type { Entry } from './segment.ts'

/** The subset of a `files` row the index needs. Kept structural so tests and
 *  the dashboard can both pass their own row shapes. */
export interface FileRowLike {
  id: string
  name: string
  type?: string | null
  size?: number | null
  parent_folder?: string | null
  created_at?: string | null
  storage_provider_id?: string | null
}

export function entryFromRow(row: FileRowLike): Entry {
  return {
    id: row.id,
    name: row.name,
    mime: row.type ?? 'application/octet-stream',
    size: Number(row.size ?? 0),
    parent: row.parent_folder ?? '',
    createdAt: row.created_at ?? new Date(0).toISOString(),
    provider: row.storage_provider_id ?? undefined,
  }
}

/** Placeholder written over a plaintext name once the chain holds the real one. */
export const SEALED_NAME = 'sealed'
