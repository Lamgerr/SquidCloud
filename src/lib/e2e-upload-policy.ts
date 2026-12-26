/** Upload key policy. New E2E v4 writes never escrow; legacy reads still need escrow. */
export const V4_KEY_LABEL = "e2e_v4";

type KeyMetadata = { encryptionKey?: string; v4Salt?: string };

/**
 * Values allowed in `files.encryption_key`. Every one is a label or a salted
 * fingerprint — none can decrypt anything. The DB trigger
 * (20261226180000_no_plaintext_key_material.sql) rejects anything else, so this
 * list and that migration must move together.
 */
export const KEY_LABEL_PATTERN =
  /^(e2e_v4|v5_client_held|v5:[A-Za-z0-9_-]+|managed_key|byok_encrypted|sha256:[0-9a-f]{64}|v3_(byok|unique|custom)_.+|shaok:.+|v4:[A-Za-z0-9_-]+)$/;

export function isKeyLabel(value: string | null | undefined): boolean {
  return typeof value === "string" && KEY_LABEL_PATTERN.test(value);
}

export function isLegacyManagedUpload(meta: KeyMetadata): boolean {
  return meta.encryptionKey === "managed_key";
}

export function shouldEscrowKey(meta: KeyMetadata): boolean {
  return isLegacyManagedUpload(meta);
}

/** Thrown before any byte is uploaded when a caller would have escrowed a key. */
export class EscrowRefusedError extends Error {
  constructor() {
    super(
      "This upload would hand the file key to the server. Unlock your vault or enable BYOK, then retry.",
    );
    this.name = "EscrowRefusedError";
  }
}

/** Raw key material is anything a client could decrypt with: long, unlabelled. */
export function looksLikeKeyMaterial(value: string | null | undefined): boolean {
  if (typeof value !== "string") return false;
  if (isKeyLabel(value)) return false;
  return value.trim().length >= 32;
}

export function assertUploadKeyIsClientHeld(meta: KeyMetadata): void {
  if (shouldEscrowKey(meta) || looksLikeKeyMaterial(meta.encryptionKey)) {
    throw new EscrowRefusedError();
  }
}

/** New uploads need a client-held key: either E2E v4 (unlocked vault) or
 *  BYOK. Without one, the legacy path would escrow a raw AES key. */
export function canStartUpload(state: { v4Prepared: boolean; byokActive: boolean }): boolean {
  return state.v4Prepared || state.byokActive;
}
