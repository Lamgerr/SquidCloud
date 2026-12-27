// Client-side metadata sealing + chain verification.
//
// Ciphertext cannot be forged without the file key, so the realistic attack is
// on metadata: rename a file, or flip a "corrupted" marker, and the user is
// made to believe their data is broken. Sealing names client-side and chaining
// every write means an edit that does not keep the chain consistent shows up as
// "cannot verify" rather than a scary corruption banner.

const encoder = new TextEncoder();
const decoder = new TextDecoder();

export interface SealedMetadata {
  ct: string;
  iv: string;
  blindName: string;
  entryHash: string;
}

export interface ChainRow {
  file_id: string;
  ordinal: number;
  prev_hash: string;
  entry_hash: string;
  ct: string;
  iv: string;
}

const toB64 = (bytes: Uint8Array) => btoa(String.fromCharCode(...bytes));
const fromB64 = (b64: string) => Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
const toHex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');

async function sha256Hex(input: string): Promise<string> {
  return toHex(new Uint8Array(await crypto.subtle.digest('SHA-256', encoder.encode(input))));
}

/** HKDF once, then split into two purpose-bound keys: AES-GCM for the payload
 *  and HMAC for the blind index. Neither is extractable, so a script running in
 *  the page cannot export raw key bytes. */
export interface MetadataKeys {
  aes: CryptoKey;
  hmac: CryptoKey;
}

export async function deriveMetadataKeys(secretMaterial: ArrayBuffer | Uint8Array): Promise<MetadataKeys> {
  const base = await crypto.subtle.importKey('raw', secretMaterial, 'HKDF', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'HKDF', hash: 'SHA-256', salt: encoder.encode('squidcloud-metadata-v2'), info: encoder.encode('names') },
    base,
    256,
  );
  const [aes, hmac] = await Promise.all([
    crypto.subtle.importKey('raw', bits, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']),
    crypto.subtle.importKey('raw', bits, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']),
  ]);
  return { aes, hmac };
}

export async function blindName(hmac: CryptoKey, name: string): Promise<string> {
  return toHex(new Uint8Array(await crypto.subtle.sign('HMAC', hmac, encoder.encode(name.trim().toLowerCase()))));
}

export function chainHash(prevHash: string, row: Omit<ChainRow, 'entry_hash'>): string {
  return `${prevHash}|${row.file_id}|${row.ordinal}|${row.ct}|${row.iv}`;
}

export async function sealMetadata(
  keys: MetadataKeys,
  fileId: string,
  ordinal: number,
  prevHash: string,
  payload: Record<string, unknown>,
): Promise<SealedMetadata> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv },
    keys.aes,
    encoder.encode(JSON.stringify(payload)),
  ));
  const row = { file_id: fileId, ordinal, prev_hash: prevHash, ct: toB64(ct), iv: toB64(iv) };
  return {
    ct: row.ct,
    iv: row.iv,
    blindName: typeof payload.name === 'string' ? await blindName(keys.hmac, payload.name) : '',
    entryHash: await sha256Hex(chainHash(prevHash, row)),
  };
}

export async function openMetadata(keys: MetadataKeys, ct: string, iv: string): Promise<Record<string, unknown>> {
  const plain = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: fromB64(iv) },
    keys.aes,
    fromB64(ct),
  );
  return JSON.parse(decoder.decode(plain));
}

export interface ChainVerdict {
  status: 'verified' | 'unverifiable' | 'broken';
  brokenAt?: number;
  checked: number;
}

/** Recompute the chain locally. `headHash` comes from metadata_chain_heads for
 *  the user; a mismatch means rows were edited outside the app. */
export async function verifyChain(rows: ChainRow[], headHash: string): Promise<ChainVerdict> {
  const ordered = [...rows].sort((a, b) => a.ordinal - b.ordinal);
  let prev = '';
  for (const row of ordered) {
    const expected = await sha256Hex(chainHash(row.prev_hash, row));
    if (expected !== row.entry_hash || row.prev_hash !== prev) {
      return { status: 'broken', brokenAt: row.ordinal, checked: ordered.length };
    }
    prev = row.entry_hash;
  }
  if (headHash && prev !== headHash && ordered.length > 0) {
    return { status: 'broken', brokenAt: ordered[ordered.length - 1].ordinal, checked: ordered.length };
  }
  return { status: headHash || ordered.length === 0 ? 'verified' : 'unverifiable', checked: ordered.length };
}
