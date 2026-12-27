package live.squidcloud.app.data

/**
 * Bridge to the universal TypeScript core (`packages/squid-core`).
 *
 * This is the one place where "backend is universal TS" becomes literal:
 * the vault's zero-knowledge operations — create/unlock the vault, derive
 * keys, encrypt uploads, decrypt previews — are the web client's TypeScript
 * modules (src/lib/zk-mode.ts, e2e-v4*, key-derivation), compiled to a
 * single JS bundle and executed in an embedded JS engine next to the UI:
 * QuickJS on Android, JavaScriptCore on iOS. The wire format is JSON-RPC-ish:
 *
 *   request  {"id": 7, "method": "vault.unlock", "params": {"password": "…"}}
 *   response {"id": 7, "result": {…}} | {"id": 7, "error": {"code": "…", "message": "…"}}
 *
 * Method registry + TS implementation live in packages/squid-core. Until
 * the engine actuals land, [UnavailableTsCore] is wired in and every vault
 * method fails loudly with [TS_CORE_UNAVAILABLE] — the app must never
 * silently treat an encrypted file as plaintext or vice-versa.
 *
 * Everything else (auth, files listing, keys, support) goes through
 * [SquidApi] over HTTPS and needs no JS engine at all.
 */
interface TsCoreBridge {
    suspend fun call(method: String, paramsJson: String = "{}"): String
}

object TsCoreBridgeMethods {
    const val HEALTH = "core.health"
    const val VERSION = "core.version"

    const val VAULT_CREATE = "vault.create"
    const val VAULT_UNLOCK = "vault.unlock"
    const val VAULT_LOCK = "vault.lock"
    const val VAULT_STATE = "vault.state"

    /** Rewrap the master key from the recovery phrase under a new password (Auth.tsx reset). */
    const val VAULT_REWRAP_AFTER_PASSWORD_RESET = "vault.rewrapAfterPasswordReset"

    const val FILE_ENCRYPT_FOR_UPLOAD = "file.encryptForUpload"
    const val FILE_DECRYPT_FOR_PREVIEW = "file.decryptForPreview"
}

const val TS_CORE_UNAVAILABLE = "TS_CORE_UNAVAILABLE"

/**
 * Placeholder until the QuickJS/JavaScriptCore actuals are built.
 * TODO(engine): Android actual wraps app.cash.quickjs (or equivalent)
 * evaluating the squid-core bundle; iOS actual wraps JSContext from
 * JavaScriptCore. Both feed the same JSON protocol to the same TS code.
 */
class UnavailableTsCore : TsCoreBridge {
    override suspend fun call(method: String, paramsJson: String): String {
        if (method == TsCoreBridgeMethods.HEALTH || method == TsCoreBridgeMethods.VERSION) {
            return """{"id":0,"result":{"ready":false,"version":"unavailable"}}"""
        }
        throw SquidApiException(
            "Vault crypto runs in the TypeScript core, which is not embedded in this build yet ($TS_CORE_UNAVAILABLE)."
        )
    }
}
