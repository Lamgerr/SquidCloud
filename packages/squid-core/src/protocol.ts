/**
 * Wire protocol between the native shells (Compose UI in `native/`) and
 * this TypeScript core. JSON in, JSON out — the same shape on Android
 * (QuickJS) and iOS (JavaScriptCore), so one TS implementation serves
 * every platform. Keep this file dependency-free: it is the contract.
 *
 *   request  { "id": 7, "method": "vault.unlock", "params": { … } }
 *   ok       { "id": 7, "result": { … } }
 *   error    { "id": 7, "error": { "code": "VAULT_LOCKED", "message": "…" } }
 */

export interface CoreRequest<P = Record<string, unknown>> {
  id: number;
  method: CoreMethod;
  params?: P;
}

export type CoreResponse<R = unknown> =
  | { id: number; result: R }
  | { id: number; error: { code: string; message: string } };

export type CoreMethod =
  | "core.health"
  | "core.version"
  | "vault.create"
  | "vault.unlock"
  | "vault.lock"
  | "vault.state"
  | "vault.rewrapAfterPasswordReset"
  | "file.encryptForUpload"
  | "file.decryptForPreview";

/** Result of `vault.state` / `core.health`. */
export interface VaultStateResult {
  ready: boolean;
  unlocked: boolean;
  keyVersion: number | null;
}

export interface VaultUnlockParams {
  password: string;
}

export interface VaultCreateParams {
  password: string;
}

export interface VaultRewrapAfterPasswordResetParams {
  recoveryPhrase: string;
  newPassword: string;
  encryptedMasterKey: string;
  kdfSalt: string;
  kdfIterations: number;
  keyVersion: number;
}

export interface VaultRewrapAfterPasswordResetResult {
  wrapped: string;
  iv: string;
  salt: string;
  iterations: number;
  version: number;
}

export interface FileEncryptParams {
  /** Base64 of the plaintext chunk(s); chunking policy follows src/lib. */
  dataBase64: string;
  fileName: string;
  mimeType?: string;
}

export interface FileEncryptResult {
  /** Base64 ciphertext ready for the existing upload pipeline. */
  cipherBase64: string;
  /** Serialises into the same file metadata the web client writes. */
  metadata: Record<string, unknown>;
}

export interface FileDecryptParams {
  cipherBase64: string;
  metadata: Record<string, unknown>;
}

export interface FileDecryptResult {
  dataBase64: string;
}

export const CoreErrorCode = {
  UNKNOWN_METHOD: "UNKNOWN_METHOD",
  VAULT_LOCKED: "VAULT_LOCKED",
  VAULT_EXISTS: "VAULT_EXISTS",
  BAD_PASSWORD: "BAD_PASSWORD",
  NOT_IMPLEMENTED: "NOT_IMPLEMENTED",
  INTERNAL: "INTERNAL",
} as const;
