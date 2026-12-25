/**
 * One tolerant reader for the chunk index stored on a `files` row.
 *
 * The index has been written in several shapes over the product's life:
 *   - canonical res54:  { fileName, fileType, fileSize, chunks: [...], encryptionKey, ... }
 *   - early v3:         { chunks: { index: { repo, path } } }  (map, not array)
 *   - bridge/CLI:       [ { index, repo, path } ]              (array of locations)
 *   - tebi:             { format: 'tebi_encrypted_v1', chunks: [...] }
 *   - plaintext rows:   no chunk index at all — storage_path IS the object
 * and the index has not always lived at tags[0] (tags get rewritten by the
 * repo-clone and rename paths).
 *
 * Readers used to `JSON.parse(tags[0])` and throw "Failed to parse chunk
 * metadata" when the shape surprised them, which is what users saw when they
 * opened an older file. This module resolves every shape to one structure and
 * reports *why* it failed when it truly cannot.
 */

export interface ParsedChunk {
  index: number;
  totalChunks: number;
  size: number;
  offset: number;
  sha256: string;
  repo?: string;
  path?: string;
  accountId?: number;
  clusterId?: string;
  providerId?: string;
  bucket?: string;
}

export interface ParsedFileMetadata {
  fileName: string;
  fileType: string;
  fileSize: number;
  chunks: ParsedChunk[];
  encryptionKey?: string;
  created?: string;
  previewAvailable: boolean;
  previewType?: string;
  previewPath?: string;
  /** Set when the row also carries v4 sealed-file metadata. */
  v4?: Record<string, any>;
}

export class MetadataUnavailableError extends Error {
  readonly fileId?: string;
  constructor(message: string, fileId?: string) {
    super(message);
    this.name = 'MetadataUnavailableError';
    this.fileId = fileId;
  }
}

type Row = Record<string, any>;

const asString = (v: unknown): string | undefined =>
  typeof v === 'string' && v.length > 0 ? v : undefined;

const asNumber = (v: unknown): number | undefined => {
  const n = typeof v === 'number' ? v : typeof v === 'string' ? Number(v) : NaN;
  return Number.isFinite(n) ? n : undefined;
};

/** Every tag that could hold the index, most likely first. */
function tagCandidates(row: Row): string[] {
  const tags = row?.tags;
  const raw: string[] = [];
  if (typeof tags === 'string') raw.push(tags);
  else if (Array.isArray(tags)) for (const t of tags) if (typeof t === 'string') raw.push(t);
  const isJsonish = (t: string) => {
    const s = t.trim();
    return s.startsWith('{') || s.startsWith('[');
  };
  return [...raw.filter(isJsonish), ...raw.filter(t => !isJsonish(t))];
}

function parseJsonLoose(raw: string): any {
  try { return JSON.parse(raw); } catch { /* fall through */ }
  // Some writers double-encoded the JSON string.
  try {
    const once = JSON.parse(JSON.parse(raw));
    return once;
  } catch { return null; }
}

function normaliseChunks(raw: any, fileSize: number): ParsedChunk[] {
  const entries: any[] = Array.isArray(raw)
    ? raw
    : raw && typeof raw === 'object'
      ? Object.entries(raw).map(([k, v]) => ({ index: Number(k), ...(v as any) }))
      : [];
  const total = entries.length;
  const fallbackSize = total > 0 ? Math.ceil(fileSize / total) : fileSize;
  return entries
    .map((c, i) => {
      const index = asNumber(c?.index) ?? i;
      return {
        index,
        totalChunks: asNumber(c?.totalChunks) ?? total,
        size: asNumber(c?.size) ?? fallbackSize,
        offset: asNumber(c?.offset) ?? index * fallbackSize,
        sha256: asString(c?.sha256) ?? asString(c?.sha) ?? '',
        // `bucket` is a location detail passed alongside `repo`, never a substitute for it:
        // treating it as the repo sent B2 chunks down the cluster path with a bucket name as
        // the repository, and every download came back as a network failure.
        repo: asString(c?.repo) ?? undefined,
        path: asString(c?.path) ?? asString(c?.key) ?? undefined,
        accountId: asNumber(c?.accountId),
        clusterId: asString(c?.clusterId),
        providerId: asString(c?.providerId),
        bucket: asString(c?.bucket),
      } as ParsedChunk;
    })
    .sort((a, b) => a.index - b.index);
}

/** True when a chunk list points at real objects we can fetch. */
function usable(chunks: ParsedChunk[]): boolean {
  return chunks.length > 0 && chunks.every(c => !!c.path) && chunks.some(c => !!c.repo || !!c.providerId);
}

function fromShape(parsed: any, row: Row): ParsedFileMetadata | null {
  if (!parsed) return null;

  // canonical / tebi / v3-map / bridge array
  const container = Array.isArray(parsed)
    ? { chunks: parsed }
    : parsed?.chunks ? parsed
    : parsed?.metadata?.chunks ? parsed.metadata
    : parsed?.chunkLocations ? { chunks: parsed.chunkLocations }
    : null;
  if (!container) return null;

  const chunks = normaliseChunks(container.chunks, asNumber(row?.size) ?? 0);
  if (!chunks.length) return null;

  return {
    fileName: asString(container.fileName) ?? asString(row?.name) ?? 'download',
    fileType: asString(container.fileType) ?? asString(container.mimeType) ?? asString(row?.type) ?? 'application/octet-stream',
    fileSize: asNumber(container.fileSize) ?? asNumber(row?.size) ?? 0,
    chunks,
    encryptionKey: asString(container.encryptionKey) ?? asString(container.key) ?? asString(row?.encryption_key),
    created: asString(container.created) ?? asString(row?.created_at),
    previewAvailable: Boolean(container.previewAvailable),
    previewType: asString(container.previewType),
    previewPath: asString(container.previewPath),
    v4: container.v4 ?? parsed?.v4,
  };
}

/**
 * Resolve the chunk index for a `files` row.
 * Returns null when the row carries no index at all (plaintext object row).
 * Throws MetadataUnavailableError only when an index exists but is unusable.
 */
export function parseChunkMetadata(row: Row): ParsedFileMetadata | null {
  const candidates = tagCandidates(row);
  let sawJson = false;
  let best: ParsedFileMetadata | null = null;

  for (const raw of candidates) {
    const parsed = parseJsonLoose(raw);
    if (!parsed) continue;
    sawJson = true;
    const meta = fromShape(parsed, row);
    if (!meta) continue;
    if (usable(meta.chunks)) return meta;
    best = best ?? meta;
  }

  if (best) return best;
  if (!sawJson) return null;

  throw new MetadataUnavailableError(
    'This file is missing its chunk index. Re-upload it to restore access.',
    asString(row?.id),
  );
}

/** Chunk-level readiness, used by the preview to explain what is missing. */
export function metadataProblem(meta: ParsedFileMetadata | null): string | null {
  if (!meta) return 'This file has no chunk index.';
  if (!meta.chunks.length) return 'This file has no chunks.';
  if (!meta.encryptionKey) return 'This file has no encryption key.';
  return null;
}
