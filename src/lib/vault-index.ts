/**
 * The vault index: where a file's name comes from.
 *
 * Today the Dashboard renders `files.name`, which means the server stores the
 * name in cleartext and the UI has no other source. This module inverts that
 * without a flag day: a name is resolved from the best available source, and the
 * entry records which source it used.
 *
 *   1. sealed manifest (v5)     name lives in ciphertext, decrypted on unlock
 *   2. v4 upload metadata tag   name is plaintext in `files.tags[0]` — transitional
 *   3. the files row            legacy/server-named; `serverKnowsName` is true
 *
 * The point of ranking them, and of returning `serverKnowsName`, is that the leak
 * becomes measurable per workspace instead of being an abstract worry. A UI can
 * show "412 of 900 names are still visible to the server", and that number falls
 * as files are rewritten.
 */

import { openManifest, type FileManifest } from './squid-v5/manifest.ts'
import type { ManifestStore } from './squid-v5/manifest-store.ts'

export type NameSource = 'manifest' | 'v4-tag' | 'sealed' | 'row'

export interface FileRowLike {
  id: string
  name: string
  type?: string | null
  size?: number | null
  created_at?: string | null
  tags?: string[] | null
  encryption_key?: string | null
  [key: string]: unknown
}

export interface VaultEntry<T extends FileRowLike = FileRowLike> extends FileRowLike {
  /** Display name — may differ from `row.name` when a manifest wins. */
  name: string
  nameSource: NameSource
  /** True when the server can read this file's name. Drives the leak report. */
  serverKnowsName: boolean
  /** True when this device can decrypt the content under the current vault session. */
  decryptable: boolean
  row: T
}

export interface ResolveDeps {
  store: ManifestStore
  /** Vault root, or null when the vault is locked. */
  vaultRoot: Uint8Array | null
}

interface V4TagMeta {
  fileName?: string
  fileType?: string
  fileSize?: number
  encryptionKey?: string
  v4?: unknown
}

/** Tolerant parse: legacy rows carry arbitrary JSON in tags[0], or nothing. */
export function parseV4Tag(tags: string[] | null | undefined): V4TagMeta | null {
  if (!Array.isArray(tags) || tags.length === 0) return null
  const first = tags[0]
  if (typeof first !== 'string' || first.trim().length === 0) return null
  try {
    const parsed = JSON.parse(first) as V4TagMeta
    return parsed && typeof parsed === 'object' ? parsed : null
  } catch {
    return null
  }
}

function manifestName(manifest: FileManifest): { name: string; mime?: string } {
  return { name: manifest.name, mime: manifest.mime }
}

/**
 * Resolve one row. Never throws: a corrupt manifest falls back to the row and
 * reports `serverKnowsName: true`, because a name the UI cannot verify locally is
 * a name the server can read.
 */
export async function resolveEntry<T extends FileRowLike>(
  row: T,
  deps: ResolveDeps,
): Promise<VaultEntry<T>> {
  const base = {
    ...row,
    name: row.name,
    nameSource: 'row' as NameSource,
    serverKnowsName: true,
    decryptable: false,
    row,
  }

  const stored = await deps.store.get(row.id).catch(() => null)
  if (stored && deps.vaultRoot) {
    try {
      const manifest = await openManifest(deps.vaultRoot, stored.ciphertext, {
        fileId: stored.fileId,
        ver: stored.ver,
        lineage: stored.lineage,
      })
      const resolved = manifestName(manifest)
      return {
        ...base,
        name: resolved.name,
        type: resolved.mime ?? row.type ?? null,
        size: manifest.originalBytes,
        nameSource: 'manifest',
        serverKnowsName: false,
        decryptable: true,
      }
    } catch {
      // Fall through: an unreadable manifest is not a reason to hide the file.
    }
  }

  const tag = parseV4Tag(row.tags ?? null)
  if (tag?.fileName) {
    return {
      ...base,
      name: tag.fileName,
      type: tag.fileType ?? row.type ?? null,
      size: typeof tag.fileSize === 'number' ? tag.fileSize : row.size ?? null,
      nameSource: 'v4-tag',
      // The name is inside a plaintext tag column, so the server still has it.
      serverKnowsName: true,
      decryptable: deps.vaultRoot !== null,
    }
  }

  return base
}

export async function resolveEntries<T extends FileRowLike>(
  rows: T[],
  deps: ResolveDeps,
): Promise<VaultEntry<T>[]> {
  return Promise.all(rows.map((row) => resolveEntry(row, deps)))
}

export interface LeakReport {
  total: number
  namedLocally: number
  namedByServer: number
  /** 0 = every name is device-only; 1 = the server can read them all. */
  serverNameRatio: number
  bySource: Record<NameSource, number>
}

/** How much of this workspace is still readable as metadata by the server. */
export function leakReport(entries: VaultEntry[]): LeakReport {
  const bySource: Record<NameSource, number> = { manifest: 0, 'v4-tag': 0, row: 0 }
  let namedByServer = 0
  for (const entry of entries) {
    bySource[entry.nameSource]++
    if (entry.serverKnowsName) namedByServer++
  }
  return {
    total: entries.length,
    namedLocally: entries.length - namedByServer,
    namedByServer,
    serverNameRatio: entries.length === 0 ? 0 : namedByServer / entries.length,
    bySource,
  }
}
