package live.squidcloud.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The universal contract every SquidCloud client speaks. On the web this is
 * `src/lib/api.ts` + the Supabase JS client; here it is the same backend —
 * Supabase Auth, PostgREST tables, and TypeScript Edge Functions — reached
 * over plain HTTPS. No backend code changes: `support-ops` and
 * `api-key-management` are Deno/TypeScript functions the web already calls,
 * and the native app calls them identically.
 *
 * Zero-knowledge note: none of these calls move file keys. Vault unlock /
 * encrypt / decrypt stay client-side in the TS core bridge (TsCoreBridge)
 * exactly as they do in the browser; this API only ever sees ciphertext
 * metadata, mirroring the web client's rules of engagement.
 */
interface SquidApi {
    // Auth (Supabase Auth REST)
    /** Network/region gate the native shell runs before showing auth or files. */
    suspend fun checkAppAccess(): AppAccess = AppAccess()
    suspend fun signIn(email: String, password: String): AuthSession
    suspend fun signUp(email: String, password: String, fullName: String): AuthSession
    suspend fun signOut(session: AuthSession)
    suspend fun refreshSession(refreshToken: String): AuthSession
    suspend fun requestPasswordReset(email: String)
    suspend fun updatePassword(session: AuthSession, newPassword: String)

    // Profile + onboarding
    suspend fun getProfile(session: AuthSession): Profile
    suspend fun completeOnboarding(
        session: AuthSession,
        username: String,
        workspaceName: String,
        photoBytes: ByteArray? = null
    ): Profile

    // Files (PostgREST `files` / `folders`, same queries as src/lib/api.ts)
    suspend fun listFiles(session: AuthSession, parentFolder: String?, workspaceId: String? = null): List<FileItem>
    /** One page of files; the dashboard loads the first screenful before any secondary calls. */
    suspend fun listFilesPage(
        session: AuthSession,
        parentFolder: String?,
        workspaceId: String? = null,
        limit: Int = 60,
        offset: Int = 0
    ): List<FileItem> = listFiles(session, parentFolder, workspaceId).drop(offset).take(limit)
    suspend fun listFolders(session: AuthSession, parentFolder: String?, workspaceId: String? = null): List<FolderItem>
    suspend fun listAllFolders(session: AuthSession, workspaceId: String? = null): List<FolderItem>

    // Dashboard (web: Dashboard.tsx / FilesPage / TrashTab / SharedView / ManageFileRequests)
    suspend fun listTrash(session: AuthSession, workspaceId: String? = null): List<FileItem>
    suspend fun moveFileToTrash(session: AuthSession, fileId: String, originalFolder: String?)
    suspend fun deleteFolder(session: AuthSession, folderId: String)
    suspend fun restoreFromTrash(session: AuthSession, fileId: String)
    suspend fun permanentlyDeleteFile(session: AuthSession, fileId: String)
    suspend fun createFolder(session: AuthSession, name: String, parentFolder: String?, workspaceId: String? = null): FolderItem
    suspend fun moveFile(session: AuthSession, fileId: String, targetFolder: String?)
    suspend fun moveFolder(session: AuthSession, folderId: String, folderName: String, oldPath: String, targetFolder: String?)
    suspend fun listShares(session: AuthSession): List<ShareLink>
    suspend fun getPublication(session: AuthSession, resourceId: String): SitePublication?
    suspend fun revokeFileShare(session: AuthSession, fileId: String)
    suspend fun deleteShare(session: AuthSession, shareId: String)
    suspend fun createFileShare(
        session: AuthSession,
        fileId: String,
        options: ShareOptions = ShareOptions()
    ): ShareResult
    suspend fun createFolderShare(
        session: AuthSession,
        folderId: String,
        options: ShareOptions = ShareOptions()
    ): ShareResult

    // Public share page (web: src/pages/SharePage.tsx + api/internal/vault)
    suspend fun checkShareAccess(
        shareId: String,
        password: String? = null,
        country: String? = null,
        deviceFingerprint: String? = null
    ): PublicShareAccess
    suspend fun getSharedFileInfo(
        shareId: String,
        password: String? = null,
        country: String? = null,
        deviceFingerprint: String? = null
    ): PublicShareFile
    suspend fun getFolderShareContents(
        shareId: String,
        password: String? = null,
        country: String? = null,
        deviceFingerprint: String? = null
    ): List<PublicShareFolderFile>
    /** Releases the chunk index for an authorised share download. */
    suspend fun getShareDownloadIndex(
        shareId: String,
        fileId: String,
        password: String? = null,
        country: String? = null,
        deviceFingerprint: String? = null
    ): PublicShareDownload

    /** Resolves the owner-side file key that a share link may wrap. */
    suspend fun resolveFileKeyForShare(session: AuthSession, fileId: String): String?

    // Vault-encrypted thumbnails (client-side encryption; server stores opaque envelopes)
    suspend fun listFileSnapshots(session: AuthSession): List<FileSnapshotRecord> = emptyList()
    suspend fun putFileSnapshot(
        session: AuthSession,
        fileId: String,
        ciphertext: String,
        iv: String,
        salt: String
    ) = Unit
    suspend fun deleteFileSnapshot(session: AuthSession, fileId: String) = Unit
    suspend fun getFileSnapshotSetting(session: AuthSession): Boolean = false
    suspend fun setFileSnapshotSetting(session: AuthSession, enabled: Boolean) = Unit

    /** Downloads one file through a public share using the released chunk index. */
    suspend fun downloadPublicShare(
        shareId: String,
        item: PublicShareDownload,
        password: String? = null,
        country: String? = null,
        onProgress: (Float) -> Unit = {}
    ): ByteArray


    suspend fun logShareView(shareId: String, country: String? = null)
    suspend fun logShareDownload(
        shareId: String,
        password: String? = null,
        country: String? = null,
        deviceFingerprint: String? = null
    ): PublicShareAccess
    suspend fun listFileRequests(session: AuthSession): List<FileRequest>
    suspend fun createFileRequest(session: AuthSession, title: String): FileRequest
    suspend fun toggleFileRequest(session: AuthSession, id: String, active: Boolean)
    suspend fun deleteFileRequest(session: AuthSession, id: String)
    suspend fun listWorkspaces(session: AuthSession): List<Workspace>
    suspend fun createWorkspace(session: AuthSession, name: String): Workspace

    // Developer API account stats + live endpoint probes (web: DeveloperAPI.tsx)
    suspend fun getApiUsageStats(session: AuthSession): ApiUsageStats
    suspend fun checkApiHealth(): List<EndpointHealth>

    // Developer API keys (edge fn mints, PostgREST lists/deletes)
    suspend fun listApiKeys(session: AuthSession): List<ApiKey>

    /** Returns the full secret exactly once, like the web dialog. */
    suspend fun createApiKey(session: AuthSession, name: String): String
    suspend fun deleteApiKey(session: AuthSession, keyId: String)

    /** Verified TOTP factors for the picker (web: mfaService.listFactors). */
    suspend fun listMfaFactors(session: AuthSession): List<MfaFactor>

    /** TOTP second step (web: mfaService.challengeAndVerify). Returns aal2 session. */
    suspend fun verifyMfa(session: AuthSession, code: String, factorId: String? = null): AuthSession

    /** Success-only security-event via the BFF (web: securityService.trackLogin). */
    suspend fun trackLoginSuccess(session: AuthSession)

    /** Builds the PKCE authorize URL and stores the verifier (web: signInWithOAuth). */
    suspend fun startOAuth(provider: String): String

    /** Validates implicit-flow tokens from a deep link (legacy recovery links). */
    suspend fun exchangeImplicitTokens(accessToken: String, refreshToken: String): AuthSession

    /** Exchanges the deep-link ?code= for a session (web: exchangeCodeForSession). */
    suspend fun exchangeOAuthCode(code: String): AuthSession

    /** Master-key metadata via the BFF (web: POST /api/internal/vault vault-master-meta). */
    suspend fun getVaultMeta(session: AuthSession): VaultMeta?

    /** Persists re-wrapped master key fields (web: master_keys update in Auth.tsx). */
    suspend fun updateMasterKey(session: AuthSession, meta: VaultMeta, rewrapped: RewrappedKey)

    /** Web onboarding security check: a user_passkeys row exists. */
    suspend fun hasRegisteredPasskey(session: AuthSession): Boolean

    /** Web onboarding security check: settings.byok_enabled is true. */
    suspend fun isByokEnabled(session: AuthSession): Boolean

    /**
     * BYOK account-key setup, byte-identical to web setupAccountKey:
     * PBKDF2-HMAC-SHA256 (600k, 32-byte salt) → verification hash stored
     * in user_encryption_settings; the derived key itself never leaves
     * the device (re-derived from the passphrase at unlock time).
     */
    suspend fun setupByokAccountKey(session: AuthSession, password: String)

    /**
     * Vault creation mirroring vault-setup.createVault: writes the wrapped
     * master key (or unwraps the existing one), then derives the zk vault
     * key into VaultSession. False from unlock means no vault exists yet.
     */
    /** Passkey sign-in via the passkey-auth function (web: authenticateWithPasskey). */
    suspend fun passkeySignIn(email: String?): PasskeyOutcome

    /** Passkey registration via the passkey-auth function (web: registerPasskey). */
    suspend fun passkeyRegister(session: AuthSession): PasskeyOutcome

    suspend fun createVault(session: AuthSession, password: String)

    /** Unlocks master + vault keys with [password]. Throws "Incorrect vault password". */
    suspend fun unlockVaultWithPassword(session: AuthSession, password: String): Boolean

    /** Rewrap derivation for password reset (master-key-rewrap.ts Auth.tsx path). */
    suspend fun rewrapMasterKeyFromPhrase(
        session: AuthSession,
        meta: VaultMeta,
        phrase: String,
        newPassword: String
    ): RewrappedKey

    /** Total bytes + file count for the storage card (files.size sum). */
    suspend fun getStorageUsage(session: AuthSession): Pair<Long, Int>

    /** Every live file for the workspace (media backup / library views). */
    suspend fun listAllFiles(session: AuthSession, workspaceId: String? = null): List<FileItem>

    suspend fun listSignals(session: AuthSession): List<SignalItem>
    suspend fun markSignalRead(session: AuthSession, signalId: String)
    suspend fun markAllSignalsRead(session: AuthSession)
    suspend fun clearSignal(session: AuthSession, signalId: String)

    /**
     * Client-side RES54 v4 upload (same pipeline as the web dashboard):
     * S-Hawk manifest scan → signed B2 URLs → client AES-GCM frames → files row.
     * No developer API key is minted or needed.
     */
    suspend fun cloudUploadFile(
        session: AuthSession,
        name: String,
        mime: String,
        bytes: ByteArray,
        parentFolder: String? = null,
        workspaceId: String? = null,
        onProgress: (Int) -> Unit = {}
    ): FileItem

    /** Replaces a text file's content while keeping its id, folder and shares. */
    suspend fun replaceFileContent(
        session: AuthSession,
        file: FileItem,
        bytes: ByteArray,
        onProgress: (Int) -> Unit = {}
    ): FileItem

    /** Streams a content URI a 1 MiB frame at a time, so media backup never loads a video into RAM. */
    suspend fun cloudUploadUri(
        session: AuthSession,
        name: String,
        mime: String,
        sizeBytes: Long,
        uri: String,
        parentFolder: String? = null,
        workspaceId: String? = null,
        onProgress: (Int) -> Unit = {}
    ): FileItem

    /** Downloads and decrypts a file through the client RES54 path. */
    suspend fun cloudDownloadFile(
        session: AuthSession,
        fileId: String,
        onProgress: (Int) -> Unit = {}
    ): ByteArray

    /** Fetches only the chunks a preview needs (v4 frames or v2 chunks). */
    suspend fun previewFile(
        session: AuthSession,
        file: FileItem,
        maxChunks: Int? = 3,
        onProgress: (Float) -> Unit = {}
    ): ByteArray

    /**
     * Streams the decrypted file to an app-private cache file so video/PDF
     * previews never hold a multi-hundred-MB byte array on the heap.
     * Returns the absolute path.
     */
    suspend fun downloadToCache(
        session: AuthSession,
        fileId: String,
        fileName: String,
        onProgress: (Float) -> Unit = {}
    ): String

    /**
     * Opens a seekable decrypted stream for video/audio. Only the chunks the
     * player asks for are fetched, so playback starts before the full file is
     * downloaded.
     */
    suspend fun openMediaStream(session: AuthSession, file: FileItem): MediaStream

    /** Profile names (web: profiles update full_name/display_name). */
    suspend fun updateProfileNames(session: AuthSession, fullName: String, displayName: String)

    /** Notification prefs row (web: user_notification_prefs). */
    suspend fun getNotificationPrefs(session: AuthSession): NotifPrefs

    /** Optimistic single-key pref update (web: subscription-manager/update-prefs). */
    suspend fun updateNotificationPref(session: AuthSession, key: String, value: JsonPrimitive)

    /** Removes all registered passkeys (web: user_passkeys delete). */
    suspend fun deletePasskeys(session: AuthSession)

    /** Starts TOTP enrollment (web: mfa.enroll). Secret shown once. */
    suspend fun enrollTotp(session: AuthSession): TotpEnrollResult

    /** Removes a TOTP factor (web: mfa.unenroll). */
    suspend fun unenrollMfa(session: AuthSession, factorId: String)

    /** Biometric lock settings row (web: user_security_settings). */
    suspend fun getBiometricSettings(session: AuthSession): BioSettings

    /** Mirrors the device app-lock settings so the web sees the same account state. */
    suspend fun setBiometricEnabled(
        session: AuthSession,
        enabled: Boolean,
        biometricEnabled: Boolean = enabled,
        pinHash: String? = null,
        pinSalt: String? = null
    )

    /** Stamps last_pin_auth after a successful prompt (web gate timeout). */
    suspend fun touchBiometricAuth(session: AuthSession)

    /** Creates/refreshes this install's cli_devices row (web: Account settings → Devices). */
    suspend fun registerDevice(session: AuthSession, info: DeviceInfo): RegisteredDevice

    /** Heartbeat; returns the current row so a remote revoke is noticed. */
    suspend fun heartbeatDevice(session: AuthSession, deviceId: String): RegisteredDevice

    /** Work queued by the web app for this phone. */
    suspend fun pollDeviceCommands(session: AuthSession, deviceId: String): List<DeviceCommand>
    suspend fun claimDeviceCommand(session: AuthSession, commandId: String): Boolean
    suspend fun completeDeviceCommand(session: AuthSession, commandId: String, result: JsonObject?, error: String?)

    /** Pairing row that gates storage access; the phone approves it with the web code. */
    suspend fun getBridgeSession(session: AuthSession, bridgeId: String): BridgeSession?
    suspend fun approveBridgeSession(session: AuthSession, bridgeId: String): Boolean

    /**
     * Password change mirroring AccountSettings.handleChangePassword:
     * re-auth current → rewrap master → update password (rollback on
     * failure) → signal. Returns the re-authenticated session.
     */
    suspend fun changePassword(session: AuthSession, currentPassword: String, newPassword: String): AuthSession

    /** Vault erasure via BFF reset-vault after re-auth (VaultRecoveryCard). */
    suspend fun resetVault(session: AuthSession, password: String)

    /** Recovery-phrase unlock: derives the master into VaultSession. */
    suspend fun recoverVaultWithPhrase(phrase: String): Boolean

    /** Best-effort password_changed signal (web: emitSignal in Auth.tsx reset). */
    suspend fun emitPasswordChangedSignal(session: AuthSession)

    // Support (support-ops edge function)
    suspend fun listTickets(session: AuthSession): List<SupportTicket>
    suspend fun getTicketMessages(session: AuthSession, ticketId: String): List<SupportMessage>
    suspend fun replyToTicket(session: AuthSession, ticketId: String, message: String)
    suspend fun createTicket(
        session: AuthSession,
        title: String,
        description: String,
        category: String,
        priority: String
    ): SupportTicket
}

data class SquidConfig(
    val supabaseUrl: String,
    val anonKey: String,
    /** Public web origin — OAuth/recovery returns and the vault BFF live here. */
    val publicAppUrl: String = "https://squidcloud.vercel.app"
) {
    /** Without backend config the app runs on [FakeSquidApi] so every screen renders. */
    val isConfigured: Boolean get() = supabaseUrl.isNotBlank() && anonKey.isNotBlank()
}

