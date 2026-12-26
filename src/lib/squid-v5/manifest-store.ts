/**
 * Local manifest cache. Stores sealed manifest bytes and their identity, never a
 * decrypted manifest and never a key.
 *
 * The distinction matters for exactly one reason: if this cache is readable by an
 * attacker with the device, they should get ciphertext. Names live inside the
 * ciphertext, so a device-level compromise still requires the vault password.
 */

export interface StoredManifest {
  fileId: string
  ver: number
  lineage: string
  ciphertext: Uint8Array
  /** Where the bytes came from, for diagnostics. Not part of the identity. */
  origin: 'remote' | 'local' | 'import'
  updatedAt: string
}

export interface ManifestStore {
  put(entry: StoredManifest): Promise<void>
  get(fileId: string): Promise<StoredManifest | null>
  all(): Promise<StoredManifest[]>
  delete(fileId: string): Promise<void>
}

export function memoryManifestStore(seed: StoredManifest[] = []): ManifestStore {
  const entries = new Map<string, StoredManifest>(seed.map((entry) => [entry.fileId, entry]))
  return {
    async put(entry) {
      entries.set(entry.fileId, entry)
    },
    async get(fileId) {
      return entries.get(fileId) ?? null
    },
    async all() {
      return [...entries.values()]
    },
    async delete(fileId) {
      entries.delete(fileId)
    },
  }
}

const DB_NAME = 'squidcloud-vault'
const STORE = 'manifests'

function idbAvailable(): boolean {
  return typeof indexedDB !== 'undefined'
}

function request<T>(req: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result)
    req.onerror = () => reject(req.error)
  })
}

/**
 * IndexedDB store, with a memory fallback so SSR, tests and private-mode browsers
 * behave the same instead of throwing. Cache loss is not data loss: manifests are
 * re-fetchable from the server, still encrypted.
 */
export async function openManifestStore(): Promise<ManifestStore> {
  if (!idbAvailable()) return memoryManifestStore()

  const db = await new Promise<IDBDatabase>((resolve, reject) => {
    const open = indexedDB.open(DB_NAME, 1)
    open.onupgradeneeded = () => {
      if (!open.result.objectStoreNames.contains(STORE)) {
        open.result.createObjectStore(STORE, { keyPath: 'fileId' })
      }
    }
    open.onsuccess = () => resolve(open.result)
    open.onerror = () => reject(open.error)
  }).catch(() => null)

  if (!db) return memoryManifestStore()

  const tx = (mode: IDBTransactionMode) => db.transaction(STORE, mode).objectStore(STORE)

  return {
    async put(entry) {
      await request(tx('readwrite').put(entry))
    },
    async get(fileId) {
      return (await request(tx('readonly').get(fileId))) ?? null
    },
    async all() {
      return (await request(tx('readonly').getAll())) ?? []
    },
    async delete(fileId) {
      await request(tx('readwrite').delete(fileId))
    },
  }
}

let shared: Promise<ManifestStore> | null = null

/** One store per page, so the index and the uploader share a cache. */
export function sharedManifestStore(): Promise<ManifestStore> {
  if (!shared) shared = openManifestStore()
  return shared
}
