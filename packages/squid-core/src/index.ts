import {
  CoreErrorCode,
  type CoreRequest,
  type CoreResponse,
  type VaultStateResult,
} from "./protocol.js";

/**
 * SquidCloud universal TypeScript core — the client logic every app shares.
 *
 * The web client runs these modules in the browser (src/lib/zk-mode.ts,
 * src/lib/e2e-v4*.ts, src/lib/key-derivation.ts, …). The native shells run
 * the compiled bundle of this package in an embedded JS engine through the
 * JSON protocol in protocol.ts, so vault crypto, key derivation and upload
 * chunking exist exactly once, in TypeScript.
 *
 * Status: transport + method registry are real; the vault/file handlers
 * are stubs that fail loudly (NOT_IMPLEMENTED) until each web module is
 * ported behind the bridge. Failing loudly is deliberate — a native build
 * must never present ciphertext as plaintext or skip a lock check.
 *
 * Build: `npm run native:core:tsc` (tsc → dist/). Bundling into a single
 * file for QuickJS/JavaScriptCore is a follow-up (esbuild/rollup step in
 * this package's build script) once the first handlers land.
 */

class CoreError extends Error {
  constructor(
    public code: string,
    message: string
  ) {
    super(message);
  }
}

let vaultUnlocked = false;
let vaultKeyVersion: number | null = null;

function notImplemented(method: string): never {
  throw new CoreError(
    CoreErrorCode.NOT_IMPLEMENTED,
    `${method} is not ported to the native core yet. The web client (src/lib) is the reference implementation.`
  );
}

function requireUnlocked(method: string): void {
  if (!vaultUnlocked) {
    throw new CoreError(CoreErrorCode.VAULT_LOCKED, `${method} requires an unlocked vault.`);
  }
}

const handlers: Record<string, (params: never) => unknown> = {
  "core.health": (): VaultStateResult => ({
    ready: true,
    unlocked: vaultUnlocked,
    keyVersion: vaultKeyVersion,
  }),
  "core.version": () => ({ version: "0.1.0", protocol: 1 }),
  "vault.state": (): VaultStateResult => ({
    ready: true,
    unlocked: vaultUnlocked,
    keyVersion: vaultKeyVersion,
  }),
  "vault.lock": () => {
    vaultUnlocked = false;
    return { locked: true };
  },
  "vault.create": () => notImplemented("vault.create"),
  "vault.rewrapAfterPasswordReset": () => notImplemented("vault.rewrapAfterPasswordReset"),
  "vault.unlock": () => notImplemented("vault.unlock"),
  "file.encryptForUpload": (params: { dataBase64?: string }) => {
    requireUnlocked("file.encryptForUpload");
    if (!params?.dataBase64) {
      throw new CoreError(CoreErrorCode.INTERNAL, "file.encryptForUpload requires dataBase64.");
    }
    return notImplemented("file.encryptForUpload");
  },
  "file.decryptForPreview": () => {
    requireUnlocked("file.decryptForPreview");
    return notImplemented("file.decryptForPreview");
  },
};

/** Handles one JSON-RPC-ish request string; never throws. */
export function handleRequest(raw: string): string {
  let id = 0;
  try {
    const req = JSON.parse(raw) as CoreRequest;
    id = req.id ?? 0;
    const handler = handlers[req.method];
    if (!handler) {
      throw new CoreError(CoreErrorCode.UNKNOWN_METHOD, `Unknown method: ${String(req.method)}`);
    }
    const result = handler((req.params ?? {}) as never);
    const res: CoreResponse = { id, result };
    return JSON.stringify(res);
  } catch (e) {
    const code = e instanceof CoreError ? e.code : CoreErrorCode.INTERNAL;
    const message = e instanceof Error ? e.message : String(e);
    const res: CoreResponse = { id, error: { code, message } };
    return JSON.stringify(res);
  }
}

/**
 * Entry point for embedded engines. The host evaluates the bundle, then
 * calls `globalThis.__squidCore(requestJson) -> responseJson` per call.
 * On the web this same function is available for tests/dev harness.
 */
(globalThis as Record<string, unknown>).__squidCore = handleRequest;

export default handleRequest;