class SupabaseHttpApi(private val config: SquidConfig) : SquidApi {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun headers(session: AuthSession? = null, jsonBody: Boolean = false): Map<String, String> {
        val h = mutableMapOf("apikey" to config.anonKey)
        if (session != null) h["Authorization"] = "Bearer ${session.accessToken}"
        if (jsonBody) h["Content-Type"] = "application/json"
        return h
    }

    private suspend fun call(request: HttpRequest): HttpResponse {
        val response = HttpTransport.execute(request)
        if (response.statusCode !in 200..299) {
            val msg = runCatching {
                json.parseToJsonElement(response.body).jsonObject["msg"]?.jsonPrimitive?.contentOrNull
                    ?: json.parseToJsonElement(response.body).jsonObject["error_description"]?.jsonPrimitive?.contentOrNull
                    ?: json.parseToJsonElement(response.body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            throw SquidApiException(msg ?: "Request failed (${response.statusCode})", response.statusCode)
        }
        return response
    }

    private fun parseSession(body: String, fallbackEmail: String = ""): AuthSession {
        val root = json.parseToJsonElement(body).jsonObject
        val user = root["user"]?.jsonObject
        val expiresIn = root.prim("expires_in")?.contentOrNull?.toLongOrNull()
        return AuthSession(
            accessToken = root.str("access_token"),
            refreshToken = root.str("refresh_token"),
            userId = user?.str("id").orEmpty(),
            email = user?.str("email")?.ifBlank { fallbackEmail } ?: fallbackEmail,
            expiresAtEpochSec = expiresIn?.let { (nowSec() + it) },
            fullName = user?.let { (it["user_metadata"] as? JsonObject)?.str("full_name").orEmpty() }
                ?.ifBlank { user.str("full_name") }.orEmpty()
        )
    }

    override suspend fun checkAppAccess(): AppAccess {
        val res = runCatching {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/app-access",
                    headers(jsonBody = true), "{}"
                )
            )
        }.getOrNull() ?: return AppAccess()
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: return AppAccess()
        return AppAccess(
            blocked = root.prim("blocked")?.contentOrNull == "true",
            type = root.str("type"),
            reason = root.str("reason"),
            detected = root.str("detected"),
            country = root.strOrNull("country"),
            reference = root.str("reference")
        )
    }

    override suspend fun signIn(email: String, password: String): AuthSession {
        val body = buildJsonObject {
            put("email", email); put("password", password)
        }.toString()
        val res = try {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/auth/v1/token?grant_type=password",
                    headers(jsonBody = true), body
                )
            )
        } catch (e: SquidApiException) {
            // AuthContext maps GoTrue's wording to the friendlier one.
            if (e.message?.contains("Invalid login credentials") == true) {
                throw SquidApiException("Invalid email or password", e.statusCode)
            }
            throw e
        }
        val session = parseSession(res.body, email).withAal()
        // login_sessions insert (AuthContext.signIn) — best effort.
        runCatching { insertLoginSession(session) }
        return session
    }

    private suspend fun insertLoginSession(session: AuthSession) {
        val ua = platformUserAgent()
        val deviceName = if (ua.contains("Android") || ua.contains("iPhone") || ua.contains("iPad")) {
            "Mobile Device"
        } else {
            "Desktop"
        }
        val body = buildJsonObject {
            put("user_id", session.userId)
            put("user_agent", ua)
            put("device_name", deviceName)
            put("last_active", nowIsoUtc())
        }.toString()
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/login_sessions",
                headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                body
            )
        )
    }

    private fun jwtAalClaim(token: String): String? {
        val payload = token.split(".").getOrNull(1) ?: return null
        return runCatching {
            val decoded = base64UrlDecode(payload).decodeToString()
            json.parseToJsonElement(decoded).jsonObject.strOrNull("aal")
        }.getOrNull()
    }

    /** aal2 gate: current level aal1 with a verified TOTP factor (getAuthenticatorAssuranceLevel). */
    private suspend fun AuthSession.withAal(): AuthSession {
        // The aal level travels in the access-token JWT claim (`aal`), not in
        // GET /auth/v1/user (which only lists factors). Reading the claim
        // prevents re-prompting for TOTP on every refresh/launch.
        val claim = jwtAalClaim(accessToken)
        if (claim == "aal2") return this
        val required = runCatching {
            val res = call(
                HttpRequest("GET", "${config.supabaseUrl}/auth/v1/user", headers(this))
            )
            val user = json.parseToJsonElement(res.body).jsonObject
            val aal = claim ?: user.str("aal")
            val factors = user["factors"] as? JsonArray
            val hasTotp = factors?.any { f ->
                val o = f as? JsonObject
                o?.str("factor_type") == "totp" && o.str("status") == "verified"
            } == true
            aal != "aal2" && hasTotp
        }.getOrDefault(false)
        return if (required) copy(aal2Required = true) else this
    }

    override suspend fun signUp(email: String, password: String, fullName: String): AuthSession {
        // Server-side abuse gate first. Fail closed: the auth.users trigger
        // rejects an email signup unless this guard recorded an allowed decision.
        var guardAllowed = false
        try {
            val guardBody = buildJsonObject { put("email", email) }.toString()
            val guardRes = HttpTransport.execute(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/kza-signup-guard",
                    headers(jsonBody = true), guardBody
                )
            )
            if (guardRes.statusCode !in 200..299) {
                throw SquidApiException("Signup blocked: verification is temporarily unavailable. Please try again.")
            }
            val guard = json.parseToJsonElement(guardRes.body).jsonObject
            val allowed = (guard["allowed"] as? JsonPrimitive)?.booleanOrNull == true
            if (!allowed) {
                val reasons = (guard["reasons"] as? JsonArray)?.mapNotNull { el ->
                    (el as? JsonPrimitive)?.contentOrNull
                        ?: (el as? JsonObject)?.let { it.str("reason").ifBlank { it.str("code") } }
                }?.filter { it.isNotBlank() } ?: emptyList()
                throw SquidApiException(guardMessage(reasons))
            }
            guardAllowed = true
        } catch (e: SquidApiException) {
            throw e
        } catch (e: Throwable) {
            throw SquidApiException("Signup blocked: verification is temporarily unavailable. Please try again.")
        }
        if (!guardAllowed) {
            throw SquidApiException("Signup blocked: verification is temporarily unavailable. Please try again.")
        }
        val body = buildJsonObject {
            put("email", email); put("password", password)
            put("data", buildJsonObject { put("full_name", fullName) })
            put("email_redirect_to", "${config.publicAppUrl}/dashboard")
        }.toString()
        val res = call(
            HttpRequest("POST", "${config.supabaseUrl}/auth/v1/signup", headers(jsonBody = true), body)
        )
        // Email-confirmation projects answer 200 with no session — the caller
        // shows the "Account created" verification message and keeps no session.
        return runCatching { parseSession(res.body, email).withAal() }
            .getOrElse { AuthSession("", "", "", email) }
    }

    override suspend fun signOut(session: AuthSession) {
        runCatching {
            call(HttpRequest("POST", "${config.supabaseUrl}/auth/v1/logout", headers(session)))
        }
    }

    override suspend fun requestPasswordReset(email: String) {
        val body = buildJsonObject { put("email", email) }.toString()
        val redirect = encode("live.squidcloud.app://auth?type=recovery")
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/auth/v1/recover?redirect_to=$redirect",
                headers(jsonBody = true), body
            )
        )
    }

    override suspend fun updatePassword(session: AuthSession, newPassword: String) {
        val body = buildJsonObject { put("password", newPassword) }.toString()
        call(
            HttpRequest(
                "PUT", "${config.supabaseUrl}/auth/v1/user",
                headers(session, jsonBody = true), body
            )
        )
    }

    override suspend fun listMfaFactors(session: AuthSession): List<MfaFactor> {
        val res = call(
            HttpRequest("GET", "${config.supabaseUrl}/auth/v1/user", headers(session))
        )
        val user = json.parseToJsonElement(res.body).jsonObject
        val factors = user["factors"] as? JsonArray ?: return emptyList()
        return factors.mapNotNull { f ->
            val o = f as? JsonObject ?: return@mapNotNull null
            if (o.str("factor_type") == "totp" && o.str("status") == "verified") {
                MfaFactor(o.str("id"), o.str("friendly_name"))
            } else null
        }
    }

    override suspend fun verifyMfa(session: AuthSession, code: String, factorId: String?): AuthSession {
        val userRes = call(
            HttpRequest("GET", "${config.supabaseUrl}/auth/v1/user", headers(session))
        )
        val user = json.parseToJsonElement(userRes.body).jsonObject
        val factors = user["factors"] as? JsonArray
        val verified = factors.orEmpty().mapNotNull { f ->
            val o = f as? JsonObject ?: return@mapNotNull null
            if (o.str("factor_type") == "totp" && o.str("status") == "verified") o.str("id") else null
        }
        val chosen = factorId?.takeIf { it.isNotBlank() && it in verified } ?: verified.firstOrNull()
            ?: throw SquidApiException("No authenticator factor found for this account.")
        val challengeBody = buildJsonObject {}.toString()
        val challengeRes = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/auth/v1/factors/$chosen/challenge",
                headers(session, jsonBody = true), challengeBody
            )
        )
        val challengeId = json.parseToJsonElement(challengeRes.body).jsonObject.str("id")
        if (challengeId.isBlank()) throw SquidApiException("Could not start verification. Try again.")
        val verifyBody = buildJsonObject {
            put("challenge_id", challengeId); put("code", code)
        }.toString()
        val verifyRes = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/auth/v1/factors/$chosen/verify",
                headers(session, jsonBody = true), verifyBody
            )
        )
        return parseSession(verifyRes.body, session.email)
    }

    override suspend fun trackLoginSuccess(session: AuthSession) {
        if (session.accessToken.isBlank()) return
        // Best-effort client IP for audit logging (web: cloudflare trace, 3s).
        val ip = runCatching {
            val res = HttpTransport.execute(
                HttpRequest("GET", "https://www.cloudflare.com/cdn-cgi/trace")
            )
            res.body.lineSequence().firstOrNull { it.startsWith("ip=") }?.removePrefix("ip=")?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "unknown"
        val body = buildJsonObject {
            put("op", "security-event")
            put("event", buildJsonObject {
                put("event_type", "login_attempt")
                put("ip_address", ip)
                put("user_agent", platformUserAgent())
                put("metadata", buildJsonObject { put("success", true) })
                put("risk_level", "low")
                put("status", "success")
                put("user_id", session.userId)
                put("timestamp", nowIsoUtc())
            })
        }.toString()
        runCatching {
            call(
                HttpRequest(
                    "POST", "${config.publicAppUrl}/api/internal/vault",
                    headers(session, jsonBody = true), body
                )
            )
        }
    }

    override suspend fun startOAuth(provider: String): String {
        val verifier = base64UrlEncode(randomBytes(32))
        SessionStore.savePkceVerifier(verifier)
        val challenge = sha256Base64Url(verifier)
        // Native return: app scheme, NOT the web callback. The https
        // redirect lands in the browser (session completes there and the
        // web app opens its dashboard — the stuck loop); the scheme
        // delivers ?code= back into the app for PKCE exchange above.
        // Requires live.squidcloud.app://oauth/callback in the Supabase
        // project's Auth redirect URL allowlist.
        return "${config.supabaseUrl}/auth/v1/authorize?provider=$provider" +
            "&code_challenge=$challenge&code_challenge_method=s256" +
            "&redirect_to=${encode("live.squidcloud.app://oauth/callback")}"
    }

    override suspend fun exchangeOAuthCode(code: String): AuthSession {
        val verifier = SessionStore.loadPkceVerifier()
            ?: throw SquidApiException("Sign-in expired. Please try signing in again.")
        val body = buildJsonObject {
            put("auth_code", code); put("code_verifier", verifier)
        }.toString()
        return try {
            val res = call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/auth/v1/token?grant_type=pkce",
                    headers(jsonBody = true), body
                )
            )
            parseSession(res.body).withAal()
        } finally {
            SessionStore.clearPkceVerifier()
        }
    }

    override suspend fun getVaultMeta(session: AuthSession): VaultMeta? {
        val body = buildJsonObject { put("op", "vault-master-meta") }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.publicAppUrl}/api/internal/vault",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body).jsonObject
        val wrapped = root.str("encrypted_master_key")
        val salt = root.str("kdf_salt")
        if (wrapped.isBlank() || salt.isBlank()) return null
        return VaultMeta(
            encryptedMasterKey = wrapped,
            kdfSalt = salt,
            kdfIterations = root.prim("kdf_iterations")?.contentOrNull?.toIntOrNull() ?: 100000,
            keyVersion = root.prim("key_version")?.contentOrNull?.toIntOrNull() ?: 1
        )
    }

    override suspend fun updateMasterKey(session: AuthSession, meta: VaultMeta, rewrapped: RewrappedKey) {
        val body = buildJsonObject {
            put("encrypted_master_key", "${rewrapped.wrapped}:${rewrapped.iv}")
            put("kdf_salt", rewrapped.salt)
            put("kdf_iterations", rewrapped.iterations)
            put("key_version", rewrapped.version)
            put("last_rotated", nowIsoUtc())
        }.toString()
        call(
            HttpRequest(
                "PATCH",
                "${config.supabaseUrl}/rest/v1/master_keys?user_id=eq.${session.userId}&key_version=eq.${meta.keyVersion}",
                headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                body
            )
        )
    }

    override suspend fun hasRegisteredPasskey(session: AuthSession): Boolean {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/user_passkeys?select=id&user_id=eq.${session.userId}&limit=1",
                headers(session)
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonArray.isNotEmpty() }
            .getOrDefault(false)
    }

    override suspend fun isByokEnabled(session: AuthSession): Boolean {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/user_encryption_settings?select=settings&user_id=eq.${session.userId}",
                headers(session)
            )
        )
        val row = runCatching {
            json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
        }.getOrNull() ?: return false
        val settings = row["settings"] as? JsonObject ?: return false
        return settings.prim("byok_enabled")?.contentOrNull == "true"
    }

    override suspend fun setupByokAccountKey(session: AuthSession, password: String) {
        // Mirror createKeyVerificationHash + deriveKeyWithArgon2id exactly:
        // random 32-byte salt, PBKDF2-HMAC-SHA256 600k → 32-byte key,
        // verification hash = base64(sha256("SQUID_BYOK_V1" + base64(key))).
        val salt = randomBytes(32)
        val derived = pbkdf2Sha256(password.encodeToByteArray(), salt, 600_000, 32)
        val verificationData = ("SQUID_BYOK_V1" + base64Encode(derived)).encodeToByteArray()
        val hash = base64Encode(sha256(verificationData))
        derived.fill(0)
        val saltB64 = base64Encode(salt)
        val body = buildJsonObject {
            put("user_id", session.userId)
            put(
                "settings", buildJsonObject {
                    put("byok_enabled", true)
                    put("encryption_mode", "account")
                    put("account_key_hash", hash)
                    put("account_key_salt", saltB64)
                    put("strict_mode", true)
                    put("allow_default_fallback", true)
                    put("prompt_every_decrypt", true)
                    put("created_at", nowIsoUtc())
                }
            )
        }.toString()
        call(
            HttpRequest(
                "POST",
                "${config.supabaseUrl}/rest/v1/user_encryption_settings?on_conflict=user_id",
                headers(session, jsonBody = true) +
                    ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                body
            )
        )
    }


    override suspend fun createVault(session: AuthSession, password: String) {
        if (password.length < 8) {
            throw SquidApiException("Master password must be at least 8 characters")
        }
        val meta = getVaultMeta(session)
        val master: ByteArray
        if (meta == null) {
            // initializeMasterKey: random master wrapped with PBKDF2(password, salt32, 600k).
            val salt = randomBytes(32)
            val iv = randomBytes(12)
            master = randomBytes(32)
            val key = withContext(Dispatchers.Default) {
                pbkdf2Sha256(password.encodeToByteArray(), salt, 600_000, 32)
            }
            val wrapped = try {
                AesGcm.encrypt(key, iv, master)
            } finally {
                key.fill(0)
            }
            val body = buildJsonObject {
                put("user_id", session.userId)
                put("encrypted_master_key", "${base64Encode(wrapped)}:${base64Encode(iv)}")
                put("kdf_salt", base64Encode(salt))
                put("kdf_iterations", 600_000)
                put("key_version", 1)
            }.toString()
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/master_keys",
                    headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                    body
                )
            )
            runCatching {
                val rpcBody = buildJsonObject {
                    put("p_key_type", "master_key")
                    put("p_key_id", session.userId)
                    put("p_action", "create")
                    put("p_success", true)
                }.toString()
                call(
                    HttpRequest(
                        "POST", "${config.supabaseUrl}/rest/v1/rpc/log_key_access",
                        headers(session, jsonBody = true), rpcBody
                    )
                )
            }
        } else {
            master = withContext(Dispatchers.Default) { unwrapMaster(password, meta) }
        }
        VaultSession.setMaster(master)
        master.fill(0)
        unlockVaultKey(session, password)
    }

    override suspend fun unlockVaultWithPassword(session: AuthSession, password: String): Boolean {
        val meta = getVaultMeta(session) ?: return false
        val master = withContext(Dispatchers.Default) { unwrapMaster(password, meta) }
        VaultSession.setMaster(master)
        master.fill(0)
        unlockVaultKey(session, password)
        return true
    }

    override suspend fun rewrapMasterKeyFromPhrase(
        session: AuthSession,
        meta: VaultMeta,
        phrase: String,
        newPassword: String
    ): RewrappedKey {
        // Auth.tsx calls rewrapMasterKey(null, "", newPassword, master), so the
        // stored version is always (null?.version || 1) + 1 = 2 (web parity).
        val master = masterFromRecoveryPhrase(phrase)
        try {
            val salt = randomBytes(32)
            val iv = randomBytes(12)
            val key = pbkdf2Sha256(newPassword.encodeToByteArray(), salt, 310_000, 32)
            val wrapped = try {
                AesGcm.encrypt(key, iv, master)
            } finally {
                key.fill(0)
            }
            VaultSession.setMaster(master)
            return RewrappedKey(
                wrapped = base64Encode(wrapped),
                iv = base64Encode(iv),
                salt = base64Encode(salt),
                iterations = 310_000,
                version = 2
            )
        } finally {
            master.fill(0)
        }
    }

    override suspend fun exchangeImplicitTokens(accessToken: String, refreshToken: String): AuthSession {
        val res = call(
            HttpRequest(
                "GET", "${config.supabaseUrl}/auth/v1/user",
                mapOf("apikey" to config.anonKey, "Authorization" to "Bearer $accessToken")
            )
        )
        val user = json.parseToJsonElement(res.body).jsonObject
        val session = AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = user.str("id"),
            email = user.str("email"),
            fullName = (user["user_metadata"] as? JsonObject)?.str("full_name").orEmpty()
        )
        return session.withAal()
    }

    private fun unwrapMaster(password: String, meta: VaultMeta): ByteArray {
        val parts = meta.encryptedMasterKey.split(":")
        if (parts.size != 2) throw SquidApiException("Incorrect vault password")
        val key = pbkdf2Sha256(
            password.encodeToByteArray(),
            base64UrlDecode(meta.kdfSalt),
            meta.kdfIterations,
            32
        )
        val plain = try {
            AesGcm.decrypt(key, base64UrlDecode(parts[1]), base64UrlDecode(parts[0]))
        } finally {
            key.fill(0)
        }
        return plain ?: throw SquidApiException("Incorrect vault password")
    }

    private suspend fun getEncryptionSettings(session: AuthSession): JsonObject {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/user_encryption_settings?select=settings&user_id=eq.${session.userId}",
                headers(session)
            )
        )
        val row = runCatching {
            json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
        }.getOrNull() ?: return JsonObject(emptyMap())
        return row["settings"] as? JsonObject ?: JsonObject(emptyMap())
    }

    override suspend fun listFileSnapshots(session: AuthSession): List<FileSnapshotRecord> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/file_snapshots?select=file_id,ciphertext,iv,salt" +
                    "&user_id=eq.${session.userId}&order=created_at.desc&limit=5000",
                headers(session)
            )
        )
        val rows = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrElse { JsonArray(emptyList()) }
        return rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val fileId = row.str("file_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val cipher = row.str("ciphertext").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val iv = row.str("iv").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val salt = row.str("salt").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            FileSnapshotRecord(fileId, cipher, iv, salt)
        }
    }

    override suspend fun putFileSnapshot(
        session: AuthSession,
        fileId: String,
        ciphertext: String,
        iv: String,
        salt: String
    ) {
        val body = buildJsonObject {
            put("file_id", fileId)
            put("user_id", session.userId)
            put("version", 1)
            put("ciphertext", ciphertext)
            put("iv", iv)
            put("salt", salt)
        }.toString()
        call(
            HttpRequest(
                "POST",
                "${config.supabaseUrl}/rest/v1/file_snapshots?on_conflict=file_id",
                headers(session, jsonBody = true) +
                    ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                body
            )
        )
    }

    override suspend fun deleteFileSnapshot(session: AuthSession, fileId: String) {
        call(
            HttpRequest(
                "DELETE",
                "${config.supabaseUrl}/rest/v1/file_snapshots?file_id=eq.$fileId&user_id=eq.${session.userId}",
                headers(session)
            )
        )
    }

    override suspend fun getFileSnapshotSetting(session: AuthSession): Boolean {
        val settings = runCatching { getEncryptionSettings(session) }.getOrDefault(JsonObject(emptyMap()))
        return (settings["file_snapshots_enabled"] as? JsonPrimitive)?.booleanOrNull ?: false
    }

    override suspend fun setFileSnapshotSetting(session: AuthSession, enabled: Boolean) {
        val settings = getEncryptionSettings(session)
        val updated = buildJsonObject {
            for ((k, v) in settings) put(k, v)
            put("file_snapshots_enabled", enabled)
        }
        upsertEncryptionSettings(session, updated)
    }

    private suspend fun upsertEncryptionSettings(session: AuthSession, settings: JsonObject) {
        val body = buildJsonObject {
            put("user_id", session.userId)
            put("settings", settings)
        }.toString()
        call(
            HttpRequest(
                "POST",
                "${config.supabaseUrl}/rest/v1/user_encryption_settings?on_conflict=user_id",
                headers(session, jsonBody = true) +
                    ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                body
            )
        )
    }

    /** zk-vault-session.unlockVault: legacy salt @310k, v2 random salt @600k provisioned on first unlock. */
    private suspend fun unlockVaultKey(session: AuthSession, password: String) {
        val pw = password.encodeToByteArray()
        val settings = runCatching { getEncryptionSettings(session) }
            .getOrDefault(JsonObject(emptyMap()))
        val legacy = withContext(Dispatchers.Default) {
            pbkdf2Sha256(pw, "squidcloud-vault|${session.userId}".encodeToByteArray(), 310_000, 32)
        }
        val storedSalt = (settings["vault_kdf_salt"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
        var primary: ByteArray
        var fallback: ByteArray? = null
        if (storedSalt != null) {
            primary = withContext(Dispatchers.Default) {
                pbkdf2Sha256(pw, base64UrlDecode(storedSalt), 600_000, 32)
            }
            fallback = legacy
        } else {
            val newSalt = randomBytes(16)
            val upgraded = buildJsonObject {
                for ((k, v) in settings) put(k, v)
                put("vault_kdf_salt", base64Encode(newSalt))
                put("vault_kdf_iterations", 600_000)
                put("vault_kdf_version", 2)
            }
            val ok = runCatching { upsertEncryptionSettings(session, upgraded) }.isSuccess
            if (ok) {
                primary = withContext(Dispatchers.Default) {
                    pbkdf2Sha256(pw, newSalt, 600_000, 32)
                }
                fallback = legacy
            } else {
                primary = legacy
            }
        }
        VaultSession.setVaultKey(primary, fallback)
        primary.fill(0)
        fallback?.fill(0)
        if (fallback == null) legacy.fill(0)
        pw.fill(0)
    }

    private suspend fun invokePasskeyAuth(
        session: AuthSession?,
        body: JsonObject
    ): JsonObject {
        val hdrs = if (session != null) headers(session, jsonBody = true)
        else headers(jsonBody = true) + ("Authorization" to "Bearer ${config.anonKey}")
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/passkey-auth",
                hdrs, body.toString()
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonObject }
            .getOrDefault(JsonObject(emptyMap()))
    }

    override suspend fun passkeySignIn(email: String?): PasskeyOutcome {
        val options = runCatching {
            invokePasskeyAuth(
                null,
                buildJsonObject {
                    put("action", "auth_options")
                    if (email != null) put("email", email) else put("email", JsonNull)
                }
            )
        }.getOrElse { return PasskeyOutcome(available = isPasskeyAvailable(), message = it.message) }
        val publicKey = options["publicKey"] as? JsonObject
            ?: return PasskeyOutcome(available = false)
        val challengeId = options.str("challenge_id")
        return when (val prompt = credentialGet(publicKey.toString())) {
            CredentialPromptResult.Unavailable -> PasskeyOutcome(available = false)
            CredentialPromptResult.Cancelled ->
                PasskeyOutcome(available = true, message = "Passkey sign-in cancelled.")
            is CredentialPromptResult.Error ->
                PasskeyOutcome(available = true, message = prompt.message)
            is CredentialPromptResult.Success -> {
                val assertion = runCatching { json.parseToJsonElement(prompt.responseJson).jsonObject }
                    .getOrNull()
                    ?: return PasskeyOutcome(available = true, message = "Passkey sign-in failed.")
                val verified = runCatching {
                    invokePasskeyAuth(
                        null,
                        buildJsonObject {
                            put("action", "auth_verify")
                            put("challenge_id", challengeId)
                            put("credential", assertion)
                        }
                    )
                }.getOrElse {
                    return PasskeyOutcome(available = true, message = it.message ?: "Passkey sign-in failed.")
                }
                if (verified["email_confirmation_required"]?.let { it is JsonPrimitive && it.content == "true" } == true) {
                    return PasskeyOutcome(
                        available = true,
                        emailConfirmation = true,
                        email = verified.str("email").ifBlank { email }
                    )
                }
                val otp = verified.str("otp")
                val verifiedEmail = verified.str("email")
                if (otp.isBlank() || verifiedEmail.isBlank()) {
                    return PasskeyOutcome(available = true, message = "Passkey sign-in failed.")
                }
                val type = verified.str("verification_type").ifBlank { "magiclink" }
                val verifyBody = buildJsonObject {
                    put("email", verifiedEmail); put("token", otp); put("type", type)
                }.toString()
                val sessionRes = call(
                    HttpRequest(
                        "POST", "${config.supabaseUrl}/auth/v1/verify",
                        headers(jsonBody = true), verifyBody
                    )
                )
                val session = parseSession(sessionRes.body, verifiedEmail).withAal()
                PasskeyOutcome(available = true, session = session, email = verifiedEmail)
            }
        }
    }

    override suspend fun passkeyRegister(session: AuthSession): PasskeyOutcome {
        val options = runCatching {
            invokePasskeyAuth(
                session,
                buildJsonObject {
                    put("action", "register_options")
                    put("user_id", session.userId)
                    put("email", session.email)
                    put("display_name", session.email)
                }
            )
        }.getOrElse { return PasskeyOutcome(available = isPasskeyAvailable(), message = it.message) }
        val publicKey = options["publicKey"] as? JsonObject
            ?: return PasskeyOutcome(available = false)
        val challengeId = options.str("challenge_id")
        return when (val prompt = credentialCreate(publicKey.toString())) {
            CredentialPromptResult.Unavailable -> PasskeyOutcome(available = false)
            CredentialPromptResult.Cancelled ->
                PasskeyOutcome(available = true, message = "Passkey registration was cancelled or failed.")
            is CredentialPromptResult.Error ->
                PasskeyOutcome(available = true, message = prompt.message)
            is CredentialPromptResult.Success -> {
                val credential = runCatching { json.parseToJsonElement(prompt.responseJson).jsonObject }
                    .getOrNull()
                    ?: return PasskeyOutcome(available = true, message = "Passkey registration failed.")
                val attestation = credential["response"]
                    ?.let { it as? JsonObject }?.str("attestationObject").orEmpty()
                val jwk = extractJwkFromAttestation(attestation)
                    ?: return PasskeyOutcome(available = true, message = "Could not read the passkey attestation.")
                val verified = runCatching {
                    invokePasskeyAuth(
                        session,
                        buildJsonObject {
                            put("action", "register_verify")
                            put("user_id", session.userId)
                            put("email", session.email)
                            put("challenge_id", challengeId)
                            put("credential", credential)
                            put("publicKeyJwk", jwk)
                        }
                    )
                }.getOrElse {
                    return PasskeyOutcome(available = true, message = it.message ?: "Passkey registration failed.")
                }
                if (verified["success"]?.let { it is JsonPrimitive && it.content == "true" } == true) {
                    PasskeyOutcome(available = true, registered = true)
                } else {
                    PasskeyOutcome(
                        available = true,
                        message = verified["error"]?.let { (it as? JsonPrimitive)?.contentOrNull }
                            ?: "Passkey registration failed."
                    )
                }
            }
        }
    }

    override suspend fun getStorageUsage(session: AuthSession): Pair<Long, Int> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=size&user_id=eq.${session.userId}",
                headers(session)
            )
        )
        val rows = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(JsonArray(emptyList()))
        var total = 0L
        for (row in rows) {
            val o = row as? JsonObject ?: continue
            total += o.prim("size")?.contentOrNull?.toLongOrNull() ?: 0L
        }
        return total to rows.size
    }

    override suspend fun updateProfileNames(session: AuthSession, fullName: String, displayName: String) {
        val body = buildJsonObject {
            put("full_name", if (fullName.isBlank()) JsonNull else JsonPrimitive(fullName.trim()))
            put("display_name", if (displayName.isBlank()) JsonNull else JsonPrimitive(displayName.trim()))
        }.toString()
        call(
            HttpRequest(
                "PATCH",
                "${config.supabaseUrl}/rest/v1/profiles?id=eq.${session.userId}",
                headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                body
            )
        )
    }

    override suspend fun getNotificationPrefs(session: AuthSession): NotifPrefs {
        val res = runCatching {
            call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/user_notification_prefs?select=*&user_id=eq.${session.userId}",
                    headers(session)
                )
            )
        }.getOrNull() ?: return NotifPrefs()
        val row = runCatching {
            json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
        }.getOrNull() ?: return NotifPrefs()
        fun bool(key: String, default: Boolean): Boolean =
            row.prim(key)?.contentOrNull?.let { it == "true" } ?: default
        return NotifPrefs(
            emailEnabled = bool("email_enabled", true),
            popupEnabled = bool("popup_enabled", true),
            warningLeadDays = row.prim("warning_lead_days")?.contentOrNull?.toIntOrNull() ?: 7,
            doNotContact = bool("do_not_contact", false)
        )
    }

    override suspend fun updateNotificationPref(session: AuthSession, key: String, value: JsonPrimitive) {
        val body = buildJsonObject { put(key, value) }.toString()
        runCatching {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/subscription-manager/update-prefs",
                    headers(session, jsonBody = true), body
                )
            )
        }
    }

    override suspend fun deletePasskeys(session: AuthSession) {
        call(
            HttpRequest(
                "DELETE",
                "${config.supabaseUrl}/rest/v1/user_passkeys?user_id=eq.${session.userId}",
                headers(session)
            )
        )
    }

    override suspend fun enrollTotp(session: AuthSession): TotpEnrollResult {
        val body = buildJsonObject { put("factor_type", "totp") }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/auth/v1/factors",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body).jsonObject
        val totp = root["totp"] as? JsonObject
        return TotpEnrollResult(
            factorId = root.str("id"),
            secret = totp?.str("secret").orEmpty()
        )
    }

    override suspend fun unenrollMfa(session: AuthSession, factorId: String) {
        call(
            HttpRequest(
                "DELETE", "${config.supabaseUrl}/auth/v1/factors/$factorId",
                headers(session)
            )
        )
    }

    override suspend fun getBiometricSettings(session: AuthSession): BioSettings {
        val res = runCatching {
            call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/user_security_settings?select=*&user_id=eq.${session.userId}",
                    headers(session)
                )
            )
        }.getOrNull() ?: return BioSettings()
        val row = runCatching {
            json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
        }.getOrNull() ?: return BioSettings()
        fun bool(key: String): Boolean = row.prim(key)?.contentOrNull == "true"
        return BioSettings(
            enabled = bool("biometric_enabled"),
            requireOnStartup = bool("require_pin_on_startup"),
            timeoutMinutes = row.prim("pin_timeout")?.contentOrNull?.toIntOrNull() ?: 5,
            lastAuthIso = row.strOrNull("last_pin_auth")
        )
    }

    override suspend fun setBiometricEnabled(
        session: AuthSession,
        enabled: Boolean,
        biometricEnabled: Boolean,
        pinHash: String?,
        pinSalt: String?
    ) {
        if (enabled) {
            // Mirror enableBiometric() upsert exactly (flat columns).
            val flat = buildJsonObject {
                put("user_id", session.userId)
                put("pin_enabled", true)
                put("biometric_enabled", biometricEnabled)
                put("pin_hash", pinHash.orEmpty())
                put("pin_salt", pinSalt.orEmpty())
                put("require_pin_on_startup", true)
                put("require_pin_for_shares", true)
                put("require_pin_for_settings", true)
                put("require_pin_for_vault", true)
                put("pin_timeout", 5)
                put("pin_attempts", 0)
                put("pin_locked_until", JsonNull)
                put("updated_at", nowIsoUtc())
            }.toString()
            call(
                HttpRequest(
                    "POST",
                    "${config.supabaseUrl}/rest/v1/user_security_settings?on_conflict=user_id",
                    headers(session, jsonBody = true) +
                        ("Prefer" to "resolution=merge-duplicates,return=minimal"),
                    flat
                )
            )
        } else {
            val body = buildJsonObject {
                put("pin_enabled", false)
                put("biometric_enabled", false)
            }.toString()
            call(
                HttpRequest(
                    "PATCH",
                    "${config.supabaseUrl}/rest/v1/user_security_settings?user_id=eq.${session.userId}",
                    headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                    body
                )
            )
        }
    }

    override suspend fun registerDevice(session: AuthSession, info: DeviceInfo): RegisteredDevice {
        val base = "${config.supabaseUrl}/rest/v1/cli_devices"
        val query = "$base?user_id=eq.${session.userId}" +
            "&machine_id=eq.${encode(info.deviceId)}&client_id=eq.squidcloud-native" +
            "&select=id,status,is_banned,last_used_at&limit=1"
        val existing = call(HttpRequest("GET", query, headers(session)))
        val rows = runCatching { json.parseToJsonElement(existing.body).jsonArray }.getOrDefault(emptyList())
        val capabilities = buildJsonObject {
            put("preview", true)
            put("device_commands", true)
            put("storage_bridge", true)
        }
        val fields = buildJsonObject {
            put("device_name", info.name)
            put("platform", info.platform)
            put("user_agent", platformUserAgent())
            put("app_version", info.appVersion)
            put("os_version", info.osVersion)
            put("device_model", info.model)
            put("device_brand", info.brand)
            put("device_secret_hash", sha256Hex(deviceSecret()))
            put("capabilities", capabilities)
            put("last_used_at", nowIsoUtc())
        }
        if (rows.isNotEmpty()) {
            val id = (rows.first() as? JsonObject)?.str("id").orEmpty()
            if (id.isNotBlank()) {
                val patched = runCatching {
                    call(
                        HttpRequest(
                            "PATCH", "$base?id=eq.${encode(id)}",
                            headers(session, jsonBody = true) + mapOf("Prefer" to "return=representation"),
                            fields.toString()
                        )
                    )
                }
                if (patched.isSuccess) return parseDevice(patched.getOrThrow().body, id)
                // A reinstall has a new secret and the old row is immutable;
                // drop this install's row and register it fresh.
                runCatching { call(HttpRequest("DELETE", "$base?id=eq.${encode(id)}", headers(session))) }
            }
        }
        val create = buildJsonObject {
            put("user_id", session.userId)
            put("machine_id", info.deviceId)
            put("client_id", "squidcloud-native")
            put("scope", "read write")
            put("status", "active")
            put("authorized_at", nowIsoUtc())
            fields.forEach { (k, v) -> put(k, v) }
        }
        val res = call(
            HttpRequest(
                "POST", base,
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=representation"),
                create.toString()
            )
        )
        return parseDevice(res.body, "")
    }

    override suspend fun pollDeviceCommands(session: AuthSession, deviceId: String): List<DeviceCommand> {
        val now = nowIsoUtc()
        val url = "${config.supabaseUrl}/rest/v1/device_commands" +
            "?device_id=eq.${encode(deviceId)}&status=eq.queued&expires_at=gt.${encode(now)}" +
            "&order=created_at.asc&limit=8&select=id,kind,payload,created_at"
        val res = call(HttpRequest("GET", url, headers(session)))
        val arr = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList())
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.strOrNull("id") ?: return@mapNotNull null
            DeviceCommand(
                id = id,
                kind = o.strOrNull("kind") ?: "ping",
                payload = o["payload"]?.jsonObject ?: JsonObject(emptyMap()),
                createdAt = o.strOrNull("created_at") ?: ""
            )
        }
    }

    override suspend fun claimDeviceCommand(session: AuthSession, commandId: String): Boolean {
        val body = buildJsonObject {
            put("status", "running")
            put("claimed_at", nowIsoUtc())
        }.toString()
        val res = call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/device_commands?id=eq.${encode(commandId)}&status=eq.queued",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=representation"),
                body
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonArray.isNotEmpty() }.getOrDefault(false)
    }

    override suspend fun completeDeviceCommand(
        session: AuthSession,
        commandId: String,
        result: JsonObject?,
        error: String?
    ) {
        val body = buildJsonObject {
            put("status", if (error == null) "done" else "failed")
            put("completed_at", nowIsoUtc())
            if (result != null) put("result", result)
            if (error != null) put("error", error.take(500))
        }.toString()
        runCatching {
            call(
                HttpRequest(
                    "PATCH", "${config.supabaseUrl}/rest/v1/device_commands?id=eq.${encode(commandId)}",
                    headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"),
                    body
                )
            )
        }
    }

    override suspend fun getBridgeSession(session: AuthSession, bridgeId: String): BridgeSession? {
        val url = "${config.supabaseUrl}/rest/v1/device_bridge_sessions" +
            "?id=eq.${encode(bridgeId)}&select=id,device_id,code_hash,code_salt,status,expires_at&limit=1"
        val res = call(HttpRequest("GET", url, headers(session)))
        val arr = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList())
        val o = arr.firstOrNull() as? JsonObject ?: return null
        return BridgeSession(
            id = o.strOrNull("id") ?: bridgeId,
            deviceId = o.strOrNull("device_id") ?: "",
            codeHash = o.strOrNull("code_hash") ?: "",
            codeSalt = o.strOrNull("code_salt") ?: "",
            status = o.strOrNull("status") ?: "pending",
            expiresAt = o.strOrNull("expires_at") ?: ""
        )
    }

    override suspend fun approveBridgeSession(session: AuthSession, bridgeId: String): Boolean {
        val body = buildJsonObject {
            put("p_bridge_id", bridgeId)
            put("p_device_secret", deviceSecret())
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/approve_device_bridge",
                headers(session, jsonBody = true),
                body
            )
        )
        return res.body.trim() == "true"
    }

    override suspend fun heartbeatDevice(session: AuthSession, deviceId: String): RegisteredDevice {
        val body = buildJsonObject { put("last_used_at", nowIsoUtc()) }.toString()
        val res = call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/cli_devices?id=eq.${encode(deviceId)}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=representation"),
                body
            )
        )
        return parseDevice(res.body, deviceId)
    }

    private fun parseDevice(body: String, fallbackId: String): RegisteredDevice {
        val obj = runCatching {
            val root = json.parseToJsonElement(body)
            (root as? JsonArray)?.firstOrNull()?.jsonObject ?: root.jsonObject
        }.getOrNull() ?: return RegisteredDevice(fallbackId, "revoked", true, null)
        val id = obj.strOrNull("id") ?: fallbackId
        val status = obj.strOrNull("status") ?: "active"
        val banned = (obj["is_banned"] as? JsonPrimitive)?.content == "true" 
        return RegisteredDevice(
            id = id,
            status = status,
            banned = banned || status == "banned" || status == "revoked",
            lastUsedAt = obj.strOrNull("last_used_at")
        )
    }

    override suspend fun touchBiometricAuth(session: AuthSession) {
        val body = buildJsonObject { put("last_pin_auth", nowIsoUtc()) }.toString()
        runCatching {
            call(
                HttpRequest(
                    "PATCH",
                    "${config.supabaseUrl}/rest/v1/user_security_settings?user_id=eq.${session.userId}",
                    headers(session, jsonBody = true) + ("Prefer" to "return=minimal"),
                    body
                )
            )
        }
    }

    override suspend fun changePassword(
        session: AuthSession,
        currentPassword: String,
        newPassword: String
    ): AuthSession {
        // 1) Re-authenticate with the current password (web signInWithPassword).
        val reauthBody = buildJsonObject {
            put("email", session.email); put("password", currentPassword)
        }.toString()
        val reauth = try {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/auth/v1/token?grant_type=password",
                    headers(jsonBody = true), reauthBody
                )
            )
        } catch (e: SquidApiException) {
            throw SquidApiException("Current password is incorrect", e.statusCode)
        }
        val authed = parseSession(reauth.body, session.email)

        // 2) Rewrap the master key under the new password first.
        val meta = runCatching { getVaultMeta(authed) }.getOrNull()
        var rewrapped: RewrappedKey? = null
        if (meta != null) {
            val master = unwrapMaster(currentPassword, meta)
            val salt = randomBytes(32)
            val iv = randomBytes(12)
            val key = pbkdf2Sha256(newPassword.encodeToByteArray(), salt, 310_000, 32)
            val wrapped = try {
                AesGcm.encrypt(key, iv, master)
            } finally {
                key.fill(0)
            }
            rewrapped = RewrappedKey(
                wrapped = base64Encode(wrapped),
                iv = base64Encode(iv),
                salt = base64Encode(salt),
                iterations = 310_000,
                version = meta.keyVersion + 1
            )
            try {
                updateMasterKey(authed, meta, rewrapped)
            } finally {
                VaultSession.setMaster(master)
                master.fill(0)
            }
        }

        // 3) Change the auth password; roll the wrapper back on failure.
        try {
            val body = buildJsonObject { put("password", newPassword) }.toString()
            call(
                HttpRequest(
                    "PUT", "${config.supabaseUrl}/auth/v1/user",
                    headers(authed, jsonBody = true), body
                )
            )
        } catch (e: Exception) {
            if (meta != null && rewrapped != null) {
                runCatching {
                    val rollbackBody = buildJsonObject {
                        put("encrypted_master_key", meta.encryptedMasterKey)
                        put("kdf_salt", meta.kdfSalt)
                        put("kdf_iterations", meta.kdfIterations)
                        put("key_version", meta.keyVersion)
                        put("last_rotated", JsonNull)
                    }.toString()
                    call(
                        HttpRequest(
                            "PATCH",
                            "${config.supabaseUrl}/rest/v1/master_keys?user_id=eq.${authed.userId}&key_version=eq.${rewrapped.version}",
                            headers(authed, jsonBody = true) + ("Prefer" to "return=minimal"),
                            rollbackBody
                        )
                    )
                }
            }
            throw e
        }

        emitPasswordChangedSignal(authed)
        return authed
    }

    override suspend fun resetVault(session: AuthSession, password: String) {
        // Verify the current password by re-authenticating (web card flow),
        // then erase through the BFF (confirmation ERASE).
        val reauthBody = buildJsonObject {
            put("email", session.email); put("password", password)
        }.toString()
        val reauth = try {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/auth/v1/token?grant_type=password",
                    headers(jsonBody = true), reauthBody
                )
            )
        } catch (e: SquidApiException) {
            throw SquidApiException("Current password is incorrect", e.statusCode)
        }
        val authed = parseSession(reauth.body, session.email)
        val body = buildJsonObject {
            put("op", "reset-vault")
            put("confirmation", "ERASE")
            put("totpVerified", false)
            put("passkeyVerified", false)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.publicAppUrl}/api/internal/vault",
                headers(authed, jsonBody = true), body
            )
        )
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
        val serverError = root?.str("error")?.takeIf { it.isNotBlank() }
        if (serverError != null) throw SquidApiException(serverError)
        VaultSession.lock()
    }

    override suspend fun recoverVaultWithPhrase(phrase: String): Boolean {
        val master = masterFromRecoveryPhrase(phrase)
        VaultSession.setMaster(master)
        master.fill(0)
        return true
    }

    override suspend fun emitPasswordChangedSignal(session: AuthSession) {
        val body = buildJsonObject {
            put("type", "password_changed")
            put("severity", "warning")
            put("title", "Password changed")
            put("body", "Your account password was changed. If this wasn't you, contact support immediately.")
            put("link", "/settings/account")
        }.toString()
        runCatching {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/emit-signal",
                    headers(session, jsonBody = true), body
                )
            )
        }
    }

    override suspend fun refreshSession(refreshToken: String): AuthSession {
        val body = buildJsonObject { put("refresh_token", refreshToken) }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/auth/v1/token?grant_type=refresh_token",
                headers(jsonBody = true), body
            )
        )
        return parseSession(res.body).withAal()
    }

    override suspend fun getProfile(session: AuthSession): Profile {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/profiles?select=*&id=eq.${session.userId}",
                headers(session)
            )
        )
        val row = json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
            ?: return Profile(id = session.userId, email = session.email)
        return row.toProfile(session)
    }

    override suspend fun completeOnboarding(
        session: AuthSession,
        username: String,
        workspaceName: String,
        photoBytes: ByteArray?
    ): Profile {
        // Avatar first, best-effort (web: storage upload, failures logged only).
        var avatarUrl: String? = null
        if (photoBytes != null) {
            avatarUrl = runCatching {
                call(
                    HttpRequest(
                        "POST",
                        "${config.supabaseUrl}/storage/v1/object/avatars/${session.userId}",
                        headers(session, jsonBody = false) + mapOf(
                            "Content-Type" to "image/png",
                            "x-upsert" to "true"
                        ),
                        bodyBytes = photoBytes
                    )
                )
                "${config.supabaseUrl}/storage/v1/object/public/avatars/${session.userId}"
            }.getOrNull()
        }
        val body = buildJsonObject {
            put("p_username", username)
            put("p_full_name", username)
            if (avatarUrl != null) put("p_avatar_url", avatarUrl) else put("p_avatar_url", JsonNull)
            put("p_workspace_name", workspaceName)
            put("p_storage_provider", "squidcloud")
            put("p_onboarding_complete", true)
        }.toString()
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/complete_onboarding",
                headers(session, jsonBody = true), body
            )
        )
        return getProfile(session)
    }

    private fun scopeFilter(session: AuthSession, workspaceId: String?): String =
        if (workspaceId.isNullOrBlank()) "user_id=eq.${session.userId}"
        else "workspace_id=eq.${encode(workspaceId)}"

    override suspend fun listFiles(session: AuthSession, parentFolder: String?, workspaceId: String?): List<FileItem> {
        // Same filter shape as Dashboard.fetchFiles / getFiles() in src/lib/api.ts.
        val scope = scopeFilter(session, workspaceId)
        val parentFilter = if (parentFolder.isNullOrEmpty()) {
            "&or=(parent_folder.is.null,parent_folder.eq.)"
        } else {
            "&parent_folder=eq.${encode(parentFolder)}"
        }
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=*&is_deleted=eq.false&$scope" +
                    "&order=created_at.desc$parentFilter",
                headers(session)
            )
        )
        return withContext(Dispatchers.Default) {
            json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
                runCatching { el.jsonObject.toFile() }.getOrNull()
            }
        }
    }

    override suspend fun listFilesPage(
        session: AuthSession,
        parentFolder: String?,
        workspaceId: String?,
        limit: Int,
        offset: Int
    ): List<FileItem> {
        val scope = scopeFilter(session, workspaceId)
        val parentFilter = if (parentFolder.isNullOrEmpty()) {
            "&or=(parent_folder.is.null,parent_folder.eq.)"
        } else {
            "&parent_folder=eq.${encode(parentFolder)}"
        }
        val take = limit.coerceIn(1, 200)
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=*&is_deleted=eq.false&$scope" +
                    "&order=created_at.desc$parentFilter&limit=$take&offset=${offset.coerceAtLeast(0)}",
                headers(session)
            )
        )
        return withContext(Dispatchers.Default) {
            json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
                runCatching { el.jsonObject.toFile() }.getOrNull()
            }
        }
    }

    override suspend fun listFolders(session: AuthSession, parentFolder: String?, workspaceId: String?): List<FolderItem> {
        val scope = scopeFilter(session, workspaceId)
        val parentFilter = if (parentFolder.isNullOrEmpty()) {
            "&or=(parent_folder.is.null,parent_folder.eq.)"
        } else {
            "&parent_folder=eq.${encode(parentFolder)}"
        }
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/folders?select=*&$scope" +
                    "&order=created_at.desc$parentFilter",
                headers(session)
            )
        )
        return json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
            runCatching { el.jsonObject.toFolder() }.getOrNull()
        }
    }

    override suspend fun listAllFolders(session: AuthSession, workspaceId: String?): List<FolderItem> {
        // Flat folder list for the Move-to sheet (MoveToFolderDialog).
        val scope = scopeFilter(session, workspaceId)
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/folders?select=*&$scope&order=name.asc",
                headers(session)
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList()).mapNotNull { el ->
            runCatching { el.jsonObject.toFolder() }.getOrNull()
        }
    }

    // -- Dashboard ---------------------------------------------------------

    override suspend fun listTrash(session: AuthSession, workspaceId: String?): List<FileItem> {
        // TrashTab: files where is_deleted=true, scoped to workspace or user.
        val scope = scopeFilter(session, workspaceId)
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=*&is_deleted=eq.true&$scope" +
                    "&order=deleted_at.desc",
                headers(session)
            )
        )
        return json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
            runCatching { el.jsonObject.toFile() }.getOrNull()
        }
    }

    override suspend fun moveFileToTrash(session: AuthSession, fileId: String, originalFolder: String?) {
        val body = buildJsonObject { put("file_uuid", fileId) }.toString()
        try {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/rpc/move_to_trash_secure",
                    headers(session, jsonBody = true), body
                )
            )
        } catch (e: Exception) {
            // Dashboard.handleFileDelete fallback when the RPC is unavailable.
            val fallback = buildJsonObject {
                put("is_deleted", true)
                put("deleted_at", nowIsoUtc())
                if (originalFolder.isNullOrEmpty()) put("original_parent_folder", JsonNull)
                else put("original_parent_folder", originalFolder)
            }.toString()
            call(
                HttpRequest(
                    "PATCH", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(fileId)}",
                    headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), fallback
                )
            )
        }
    }

    override suspend fun deleteFolder(session: AuthSession, folderId: String) {
        val body = buildJsonObject { put("folder_uuid", folderId) }.toString()
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/delete_folder_secure",
                headers(session, jsonBody = true), body
            )
        )
    }

    override suspend fun restoreFromTrash(session: AuthSession, fileId: String) {
        val body = buildJsonObject { put("file_uuid", fileId) }.toString()
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/restore_from_trash",
                headers(session, jsonBody = true), body
            )
        )
    }

    override suspend fun permanentlyDeleteFile(session: AuthSession, fileId: String) {
        val body = buildJsonObject { put("file_uuid", fileId) }.toString()
        try {
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/rpc/permanently_delete_file",
                    headers(session, jsonBody = true), body
                )
            )
        } catch (e: Exception) {
            // TrashTab.permanentDelete fallback: direct row delete.
            call(
                HttpRequest(
                    "DELETE", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(fileId)}",
                    headers(session)
                )
            )
        }
    }

    override suspend fun createFolder(
        session: AuthSession,
        name: String,
        parentFolder: String?,
        workspaceId: String?
    ): FolderItem {
        val body = buildJsonObject {
            put("p_name", name)
            put("p_parent_folder", parentFolder.orEmpty())
            if (workspaceId.isNullOrBlank()) put("p_workspace_id", JsonNull)
            else put("p_workspace_id", workspaceId)
            put("p_storage_provider_id", JsonNull)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/create_folder_secure",
                headers(session, jsonBody = true), body
            )
        )
        val root = runCatching { json.parseToJsonElement(res.body) }.getOrNull()
        val obj = (root as? JsonObject) ?: (root as? JsonArray)?.firstOrNull()?.jsonObject
        val folder = runCatching { obj?.toFolder() }.getOrNull()
        val folderName = folder?.name?.ifBlank { name } ?: name
        val path = folder?.path?.takeIf { it.isNotBlank() }
            ?: listOf(parentFolder.orEmpty(), name).filter { it.isNotBlank() }.joinToString("/")
        return FolderItem(
            id = folder?.id.orEmpty(),
            name = folderName,
            parentFolder = parentFolder,
            createdAt = folder?.createdAt.orEmpty(),
            path = path
        )
    }

    override suspend fun moveFile(session: AuthSession, fileId: String, targetFolder: String?) {
        val body = buildJsonObject {
            if (targetFolder.isNullOrEmpty()) put("parent_folder", JsonNull)
            else put("parent_folder", targetFolder)
        }.toString()
        call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(fileId)}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), body
            )
        )
    }

    override suspend fun moveFolder(
        session: AuthSession,
        folderId: String,
        folderName: String,
        oldPath: String,
        targetFolder: String?
    ) {
        val newPath = if (targetFolder.isNullOrEmpty()) folderName else "$targetFolder/$folderName"
        val body = buildJsonObject {
            if (targetFolder.isNullOrEmpty()) put("parent_folder", JsonNull)
            else put("parent_folder", targetFolder)
            put("path", newPath)
        }.toString()
        call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/folders?id=eq.${encode(folderId)}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), body
            )
        )
        if (oldPath.isNotBlank()) {
            // Re-point descendant folder paths (MoveToFolderDialog).
            val res = runCatching {
                call(
                    HttpRequest(
                        "GET",
                        "${config.supabaseUrl}/rest/v1/folders?select=id,path&user_id=eq.${session.userId}",
                        headers(session)
                    )
                )
            }.getOrNull() ?: return
            val rows = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList())
            rows.forEach { el ->
                val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                val id = o.str("id")
                val path = o.str("path")
                if (id.isNotBlank() && id != folderId && path.startsWith("$oldPath/")) {
                    val rel = path.removePrefix(oldPath)
                    val patch = buildJsonObject { put("path", "$newPath$rel") }.toString()
                    runCatching {
                        call(
                            HttpRequest(
                                "PATCH", "${config.supabaseUrl}/rest/v1/folders?id=eq.${encode(id)}",
                                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), patch
                            )
                        )
                    }
                }
            }
        }
    }

    override suspend fun getPublication(session: AuthSession, resourceId: String): SitePublication? {
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/sites-api",
                headers(session, jsonBody = true),
                buildJsonObject {
                    put("action", "status")
                    put("resourceId", resourceId)
                }.toString()
            )
        )
        val pub = runCatching {
            json.parseToJsonElement(res.body).jsonObject["publication"] as? JsonObject
        }.getOrNull() ?: return null
        return SitePublication(
            id = pub.str("id"),
            resourceId = pub.str("resource_id"),
            siteSlug = pub.str("site_slug"),
            siteUrl = pub.str("site_url"),
            visibility = pub.str("visibility").ifBlank { "public" },
            status = pub.str("status").ifBlank { "live" },
            publishedAt = pub.str("published_at").ifBlank { null }
        )
    }

    override suspend fun listShares(session: AuthSession): List<ShareLink> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/shares?select=id,share_id,file_id,folder_id,created_at,expires_at,is_active,share_views,download_count" +
                    "&user_id=eq.${session.userId}&order=created_at.desc",
                headers(session)
            )
        )
        val rows = runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList())
        val fileNames = mutableMapOf<String, Pair<String, Long>>()
        runCatching {
            val filesRes = call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/files?select=id,name,size&user_id=eq.${session.userId}",
                    headers(session)
                )
            )
            json.parseToJsonElement(filesRes.body).jsonArray.forEach { el ->
                val o = el.jsonObject
                val id = o.str("id")
                if (id.isNotBlank()) fileNames[id] = o.str("name") to (o.prim("size")?.contentOrNull?.toLongOrNull() ?: 0L)
            }
        }
        val folderNames = mutableMapOf<String, String>()
        runCatching {
            val foldersRes = call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/folders?select=id,name&user_id=eq.${session.userId}",
                    headers(session)
                )
            )
            json.parseToJsonElement(foldersRes.body).jsonArray.forEach { el ->
                val o = el.jsonObject
                val id = o.str("id")
                if (id.isNotBlank()) folderNames[id] = o.str("name")
            }
        }
        return rows.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                val fileId = o.strOrNull("file_id")
                val folderId = o.strOrNull("folder_id")
                when {
                    folderId != null -> ShareLink(
                        id = o.str("id"),
                        shareId = o.strOrNull("share_id"),
                        fileId = null,
                        folderId = folderId,
                        name = folderNames[folderId] ?: "Unnamed folder",
                        kind = "folder",
                        createdAt = o.strOrNull("created_at"),
                        expiresAt = o.strOrNull("expires_at"),
                        active = o.prim("is_active")?.contentOrNull?.toBooleanStrictOrNull() ?: true,
                        views = o.prim("share_views")?.contentOrNull?.toIntOrNull() ?: 0,
                        downloads = o.prim("download_count")?.contentOrNull?.toIntOrNull() ?: 0,
                        sizeBytes = 0L
                    )
                    fileId != null -> {
                        val info = fileNames[fileId]
                        ShareLink(
                            id = o.str("id"),
                            shareId = o.strOrNull("share_id"),
                            fileId = fileId,
                            folderId = null,
                            name = info?.first ?: "File",
                            kind = "file",
                            createdAt = o.strOrNull("created_at"),
                            expiresAt = o.strOrNull("expires_at"),
                            active = o.prim("is_active")?.contentOrNull?.toBooleanStrictOrNull() ?: true,
                            views = o.prim("share_views")?.contentOrNull?.toIntOrNull() ?: 0,
                            downloads = o.prim("download_count")?.contentOrNull?.toIntOrNull() ?: 0,
                            sizeBytes = info?.second ?: 0L
                        )
                    }
                    else -> null
                }
            }.getOrNull()
        }
    }

    override suspend fun revokeFileShare(session: AuthSession, fileId: String) {
        val body = buildJsonObject { put("file_id_param", fileId) }.toString()
        call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/revoke_file_share",
                headers(session, jsonBody = true), body
            )
        )
        runCatching {
            val patch = buildJsonObject { put("shared", false) }.toString()
            call(
                HttpRequest(
                    "PATCH", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(fileId)}",
                    headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), patch
                )
            )
        }
    }

    override suspend fun deleteShare(session: AuthSession, shareId: String) {
        // SharedView.stopSharing: folder shares are removed from `shares`.
        call(
            HttpRequest(
                "DELETE", "${config.supabaseUrl}/rest/v1/shares?share_id=eq.${encode(shareId)}",
                headers(session)
            )
        )
    }

    override suspend fun createFileShare(
        session: AuthSession,
        fileId: String,
        options: ShareOptions
    ): ShareResult {
        val body = buildJsonObject {
            put("file_id_param", fileId)
            put("shared_encryption_key_param", options.sharedEncryptionKey?.let(::JsonPrimitive) ?: JsonNull)
            put("share_secret_hash_param", options.shareSecretHash?.let(::JsonPrimitive) ?: JsonNull)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/create_file_share",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body)
        val obj = (root as? JsonArray)?.firstOrNull()?.jsonObject ?: root.jsonObject
        val shareId = obj.strOrNull("share_id")
            ?: throw SquidApiException("The server did not return a share link.")
        applyShareOptions(session, shareId, options)
        runCatching {
            val patch = buildJsonObject { put("shared", true) }.toString()
            call(
                HttpRequest(
                    "PATCH", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(fileId)}",
                    headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), patch
                )
            )
        }
        return ShareResult(shareId)
    }

    override suspend fun createFolderShare(
        session: AuthSession,
        folderId: String,
        options: ShareOptions
    ): ShareResult {
        val body = buildJsonObject {
            put("folder_id_param", folderId)
            put("shared_encryption_key_param", options.sharedEncryptionKey?.let(::JsonPrimitive) ?: JsonNull)
            put("share_secret_hash_param", options.shareSecretHash?.let(::JsonPrimitive) ?: JsonNull)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/create_folder_share",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body)
        val obj = (root as? JsonArray)?.firstOrNull()?.jsonObject ?: root.jsonObject
        val shareId = obj.strOrNull("share_id")
            ?: throw SquidApiException("The server did not return a share link.")
        applyShareOptions(session, shareId, options)
        return ShareResult(shareId)
    }

    private suspend fun applyShareOptions(session: AuthSession, shareId: String, options: ShareOptions) {
        val patch = buildJsonObject {
            put("share_type", JsonPrimitive(options.shareType))
            put("allowed_users", buildJsonArray { options.allowedUsers.forEach { add(JsonPrimitive(it)) } })
            options.expiresAt?.let { put("expires_at", JsonPrimitive(it)) }
            options.accessCode?.takeIf { it.isNotBlank() }?.let { put("access_code", JsonPrimitive(it)) }
            options.downloadLimit?.takeIf { it > 0 }?.let {
                put("download_limit", JsonPrimitive(it))
                put("max_downloads", JsonPrimitive(it))
            }
            options.maxViews?.takeIf { it > 0 }?.let { put("max_views", JsonPrimitive(it)) }
            put("view_only", JsonPrimitive(options.viewOnly))
            put("require_email", JsonPrimitive(options.requireEmail))
            put("burn_after_reading", JsonPrimitive(options.burnAfterReading))
            put("watermark_email", JsonPrimitive(options.watermarkEmail))
            if (options.allowedCountries.isNotEmpty()) {
                put("allowed_countries", buildJsonArray { options.allowedCountries.forEach { add(JsonPrimitive(it)) } })
            }
            if (options.blockedCountries.isNotEmpty()) {
                put("blocked_countries", buildJsonArray { options.blockedCountries.forEach { add(JsonPrimitive(it)) } })
            }
            options.deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("device_fingerprint", JsonPrimitive(it)) }
        }.toString()
        call(
            HttpRequest(
                "PATCH",
                "${config.supabaseUrl}/rest/v1/shares?share_id=eq.${encode(shareId)}&user_id=eq.${session.userId}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"),
                patch
            )
        )
    }

    override suspend fun checkShareAccess(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareAccess {
        val body = buildJsonObject {
            put("action", "check")
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("deviceFingerprint", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/share-access",
                headers(jsonBody = true) + mapOf("Authorization" to "Bearer ${config.anonKey}"),
                body
            )
        )
        val obj = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Share access failed (${res.statusCode})", res.statusCode)
        return PublicShareAccess(
            allowed = obj.boolOrFalse("allowed"),
            reason = obj.strOrNull("reason"),
            burnAfterReading = obj.boolOrFalse("burn_after_reading"),
            watermarkEmail = obj.boolOrFalse("watermark_email"),
            viewOnly = obj.boolOrFalse("view_only"),
            sharedEncryptionKey = obj.strOrNull("shared_encryption_key")
        )
    }

    override suspend fun getSharedFileInfo(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareFile {
        val body = buildJsonObject {
            put("op", "share-meta")
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("deviceFingerprint", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.publicAppUrl.trimEnd('/')}/api/internal/vault",
                mapOf("Content-Type" to "application/json"), body
            )
        )
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Share metadata failed (${res.statusCode})", res.statusCode)
        if (root.boolOrFalse("allowed").not()) {
            throw SquidApiException(root.strOrNull("reason") ?: "Access denied", res.statusCode)
        }
        val info = root["info"]?.jsonObject
            ?: throw SquidApiException("Share metadata was empty", res.statusCode)
        return info.toPublicShareFile()
    }

    override suspend fun getFolderShareContents(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): List<PublicShareFolderFile> {
        val body = buildJsonObject {
            put("op", "folder-share-meta")
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("deviceFingerprint", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.publicAppUrl.trimEnd('/')}/api/internal/vault",
                mapOf("Content-Type" to "application/json"), body
            )
        )
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Folder share failed (${res.statusCode})", res.statusCode)
        if (root.boolOrFalse("allowed").not()) {
            throw SquidApiException(root.strOrNull("reason") ?: "Access denied", res.statusCode)
        }
        return (root["files"] as? JsonArray)?.mapNotNull { el ->
            runCatching { el.jsonObject.toPublicShareFolderFile() }.getOrNull()
        }.orEmpty()
    }

    override suspend fun getShareDownloadIndex(
        shareId: String,
        fileId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareDownload {
        val body = buildJsonObject {
            put("op", "share-download-index")
            put("shareId", shareId)
            put("fileId", fileId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("deviceFingerprint", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.publicAppUrl.trimEnd('/')}/api/internal/vault",
                mapOf("Content-Type" to "application/json"), body
            )
        )
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Download index failed (${res.statusCode})", res.statusCode)
        if (root.boolOrFalse("allowed").not()) {
            throw SquidApiException(root.strOrNull("reason") ?: "Access denied", res.statusCode)
        }
        val info = root["file"]?.jsonObject
            ?: throw SquidApiException("Download index was empty", res.statusCode)
        return PublicShareDownload(
            fileId = info.str("id").ifBlank { fileId },
            fileName = info.str("name"),
            fileType = info.str("type"),
            fileSize = info.prim("size")?.contentOrNull?.toLongOrNull() ?: 0L,
            storagePath = info.str("storage_path"),
            tags = (info["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            encryptionKey = info.str("encryption_key")
        )
    }

    override suspend fun resolveFileKeyForShare(session: AuthSession, fileId: String): String? {
        val file = fileById(session, fileId)
            ?: throw SquidApiException("Could not read this file before sharing. Try again.")
        return Res54.resolveShareKeyMaterial(config, session, file)
    }

    override suspend fun downloadPublicShare(
        shareId: String,
        item: PublicShareDownload,
        password: String?,
        country: String?,
        onProgress: (Float) -> Unit
    ): ByteArray = Res54.downloadShared(config, item, shareId, password, country, onProgress)

    override suspend fun logShareView(shareId: String, country: String?) {
        runCatching {
            val body = buildJsonObject {
                put("action", "view")
                put("shareId", shareId)
                country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            }.toString()
            HttpTransport.execute(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/share-access",
                    headers(jsonBody = true) + mapOf("Authorization" to "Bearer ${config.anonKey}"),
                    body
                )
            )
        }
    }

    override suspend fun logShareDownload(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareAccess {
        val body = buildJsonObject {
            put("action", "download")
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
            deviceFingerprint?.takeIf { it.isNotBlank() }?.let { put("deviceFingerprint", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/share-access",
                headers(jsonBody = true) + mapOf("Authorization" to "Bearer ${config.anonKey}"),
                body
            )
        )
        val obj = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Download check failed (${res.statusCode})", res.statusCode)
        if (res.statusCode !in 200..299) {
            throw SquidApiException(obj.strOrNull("error") ?: "Download denied", res.statusCode)
        }
        return PublicShareAccess(
            allowed = true,
            burnAfterReading = obj.boolOrFalse("burn_after_reading"),
            watermarkEmail = obj.boolOrFalse("watermark_email"),
            viewOnly = obj.boolOrFalse("view_only"),
            sharedEncryptionKey = obj.strOrNull("shared_encryption_key")
        )
    }

    override suspend fun listFileRequests(session: AuthSession): List<FileRequest> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/file_requests?select=*&user_id=eq.${session.userId}" +
                    "&order=created_at.desc",
                headers(session)
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList()).mapNotNull { el ->
            runCatching { el.jsonObject.toFileRequest() }.getOrNull()
        }
    }

    override suspend fun createFileRequest(session: AuthSession, title: String): FileRequest {
        val body = buildJsonObject {
            put("p_user_id", session.userId)
            put("p_title", title)
            put("p_description", "")
            put("p_folder_path", "")
            put("p_max_files", 10)
            put("p_max_size_per_file", 104857600L)
            put("p_allowed_types", JsonNull)
            put("p_expires_at", JsonNull)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/rpc/create_file_request",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body)
        val obj = (root as? JsonObject) ?: (root as? JsonArray)?.firstOrNull()?.jsonObject ?: JsonObject(emptyMap())
        val id = obj.str("id")
        return FileRequest(
            id = id,
            title = obj.str("title").ifBlank { title },
            slug = obj.str("slug"),
            isActive = true
        ).takeIf { id.isNotBlank() } ?: run {
            // Fall back to the list so the screen still shows the created row.
            listFileRequests(session).firstOrNull { it.slug == obj.str("slug") }
                ?: FileRequest(id = "", title = title, slug = obj.str("slug"), isActive = true)
        }
    }

    override suspend fun toggleFileRequest(session: AuthSession, id: String, active: Boolean) {
        val body = buildJsonObject { put("is_active", active) }.toString()
        call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/file_requests?id=eq.${encode(id)}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), body
            )
        )
    }

    override suspend fun deleteFileRequest(session: AuthSession, id: String) {
        call(
            HttpRequest(
                "DELETE", "${config.supabaseUrl}/rest/v1/file_requests?id=eq.${encode(id)}",
                headers(session)
            )
        )
    }

    override suspend fun listWorkspaces(session: AuthSession): List<Workspace> {
        // Dashboard.fetchWorkspaces: default RPC first, then list.
        runCatching {
            val body = buildJsonObject { put("p_user_id", session.userId) }.toString()
            call(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/rpc/get_or_create_default_workspace",
                    headers(session, jsonBody = true), body
                )
            )
        }
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/workspaces?select=id,name,is_default" +
                    "&order=is_default.desc,created_at.asc",
                headers(session)
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonArray }.getOrDefault(emptyList()).mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                Workspace(
                    id = o.str("id"),
                    name = o.str("name").ifBlank { "Personal" },
                    isDefault = o.boolOrFalse("is_default")
                )
            }.getOrNull()
        }
    }

    override suspend fun createWorkspace(session: AuthSession, name: String): Workspace {
        val body = buildJsonObject {
            put("user_id", session.userId)
            put("name", name)
            put("is_default", false)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/rest/v1/workspaces",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=representation"), body
            )
        )
        val root = json.parseToJsonElement(res.body)
        val obj = (root as? JsonArray)?.firstOrNull()?.jsonObject ?: root.jsonObject
        return Workspace(
            id = obj.str("id"),
            name = obj.str("name").ifBlank { name },
            isDefault = obj.boolOrFalse("is_default")
        )
    }

    // -- Developer API -----------------------------------------------------

    override suspend fun getApiUsageStats(session: AuthSession): ApiUsageStats {
        val today = isoDateDaysAgo(0)
        val monthPrefix = today.take(7)
        val since = isoDateDaysAgo(31)
        val logsBody = runCatching {
            call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/api_request_logs?select=id,created_at&user_id=eq.${session.userId}" +
                        "&created_at=gte.${encode(since + "T00:00:00Z")}&order=created_at.desc",
                    headers(session)
                )
            ).body
        }.getOrNull()
        val rows = runCatching { json.parseToJsonElement(logsBody ?: "[]").jsonArray }.getOrDefault(emptyList())
        val byDate = HashMap<String, Int>()
        rows.forEach { el ->
            val date = runCatching { el.jsonObject.str("created_at").take(10) }.getOrDefault("")
            if (date.isNotBlank()) byDate[date] = (byDate[date] ?: 0) + 1
        }
        val days = (6 downTo 0).map { byDate[isoDateDaysAgo(it)] ?: 0 }
        val credits = runCatching {
            val res = call(
                HttpRequest(
                    "GET",
                    "${config.supabaseUrl}/rest/v1/api_credits?select=credits_remaining,daily_limit&user_id=eq.${session.userId}",
                    headers(session)
                )
            )
            val root = json.parseToJsonElement(res.body)
            val obj = (root as? JsonArray)?.firstOrNull()?.jsonObject ?: return@runCatching null
            (obj.prim("credits_remaining")?.contentOrNull?.toIntOrNull()) to
                (obj.prim("daily_limit")?.contentOrNull?.toIntOrNull())
        }.getOrNull()
        return ApiUsageStats(
            requestsMonth = byDate.filterKeys { it.startsWith(monthPrefix) }.values.sum(),
            requestsToday = byDate[today] ?: 0,
            last7Days = days,
            creditsRemaining = credits?.first,
            dailyLimit = credits?.second
        )
    }

    override suspend fun checkApiHealth(): List<EndpointHealth> {
        // Same probes as DeveloperAPI.tsx checkEndpointStatus: 200/401 = online.
        val targets = listOf(
            Triple("API gateway", "HEAD", "/files"),
            Triple("Storage", "HEAD", "/storage"),
            Triple("Edge functions", "GET", "/health"),
            Triple("Authentication", "GET", "/user")
        )
        return targets.map { (label, method, path) ->
            val started = nowEpochMs()
            val online = runCatching {
                val res = HttpTransport.execute(
                    HttpRequest(
                        method,
                        "https://aouqcwbdoyrccjcrhzzi.supabase.co/functions/v1/cloudbliss-api$path",
                        mapOf("X-SquidCloud-Key" to "status-check")
                    )
                )
                res.statusCode == 200 || res.statusCode == 401
            }.getOrDefault(false)
            val latency = (nowEpochMs() - started).toInt()
            EndpointHealth(
                label = label,
                path = path,
                method = method,
                online = online,
                latencyMs = if (online) latency else null
            )
        }
    }

    // -- Native file pipeline via existing cloudbliss-api ------------------

    override suspend fun listAllFiles(session: AuthSession, workspaceId: String?): List<FileItem> {
        val scope = scopeFilter(session, workspaceId)
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=*&is_deleted=eq.false&$scope&order=created_at.desc",
                headers(session)
            )
        )
        return json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
            runCatching { el.jsonObject.toFile() }.getOrNull()
        }
    }

    override suspend fun listSignals(session: AuthSession): List<SignalItem> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/signals?select=*&order=created_at.desc&limit=100",
                headers(session)
            )
        )
        return runCatching {
            json.parseToJsonElement(res.body).jsonArray.map { it.jsonObject.toSignal() }
        }.getOrDefault(emptyList())
    }

    override suspend fun markSignalRead(session: AuthSession, signalId: String) {
        val body = buildJsonObject { put("read_at", nowIsoUtc()) }.toString()
        call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/signals?id=eq.${encode(signalId)}",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), body
            )
        )
    }

    override suspend fun markAllSignalsRead(session: AuthSession) {
        val body = buildJsonObject { put("read_at", nowIsoUtc()) }.toString()
        call(
            HttpRequest(
                "PATCH", "${config.supabaseUrl}/rest/v1/signals?read_at=is.null",
                headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"), body
            )
        )
    }

    override suspend fun clearSignal(session: AuthSession, signalId: String) {
        call(
            HttpRequest(
                "DELETE", "${config.supabaseUrl}/rest/v1/signals?id=eq.${encode(signalId)}",
                headers(session)
            )
        )
    }

    override suspend fun cloudUploadFile(
        session: AuthSession,
        name: String,
        mime: String,
        bytes: ByteArray,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem = Res54.uploadBytes(
        config, session, name, mime, bytes, parentFolder, workspaceId, onProgress
    )

    override suspend fun cloudUploadUri(
        session: AuthSession,
        name: String,
        mime: String,
        sizeBytes: Long,
        uri: String,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem = Res54.uploadUri(
        config, session, name, mime, sizeBytes, uri, parentFolder, workspaceId, onProgress
    )

    override suspend fun replaceFileContent(
        session: AuthSession,
        file: FileItem,
        bytes: ByteArray,
        onProgress: (Int) -> Unit
    ): FileItem {
        val uploaded = cloudUploadFile(
            session = session,
            name = file.name,
            mime = file.type.ifBlank { "text/plain" },
            bytes = bytes,
            parentFolder = file.parentFolder,
            workspaceId = file.workspaceId,
            onProgress = onProgress
        )
        try {
            val patch = buildJsonObject {
                put("size", bytes.size)
                put("type", uploaded.type)
                put("storage_path", uploaded.storagePath)
                put("encryption_key", uploaded.encryptionKey)
                put("encrypted", uploaded.encrypted)
                put("tags", buildJsonArray { uploaded.tags.forEach { add(JsonPrimitive(it)) } })
                put("updated_at", nowIsoUtc())
            }.toString()
            call(
                HttpRequest(
                    "PATCH",
                    "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(file.id)}",
                    headers(session, jsonBody = true) + mapOf("Prefer" to "return=minimal"),
                    patch
                )
            )
            call(
                HttpRequest(
                    "DELETE",
                    "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(uploaded.id)}",
                    headers(session)
                )
            )
            return file.copy(
                sizeBytes = bytes.size.toLong(),
                type = uploaded.type,
                storagePath = uploaded.storagePath,
                encryptionKey = uploaded.encryptionKey,
                encrypted = uploaded.encrypted,
                tags = uploaded.tags
            )
        } catch (e: Exception) {
            runCatching {
                call(HttpRequest("DELETE", "${config.supabaseUrl}/rest/v1/files?id=eq.${encode(uploaded.id)}", headers(session)))
            }
            throw e
        }
    }

    override suspend fun cloudDownloadFile(
        session: AuthSession,
        fileId: String,
        onProgress: (Int) -> Unit
    ): ByteArray {
        val file = fileById(session, fileId)
            ?: throw SquidApiException("File not found")
        onProgress(2)
        val bytes = Res54.download(config, session, file, maxChunks = null) { p ->
            onProgress((p * 100).toInt().coerceIn(2, 99))
        }
        onProgress(100)
        return bytes
    }

    override suspend fun previewFile(
        session: AuthSession,
        file: FileItem,
        maxChunks: Int?,
        onProgress: (Float) -> Unit
    ): ByteArray = Res54.download(config, session, file, maxChunks, onProgress)

    override suspend fun downloadToCache(
        session: AuthSession,
        fileId: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): String {
        val file = fileById(session, fileId)
            ?: throw SquidApiException("File not found")
        onProgress(0.05f)
        val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(72).ifBlank { "preview" }
        // Decrypting a video frame by frame in pure Kotlin on the UI thread
        // froze the whole app; keep the work off the main dispatcher.
        val path = withContext(Dispatchers.Default) {
            Res54.downloadToFile(
                config, session, file, "sq_preview_${fileId}_$safe", maxChunks = null
            ) { p -> onProgress(0.05f + p * 0.9f) }
        }
        onProgress(1f)
        return path
    }

    override suspend fun openMediaStream(session: AuthSession, file: FileItem): MediaStream =
        withContext(Dispatchers.Default) {
            Res54.openStream(config, session, file)
        }

    private suspend fun fileById(session: AuthSession, fileId: String): FileItem? {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/files?select=*&id=eq.${encode(fileId)}&limit=1",
                headers(session)
            )
        )
        return runCatching {
            json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject?.toFile()
        }.getOrNull()
    }

    override suspend fun listApiKeys(session: AuthSession): List<ApiKey> {
        val res = call(
            HttpRequest(
                "GET",
                "${config.supabaseUrl}/rest/v1/api_keys?select=id,name,key_prefix,last_used_at,created_at,is_active" +
                    "&user_id=eq.${session.userId}&order=created_at.desc",
                headers(session)
            )
        )
        return json.parseToJsonElement(res.body).jsonArray.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                ApiKey(
                    id = o.str("id"),
                    name = o.str("name").ifBlank { "Untitled key" },
                    keyPrefix = o.str("key_prefix"),
                    lastUsedAt = o.strOrNull("last_used_at"),
                    createdAt = o.str("created_at"),
                    isActive = o.prim("is_active")?.contentOrNull?.toBooleanStrictOrNull() ?: true
                )
            }.getOrNull()
        }
    }

    override suspend fun createApiKey(session: AuthSession, name: String): String {
        val body = buildJsonObject {
            put("action", "generate"); put("name", name); put("user_id", session.userId)
        }.toString()
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/api-key-management",
                headers(session, jsonBody = true), body
            )
        )
        val root = json.parseToJsonElement(res.body).jsonObject
        return root["apiKey"]?.jsonPrimitive?.contentOrNull
            ?: throw SquidApiException("The server did not return a key.")
    }

    override suspend fun deleteApiKey(session: AuthSession, keyId: String) {
        call(
            HttpRequest(
                "DELETE",
                "${config.supabaseUrl}/rest/v1/api_keys?id=eq.$keyId",
                headers(session)
            )
        )
    }

    private suspend fun invokeFunction(
        session: AuthSession,
        name: String,
        body: JsonObject
    ): JsonObject {
        val res = call(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/$name",
                headers(session, jsonBody = true), body.toString()
            )
        )
        return runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    }

    override suspend fun listTickets(session: AuthSession): List<SupportTicket> {
        val root = invokeFunction(session, "support-ops", buildJsonObject { put("action", "list_tickets") })
        val arr = root["tickets"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                SupportTicket(
                    id = o.str("id"), title = o.str("title"),
                    category = o.str("category").ifBlank { "general" },
                    priority = o.strOrNull("priority"), status = o.strOrNull("status"),
                    createdAt = o.strOrNull("created_at"), updatedAt = o.strOrNull("updated_at")
                )
            }.getOrNull()
        }
    }

    override suspend fun getTicketMessages(session: AuthSession, ticketId: String): List<SupportMessage> {
        val root = invokeFunction(
            session, "support-ops",
            buildJsonObject { put("action", "get_ticket"); put("ticket_id", ticketId) }
        )
        val arr = root["messages"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                SupportMessage(
                    id = o.str("id"), message = o.str("message"),
                    senderType = o.str("sender_type"), createdAt = o.strOrNull("created_at")
                )
            }.getOrNull()
        }
    }

    override suspend fun replyToTicket(session: AuthSession, ticketId: String, message: String) {
        invokeFunction(
            session, "support-ops",
            buildJsonObject {
                put("action", "reply"); put("ticket_id", ticketId); put("message", message)
            }
        )
    }

    override suspend fun createTicket(
        session: AuthSession,
        title: String,
        description: String,
        category: String,
        priority: String
    ): SupportTicket {
        val root = invokeFunction(
            session, "support-ops",
            buildJsonObject {
                put("action", "create_ticket"); put("title", title)
                put("description", description); put("category", category); put("priority", priority)
            }
        )
        val o = (root["ticket"] as? JsonObject) ?: root
        val ticket = SupportTicket(
            id = o.str("id"), title = o.str("title").ifBlank { title },
            category = category, priority = priority, status = o.strOrNull("status") ?: "open",
            createdAt = o.strOrNull("created_at"), updatedAt = o.strOrNull("updated_at")
        )
        if (ticket.id.isBlank()) throw SquidApiException("Ticket created, but the server returned no id.")
        return ticket
    }

    // -- decoders ---------------------------------------------------------

    private fun JsonObject.toProfile(session: AuthSession): Profile = Profile(
        id = str("id").ifBlank { session.userId },
        email = str("email").ifBlank { session.email },
        username = str("username").ifBlank { str("full_name") },
        avatarUrl = strOrNull("avatar_url"),
        onboardingComplete = prim("onboarding_complete")?.contentOrNull == "true",
        fullName = str("full_name"),
        displayName = str("display_name").ifBlank { str("full_name") },
        isPremium = prim("is_premium")?.contentOrNull == "true",
        tier = str("tier"),
        subscriptionExpiresAt = strOrNull("subscription_expires_at")
    )

    private fun JsonObject.toSignal(): SignalItem = SignalItem(
        id = str("id"),
        serviceId = str("service_id").ifBlank { "cloudbliss" },
        type = str("type"),
        severity = str("severity").ifBlank { "info" },
        title = str("title").ifBlank { "Signal" },
        body = strOrNull("body"),
        link = strOrNull("link"),
        readAt = strOrNull("read_at"),
        createdAt = str("created_at")
    )

    private fun JsonObject.toFile(): FileItem = FileItem(
        id = str("id"),
        name = str("name"),
        type = str("type"),
        sizeBytes = prim("size")?.contentOrNull?.toLongOrNull() ?: 0L,
        createdAt = str("created_at"),
        parentFolder = strOrNull("parent_folder"),
        encrypted = boolOrFalse("encrypted"),
        shared = boolOrFalse("shared"),
        isFolder = boolOrFalse("is_folder"),
        deletedAt = strOrNull("deleted_at"),
        originalParentFolder = strOrNull("original_parent_folder"),
        storagePath = str("storage_path"),
        encryptionKey = str("encryption_key"),
        tags = (this["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
        userId = str("user_id"),
        isPublic = boolOrFalse("is_public"),
        workspaceId = strOrNull("workspace_id"),
        processor = str("processor"),
        storageProviderId = strOrNull("storage_provider_id"),
        externalObjectKey = strOrNull("external_object_key")
    )

    private fun JsonObject.toFolder(): FolderItem = FolderItem(
        id = str("id"),
        name = str("name"),
        parentFolder = strOrNull("parent_folder"),
        createdAt = str("created_at"),
        path = str("path")
    )

    private fun JsonObject.toFileRequest(): FileRequest = FileRequest(
        id = str("id"),
        title = str("title"),
        description = str("description"),
        slug = str("slug"),
        folderPath = str("folder_path"),
        maxFiles = prim("max_files")?.contentOrNull?.toIntOrNull() ?: 0,
        maxSizePerFile = prim("max_size_per_file")?.contentOrNull?.toLongOrNull() ?: 0L,
        expiresAt = strOrNull("expires_at"),
        isActive = prim("is_active")?.contentOrNull?.toBooleanStrictOrNull() ?: true,
        createdAt = str("created_at")
    )

    private fun JsonObject.toPublicShareFile(): PublicShareFile = PublicShareFile(
        fileId = str("file_id"),
        fileName = str("file_name"),
        fileType = str("file_type"),
        fileSize = prim("file_size")?.contentOrNull?.toLongOrNull() ?: 0L,
        fileCreatedAt = str("file_created_at"),
        fileUpdatedAt = str("file_updated_at"),
        isEncrypted = boolOrFalse("is_encrypted"),
        storagePath = str("storage_path"),
        ownerId = str("owner_id"),
        shareCreatedAt = strOrNull("share_created_at"),
        shareExpiresAt = strOrNull("share_expires_at"),
        shareDownloadLimit = prim("share_download_limit")?.contentOrNull?.toIntOrNull(),
        shareDownloadCount = prim("share_download_count")?.contentOrNull?.toIntOrNull() ?: 0,
        shareViewOnly = boolOrFalse("share_view_only"),
        shareRequireEmail = boolOrFalse("share_require_email"),
        sharedEncryptionKey = strOrNull("shared_encryption_key"),
        isFolderShare = boolOrFalse("is_folder_share"),
        folderId = strOrNull("folder_id"),
        folderName = strOrNull("folder_name"),
        isByok = boolOrFalse("is_byok"),
        fileTags = (this["file_tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
        fileEncryptionKey = strOrNull("file_encryption_key")
    )

    private fun JsonObject.toPublicShareFolderFile(): PublicShareFolderFile = PublicShareFolderFile(
        fileId = str("file_id"),
        fileName = str("file_name"),
        fileType = str("file_type"),
        fileSize = prim("file_size")?.contentOrNull?.toLongOrNull() ?: 0L,
        fileCreatedAt = str("file_created_at"),
        fileUpdatedAt = str("file_updated_at"),
        isEncrypted = boolOrFalse("is_encrypted"),
        storagePath = str("storage_path"),
        sharedEncryptionKey = strOrNull("shared_encryption_key")
    )
}

// -- attestation JWK extraction -------------------------------------------
// The passkey-auth function stores the credential public key as a JWK
// (web: getPublicKeyJwk via SPKI import). Native attestation arrives as a
// CBOR attestationObject; pull the COSE EC point out of authData instead.

private fun extractJwkFromAttestation(attestationObjectB64: String): JsonObject? {
    val bytes = runCatching { base64UrlDecode(attestationObjectB64) }.getOrNull() ?: return null
    val root = runCatching { CborReader(bytes).readValue() as? Map<*, *> }.getOrNull() ?: return null
    val authData = root["authData"] as? ByteArray ?: return null
    if (authData.size < 37) return null
    val flags = authData[32].toInt() and 0xFF
    if (flags and 0x40 == 0) return null
    var pos = 37 + 16
    if (pos + 2 > authData.size) return null
    val credIdLen = ((authData[pos].toInt() and 0xFF) shl 8) or (authData[pos + 1].toInt() and 0xFF)
    pos += 2 + credIdLen
    if (pos >= authData.size) return null
    val cose = runCatching { CborReader(authData.copyOfRange(pos, authData.size)).readValue() as? Map<*, *> }
        .getOrNull() ?: return null
    val x = cose[-2L] as? ByteArray ?: return null
    val y = cose[-3L] as? ByteArray ?: return null
    if (x.size != 32 || y.size != 32) return null
    return buildJsonObject {
        put("kty", "EC")
        put("crv", "P-256")
        put("x", base64UrlEncode(x))
        put("y", base64UrlEncode(y))
    }
}

/** Minimal definite-length CBOR reader (maps/arrays/bytes/text/ints/tags). */
private class CborReader(private val bytes: ByteArray) {
    private var pos = 0

    fun readValue(): Any? {
        if (pos >= bytes.size) return null
        val initial = bytes[pos++].toInt() and 0xFF
        val major = initial ushr 5
        val info = initial and 0x1F
        return when (major) {
            0 -> readArg(info)
            1 -> -1 - readArg(info)
            2 -> readBytes(info)
            3 -> readBytes(info)?.toString(Charsets.UTF_8)
            4 -> {
                val len = readArg(info)
                if (len < 0) {
                    val list = mutableListOf<Any?>()
                    while (!isBreak()) list.add(readValue())
                    list
                } else {
                    List(len.toInt()) { readValue() }
                }
            }
            5 -> {
                val len = readArg(info)
                val map = LinkedHashMap<Any?, Any?>()
                if (len < 0) {
                    while (!isBreak()) {
                        val k = readValue(); val v = readValue(); map[k] = v
                    }
                } else {
                    repeat(len.toInt()) {
                        val k = readValue(); val v = readValue(); map[k] = v
                    }
                }
                map
            }
            6 -> {
                readArg(info)
                readValue()
            }
            else -> {
                when (info) {
                    20 -> false
                    21 -> true
                    22, 23 -> null
                    24 -> { skip(1); null }
                    25 -> { skip(2); null }
                    26 -> { skip(4); null }
                    27 -> { skip(8); null }
                    else -> null
                }
            }
        }
    }

    private fun isBreak(): Boolean {
        if (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) {
            pos++
            return true
        }
        return false
    }

    private fun readArg(info: Int): Long = when {
        info < 24 -> info.toLong()
        info == 24 -> readByteU()
        info == 25 -> (readByteU() shl 8) or readByteU()
        info == 26 -> (readByteU() shl 24) or (readByteU() shl 16) or (readByteU() shl 8) or readByteU()
        info == 27 -> {
            var v = 0L
            repeat(8) { v = (v shl 8) or readByteU() }
            v
        }
        else -> -1L
    }

    private fun readByteU(): Long {
        if (pos >= bytes.size) return 0
        return (bytes[pos++].toInt() and 0xFF).toLong()
    }

    private fun readBytes(info: Int): ByteArray? {
        val len = readArg(info)
        if (len < 0) {
            val chunks = mutableListOf<Byte>()
            while (!isBreak()) {
                val chunk = readBytes((bytes[pos - 1].toInt() and 0x1F)) ?: break
                chunks.addAll(chunk.toList())
            }
            return chunks.toByteArray()
        }
        val end = minOf(bytes.size, pos + len.toInt())
        val out = bytes.copyOfRange(pos, end)
        pos = end
        return out
    }

    private fun skip(n: Int) {
        pos = minOf(bytes.size, pos + n)
    }
}

// -- tiny JSON helpers (tolerant of the server's loose typing) -------------

private fun JsonObject.prim(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

private fun JsonObject.str(key: String): String = prim(key)?.contentOrNull ?: ""
private fun JsonObject.strOrNull(key: String): String? =
    prim(key)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

private fun JsonObject.boolOrFalse(key: String): Boolean =
    prim(key)?.contentOrNull?.toBooleanStrictOrNull() ?: false

private val GUARD_MESSAGES: Map<String, String> = mapOf(
    "disposable_email" to "Please use a permanent email address, not a temporary inbox.",
    "duplicate_identity" to "An account already exists for this email address.",
    "vpn_or_proxy" to "Please turn off your VPN or proxy and try again.",
    "datacenter_ip" to "Please sign up from a normal internet connection.",
    "region_blocked" to "SquidCloud is not available in your region yet.",
    "rate_limited" to "Too many attempts. Please wait a few minutes and try again.",
    "invalid_email" to "Please enter a valid email address."
)

private fun guardMessage(reasons: List<String>): String =
    "Signup blocked: ${GUARD_MESSAGES[reasons.firstOrNull() ?: ""] ?: "this request was blocked for security reasons."}"

private fun encode(value: String): String =
    value.replace("%", "%25").replace(" ", "%20").replace("&", "%26")

private fun nowSec(): Long = nowEpochSec()

private fun pad2(v: Int): String = if (v < 10) "0$v" else "$v"

/** UTC calendar date (`yyyy-MM-dd`) for N days ago (web uses toISOString().slice(0,10)). */
private fun isoDateDaysAgo(daysAgo: Int): String {
    val daysSinceEpoch = nowEpochMs() / 86_400_000L - daysAgo
    val z = daysSinceEpoch + 719468L
    val era = (if (z >= 0) z else z - 146096L) / 146097L
    val doe = z - era * 146097L
    val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = (mp + if (mp < 10L) 3L else -9L).toInt()
    val yy = y + if (m <= 2) 1L else 0L
    return "$yy-${pad2(m)}-${pad2(d.toInt())}"
}

/** Offline/preview implementation: every screen renders with fixture data. */
class FakeSquidApi(
    private val config: SquidConfig = SquidConfig("https://aouqcwbdoyrccjcrhzzi.supabase.co", "")
) : SquidApi {
    private var tickets = listOf(
        SupportTicket("t1", "Cannot unlock vault on a second device", "account", "high", "in_progress", "2026-12-26T10:00:00Z", "2026-12-27T09:00:00Z"),
        SupportTicket("t2", "Question about v4 previews", "general", "low", "open", "2026-12-27T08:00:00Z", "2026-12-27T08:00:00Z")
    )
    private val messages = mutableMapOf(
        "t1" to listOf(SupportMessage("m1", "Hi — when I open SquidCloud on my phone it asks for a vault password I never set.", "user", "2026-12-26T10:00:00Z"))
    )

    override suspend fun signIn(email: String, password: String): AuthSession =
        AuthSession("fake-access", "fake-refresh", "fake-user", email.ifBlank { "you@example.com" })

    override suspend fun signUp(email: String, password: String, fullName: String): AuthSession =
        AuthSession("fake-access", "fake-refresh", "fake-user", email.ifBlank { "you@example.com" })

    override suspend fun signOut(session: AuthSession) = Unit

    override suspend fun refreshSession(refreshToken: String): AuthSession =
        AuthSession("fake-access", "fake-refresh", "fake-user", "you@example.com")

    override suspend fun requestPasswordReset(email: String) = Unit

    override suspend fun listMfaFactors(session: AuthSession): List<MfaFactor> =
        listOf(MfaFactor("fake-totp", "Authenticator App"))

    override suspend fun verifyMfa(session: AuthSession, code: String, factorId: String?): AuthSession =
        session.copy(aal2Required = false)

    override suspend fun trackLoginSuccess(session: AuthSession) = Unit

    override suspend fun startOAuth(provider: String): String {
        // Demo mode still opens the REAL provider flow (PKCE + app-scheme
        // return); the exchange itself resolves to a fake session below.
        val verifier = base64UrlEncode(randomBytes(32))
        SessionStore.savePkceVerifier(verifier)
        val challenge = sha256Base64Url(verifier)
        val base = config.supabaseUrl.ifBlank { "https://aouqcwbdoyrccjcrhzzi.supabase.co" }
        return "$base/auth/v1/authorize?provider=$provider" +
            "&code_challenge=$challenge&code_challenge_method=s256" +
            "&redirect_to=${encode("live.squidcloud.app://oauth/callback")}"
    }

    override suspend fun exchangeOAuthCode(code: String): AuthSession =
        AuthSession("fake-access", "fake-refresh", "fake-user", "you@example.com")

    override suspend fun getVaultMeta(session: AuthSession): VaultMeta? = null

    override suspend fun updateMasterKey(session: AuthSession, meta: VaultMeta, rewrapped: RewrappedKey) = Unit

    override suspend fun hasRegisteredPasskey(session: AuthSession): Boolean = false

    override suspend fun isByokEnabled(session: AuthSession): Boolean = false

    override suspend fun setupByokAccountKey(session: AuthSession, password: String) = Unit

    override suspend fun createVault(session: AuthSession, password: String) {
        if (password.length < 8) throw SquidApiException("Master password must be at least 8 characters")
        VaultSession.setMaster(randomBytes(32))
        VaultSession.setVaultKey(randomBytes(32), null)
    }

    override suspend fun unlockVaultWithPassword(session: AuthSession, password: String): Boolean = false

    override suspend fun rewrapMasterKeyFromPhrase(
        session: AuthSession,
        meta: VaultMeta,
        phrase: String,
        newPassword: String
    ): RewrappedKey = RewrappedKey("fake-wrapped", "fake-iv", "fake-salt", 310_000, 2)

    override suspend fun exchangeImplicitTokens(accessToken: String, refreshToken: String): AuthSession =
        AuthSession(accessToken, refreshToken, "fake-user", "you@example.com")

    override suspend fun passkeySignIn(email: String?): PasskeyOutcome =
        PasskeyOutcome(available = isPasskeyAvailable(), message = "Passkeys are not available in demo mode.")

    override suspend fun checkAppAccess(): AppAccess = AppAccess()

    override suspend fun passkeyRegister(session: AuthSession): PasskeyOutcome =
        PasskeyOutcome(available = isPasskeyAvailable(), message = "Passkeys are not available in demo mode.")

    override suspend fun getStorageUsage(session: AuthSession): Pair<Long, Int> = 0L to 0

    override suspend fun updateProfileNames(session: AuthSession, fullName: String, displayName: String) = Unit

    override suspend fun getNotificationPrefs(session: AuthSession): NotifPrefs = NotifPrefs()

    override suspend fun updateNotificationPref(session: AuthSession, key: String, value: JsonPrimitive) = Unit

    override suspend fun deletePasskeys(session: AuthSession) = Unit

    override suspend fun enrollTotp(session: AuthSession): TotpEnrollResult =
        TotpEnrollResult("fake-totp", "JBSW Y3DP EHPK 3PXP")

    override suspend fun unenrollMfa(session: AuthSession, factorId: String) = Unit

    override suspend fun getBiometricSettings(session: AuthSession): BioSettings = BioSettings()

    override suspend fun setBiometricEnabled(
        session: AuthSession,
        enabled: Boolean,
        biometricEnabled: Boolean,
        pinHash: String?,
        pinSalt: String?
    ) = Unit

    override suspend fun touchBiometricAuth(session: AuthSession) = Unit
    override suspend fun registerDevice(session: AuthSession, info: DeviceInfo): RegisteredDevice =
        RegisteredDevice("fake-device", "active", false, nowIsoUtc())
    override suspend fun heartbeatDevice(session: AuthSession, deviceId: String): RegisteredDevice =
        RegisteredDevice(deviceId, "active", false, nowIsoUtc())
    override suspend fun pollDeviceCommands(session: AuthSession, deviceId: String): List<DeviceCommand> = emptyList()
    override suspend fun claimDeviceCommand(session: AuthSession, commandId: String): Boolean = false
    override suspend fun completeDeviceCommand(session: AuthSession, commandId: String, result: JsonObject?, error: String?) = Unit
    override suspend fun getBridgeSession(session: AuthSession, bridgeId: String): BridgeSession? = null
    override suspend fun approveBridgeSession(session: AuthSession, bridgeId: String): Boolean = true

    override suspend fun changePassword(
        session: AuthSession,
        currentPassword: String,
        newPassword: String
    ): AuthSession {
        if (currentPassword.isBlank()) throw SquidApiException("Current password is incorrect")
        return session
    }

    override suspend fun resetVault(session: AuthSession, password: String) {
        VaultSession.lock()
    }

    override suspend fun recoverVaultWithPhrase(phrase: String): Boolean {
        if (phrase.isBlank()) throw SquidApiException("Recovery phrase required")
        VaultSession.setMaster(randomBytes(32))
        return true
    }

    override suspend fun emitPasswordChangedSignal(session: AuthSession) = Unit

    override suspend fun updatePassword(session: AuthSession, newPassword: String) = Unit

    override suspend fun getProfile(session: AuthSession): Profile =
        Profile(session.userId, session.email, username = "ada")

    override suspend fun completeOnboarding(session: AuthSession, username: String, workspaceName: String, photoBytes: ByteArray?): Profile =
        Profile(session.userId, session.email, username = username.ifBlank { "ada" })

    override suspend fun listFiles(session: AuthSession, parentFolder: String?, workspaceId: String?): List<FileItem> = if (parentFolder.isNullOrEmpty()) listOf(
        FileItem("f1", "field-notes.md", "text/markdown", 12_480, "2026-12-27T09:12:00Z", encrypted = true),
        FileItem("f2", "studio-archive.zip", "application/zip", 84_000_000, "2026-12-25T18:40:00Z", encrypted = true),
        FileItem("f3", "harbor-light.png", "image/png", 2_400_000, "2026-12-24T07:03:00Z", shared = true)
    ) else listOf(
        FileItem("f4", "moodboard.png", "image/png", 2_400_000, "2026-12-22T10:00:00Z", encrypted = true)
    )

    override suspend fun listFolders(session: AuthSession, parentFolder: String?, workspaceId: String?): List<FolderItem> = if (parentFolder.isNullOrEmpty()) listOf(
        FolderItem("d1", "Personal", createdAt = "2026-12-20T00:00:00Z", path = "Personal"),
        FolderItem("d2", "Client work", createdAt = "2026-12-21T00:00:00Z", path = "Client work")
    ) else emptyList()

    override suspend fun listAllFolders(session: AuthSession, workspaceId: String?): List<FolderItem> = listOf(
        FolderItem("d1", "Personal", createdAt = "2026-12-20T00:00:00Z", path = "Personal"),
        FolderItem("d2", "Client work", createdAt = "2026-12-21T00:00:00Z", path = "Client work"),
        FolderItem("d3", "Invoices", parentFolder = "Client work", createdAt = "2026-12-21T00:00:00Z", path = "Client work/Invoices")
    )

    override suspend fun listAllFiles(session: AuthSession, workspaceId: String?): List<FileItem> =
        listFiles(session, null, workspaceId) + listOf(
            FileItem("m1", "IMG_20261224_0900.jpg", "image/jpeg", 4_200_000, "2026-12-24T09:00:00Z", encrypted = true),
            FileItem("m2", "clip_20261223.mp4", "video/mp4", 48_000_000, "2026-12-23T18:00:00Z", encrypted = true)
        )

    override suspend fun listSignals(session: AuthSession): List<SignalItem> = emptyList()

    override suspend fun markSignalRead(session: AuthSession, signalId: String) = Unit

    override suspend fun markAllSignalsRead(session: AuthSession) = Unit

    override suspend fun clearSignal(session: AuthSession, signalId: String) = Unit

    override suspend fun cloudUploadFile(
        session: AuthSession,
        name: String,
        mime: String,
        bytes: ByteArray,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem {
        for (step in 1..10) {
            kotlinx.coroutines.delay(120)
            onProgress(step * 10)
        }
        return FileItem(
            id = "up_${name.hashCode()}",
            name = name,
            type = mime.ifBlank { "application/octet-stream" },
            sizeBytes = bytes.size.toLong(),
            createdAt = nowIsoUtc(),
            parentFolder = parentFolder,
            encrypted = true
        )
    }

    override suspend fun cloudUploadUri(
        session: AuthSession,
        name: String,
        mime: String,
        sizeBytes: Long,
        uri: String,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem {
        repeat(10) { onProgress((it + 1) * 10); kotlinx.coroutines.delay(80) }
        return FileItem("mock-${name.hashCode()}", name, mime, sizeBytes, nowIsoUtc(), parentFolder = parentFolder, encrypted = true)
    }

    override suspend fun replaceFileContent(
        session: AuthSession,
        file: FileItem,
        bytes: ByteArray,
        onProgress: (Int) -> Unit
    ): FileItem {
        repeat(5) { onProgress((it + 1) * 20); kotlinx.coroutines.delay(60) }
        return file.copy(sizeBytes = bytes.size.toLong())
    }

    override suspend fun cloudDownloadFile(
        session: AuthSession,
        fileId: String,
        onProgress: (Int) -> Unit
    ): ByteArray {
        onProgress(100)
        return ByteArray(0)
    }

    override suspend fun previewFile(
        session: AuthSession,
        file: FileItem,
        maxChunks: Int?,
        onProgress: (Float) -> Unit
    ): ByteArray {
        onProgress(1f)
        return ByteArray(0)
    }

    override suspend fun downloadToCache(
        session: AuthSession,
        fileId: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): String = cacheFilePath("sq_preview_$fileId")

    override suspend fun openMediaStream(session: AuthSession, file: FileItem): MediaStream =
        throw SquidApiException("Streaming is unavailable in preview mode")

    override suspend fun listTrash(session: AuthSession, workspaceId: String?): List<FileItem> = listOf(
        FileItem("t1", "old-backup.zip", "application/zip", 14_000_000, "2026-12-18T08:00:00Z",
            deletedAt = "2026-12-26T12:00:00Z", originalParentFolder = null)
    )

    override suspend fun moveFileToTrash(session: AuthSession, fileId: String, originalFolder: String?) = Unit

    override suspend fun deleteFolder(session: AuthSession, folderId: String) = Unit

    override suspend fun restoreFromTrash(session: AuthSession, fileId: String) = Unit

    override suspend fun permanentlyDeleteFile(session: AuthSession, fileId: String) = Unit

    override suspend fun createFolder(session: AuthSession, name: String, parentFolder: String?, workspaceId: String?): FolderItem =
        FolderItem("d_new", name, parentFolder, path = listOf(parentFolder.orEmpty(), name).filter { it.isNotBlank() }.joinToString("/"))

    override suspend fun moveFile(session: AuthSession, fileId: String, targetFolder: String?) = Unit

    override suspend fun moveFolder(session: AuthSession, folderId: String, folderName: String, oldPath: String, targetFolder: String?) = Unit

    override suspend fun getPublication(session: AuthSession, resourceId: String): SitePublication? = null

    override suspend fun listShares(session: AuthSession): List<ShareLink> = listOf(
        ShareLink("s1", "fakeShare1", fileId = "f3", folderId = null, name = "harbor-light.png",
            kind = "file", createdAt = "2026-12-24T09:00:00Z", views = 12, downloads = 3, sizeBytes = 2_400_000),
        ShareLink("s2", "fakeShare2", fileId = null, folderId = "d2", name = "Client work",
            kind = "folder", createdAt = "2026-12-21T09:00:00Z", views = 4, downloads = 0)
    )

    override suspend fun revokeFileShare(session: AuthSession, fileId: String) = Unit

    override suspend fun deleteShare(session: AuthSession, shareId: String) = Unit

    override suspend fun createFileShare(
        session: AuthSession,
        fileId: String,
        options: ShareOptions
    ): ShareResult = ShareResult("fakeShare_$fileId")

    override suspend fun checkShareAccess(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareAccess = PublicShareAccess(allowed = true)

    override suspend fun getSharedFileInfo(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareFile = PublicShareFile(
        fileId = "f3",
        fileName = "harbor-light.png",
        fileType = "image/png",
        fileSize = 2_400_000,
        fileCreatedAt = "2026-12-24T07:03:00Z",
        isEncrypted = true,
        shareCreatedAt = "2026-12-24T07:05:00Z"
    )

    override suspend fun getFolderShareContents(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): List<PublicShareFolderFile> = emptyList()

    override suspend fun getShareDownloadIndex(
        shareId: String,
        fileId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareDownload = PublicShareDownload(fileId = fileId, fileName = "Shared file")

    override suspend fun resolveFileKeyForShare(session: AuthSession, fileId: String): String? = null

    override suspend fun downloadPublicShare(
        shareId: String,
        item: PublicShareDownload,
        password: String?,
        country: String?,
        onProgress: (Float) -> Unit
    ): ByteArray = throw SquidApiException("Downloads are not available in this preview build.")

    override suspend fun logShareView(shareId: String, country: String?) = Unit

    override suspend fun logShareDownload(
        shareId: String,
        password: String?,
        country: String?,
        deviceFingerprint: String?
    ): PublicShareAccess = PublicShareAccess(allowed = true)

    override suspend fun createFolderShare(
        session: AuthSession,
        folderId: String,
        options: ShareOptions
    ): ShareResult = ShareResult("fakeFolderShare_$folderId")

    override suspend fun listFileRequests(session: AuthSession): List<FileRequest> = listOf(
        FileRequest("fr1", "Client uploads", description = "", slug = "client-uploads-3f2a1b7c",
            folderPath = "", maxFiles = 10, maxSizePerFile = 104_857_600L, isActive = true,
            createdAt = "2026-12-22T10:00:00Z")
    )

    override suspend fun createFileRequest(session: AuthSession, title: String): FileRequest =
        FileRequest("fr_new", title, slug = "request-3f2a1b7c", isActive = true)

    override suspend fun toggleFileRequest(session: AuthSession, id: String, active: Boolean) = Unit

    override suspend fun deleteFileRequest(session: AuthSession, id: String) = Unit

    override suspend fun listWorkspaces(session: AuthSession): List<Workspace> = listOf(
        Workspace("w1", "Personal", isDefault = true),
        Workspace("w2", "Studio")
    )

    override suspend fun createWorkspace(session: AuthSession, name: String): Workspace = Workspace("w_new", name)

    override suspend fun getApiUsageStats(session: AuthSession): ApiUsageStats = ApiUsageStats(
        requestsMonth = 12_480,
        requestsToday = 42,
        last7Days = listOf(42, 58, 51, 74, 66, 88, 72),
        creditsRemaining = 958,
        dailyLimit = 1_000
    )

    override suspend fun checkApiHealth(): List<EndpointHealth> = listOf(
        EndpointHealth("API gateway", "/files", "HEAD", online = true, latencyMs = 38),
        EndpointHealth("Storage", "/storage", "HEAD", online = true, latencyMs = 24),
        EndpointHealth("Edge functions", "/health", "GET", online = true, latencyMs = 31),
        EndpointHealth("Authentication", "/user", "GET", online = true, latencyMs = 19)
    )

    override suspend fun listApiKeys(session: AuthSession): List<ApiKey> = listOf(
        ApiKey("k1", "cli-laptop", "sq_live_9f2…", "2026-12-27T08:00:00Z", "2026-12-18T00:00:00Z"),
        ApiKey("k2", "ci-backup", "sq_live_41a…", null, "2026-12-22T00:00:00Z")
    )

    override suspend fun createApiKey(session: AuthSession, name: String): String = "sq_live_fake_${name.hashCode()}"

    override suspend fun deleteApiKey(session: AuthSession, keyId: String) = Unit

    override suspend fun listTickets(session: AuthSession): List<SupportTicket> = tickets

    override suspend fun getTicketMessages(session: AuthSession, ticketId: String): List<SupportMessage> =
        messages[ticketId].orEmpty()

    override suspend fun replyToTicket(session: AuthSession, ticketId: String, message: String) {
        val existing = messages[ticketId].orEmpty()
        messages[ticketId] = existing + SupportMessage("m${existing.size + 1}", message, "user")
    }

    override suspend fun createTicket(
        session: AuthSession,
        title: String,
        description: String,
        category: String,
        priority: String
    ): SupportTicket {
        val ticket = SupportTicket("t${tickets.size + 1}", title, category, priority, "open")
        tickets = listOf(ticket) + tickets
        messages[ticket.id] = listOf(SupportMessage("m1", description, "user"))
        return ticket
    }
}
