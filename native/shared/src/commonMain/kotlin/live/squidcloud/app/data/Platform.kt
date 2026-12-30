package live.squidcloud.app.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * The seam between the shared Compose UI and each platform. This is the
 * whole reason the UI can be written once: HTTP and the session store are
 * the only platform-bound pieces in v1. Everything above them — screens,
 * state machines, the Supabase contract — is common Kotlin.
 *
 * Deliberately dependency-free (HttpURLConnection / NSURLSession) so the
 * first native build has no third-party surface to go wrong; both are
 * swapped behind these interfaces when a richer client is warranted.
 */

data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    /** Raw bytes body (avatar upload) — takes precedence over [body]. */
    val bodyBytes: ByteArray? = null
)

data class HttpResponse(
    val statusCode: Int,
    val body: String,
    /** Raw response bytes (binary downloads / file uploads). */
    val bodyBytes: ByteArray? = null
)

expect object HttpTransport {
    suspend fun execute(request: HttpRequest): HttpResponse

    /**
     * Streams a response straight to [path] (video/PDF previews are far
     * larger than a phone heap). Implementations delete a partial file on
     * failure and report bytes written / total (-1 when unknown).
     */
    suspend fun downloadToFile(
        request: HttpRequest,
        path: String,
        onProgress: (written: Long, total: Long) -> Unit
    ): HttpResponse
}

/** App-private cache path for a preview download (not world-readable). */
expect fun cacheFilePath(name: String): String

/** Removes a cache file; no-op when it is already gone. */
expect fun deleteLocalFile(path: String)

/** Writes decrypted preview bytes to the app cache and returns the path. */
expect fun writeCacheFile(name: String, bytes: ByteArray): String

/**
 * Appends decrypted chunks straight to a cache file so a video/PDF preview
 * never has to exist in the heap. [close] always leaves a complete file.
 */
expect class CacheFileWriter(name: String) {
    val path: String
    fun write(bytes: ByteArray)
    fun close()
}

/** Persists the auth session between launches. Keys are the session fields. */
/**
 * The Lato family (300/400/700) the Auth reference is set in.
 * Android serves the bundled TTFs; iOS serves the system sans until the
 * fonts are registered through UIAppFonts in the Swift host (see
 * iosApp/README.md) — weights still map correctly either way.
 */
expect fun authFontFamily(): androidx.compose.ui.text.font.FontFamily

/** True when the OS asks apps to minimise motion (reference: still). */
expect fun prefersReducedMotion(): Boolean

/** User-agent string for login_sessions / security events (web: navigator.userAgent). */
expect fun platformUserAgent(): String

/** Model, OS, app version and a stable per-install id (native device registry). */
expect fun deviceInfo(): DeviceInfo

/** Media roots the web may browse after the phone approves a pairing code. */
expect fun listStorageRoots(): List<StorageRoot>
expect fun listStorage(rootId: String, limit: Int = 200): List<StorageEntry>
expect fun readStorageFile(path: String, maxBytes: Long = 100L * 1024 * 1024): ByteArray?

/** Wall-clock milliseconds (mockup load() minimum-display timing). */
expect fun nowEpochMs(): Long

/** Current UTC time as ISO-8601 (web: new Date().toISOString()). */
expect fun nowIsoUtc(): String

/** ISO-8601 for an epoch-millisecond value (share expiry presets). */
expect fun isoFromEpochMs(ms: Long): String

/** Cryptographically random bytes (PKCE verifier). */
expect fun randomBytes(count: Int): ByteArray

/** Raw SHA-512 digest (platform crypto) — BIP39 seed derivation. */
expect fun sha512(data: ByteArray): ByteArray

/** Raw SHA-256 digest (platform crypto). */
expect fun sha256(data: ByteArray): ByteArray

/** Standard base64 with padding (web: btoa output stored in BYOK settings). */
fun base64Encode(data: ByteArray): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val sb = StringBuilder((data.size + 2) / 3 * 4)
    var i = 0
    while (i < data.size) {
        val b0 = data[i].toInt() and 0xFF
        val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
        sb.append(alphabet[b0 ushr 2])
        sb.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        sb.append(if (i + 1 < data.size) alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
        sb.append(if (i + 2 < data.size) alphabet[b2 and 0x3F] else '=')
        i += 3
    }
    return sb.toString()
}

/**
 * PBKDF2-HMAC-SHA256 (RFC 2898) over the platform SHA-256. This is the
 * web BYOK derivation (src/services/byok-encryption.ts: 600_000 iterations,
 * 32-byte salt/key) — identical bytes on every client, so a key sealed on
 * native unlocks on web and vice versa.
 */
fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray =
    pbkdf2Sha256Platform(password, salt, iterations, dkLen)

/**
 * Platform-accelerated PBKDF2-HMAC-SHA256. Vault and BYOK derivation run
 * 310k-600k iterations; the pure-Kotlin loop takes tens of seconds on a
 * phone, which reads as a frozen unlock dialog. Android delegates to the
 * platform provider (and falls back to [pbkdf2Sha256Kotlin] on old APIs);
 * the bytes are identical either way.
 */
expect fun pbkdf2Sha256Platform(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray

/** Reference implementation (RFC 2898) used as the platform fallback. */
fun pbkdf2Sha256Kotlin(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray =
    pbkdf2(password, salt, iterations, dkLen, 32) { sha256(it) }

fun pbkdf2Sha512(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray =
    pbkdf2(password, salt, iterations, dkLen, 64) { sha512(it) }

/** HMAC over a 64-byte-block hash (SHA-256 / SHA-512 share the block size). */
fun hmac(key: ByteArray, message: ByteArray, hash: (ByteArray) -> ByteArray): ByteArray {
    val blockKey = if (key.size > 64) hash(key) else key
    val ipad = ByteArray(64) { i -> ((if (i < blockKey.size) blockKey[i].toInt() else 0) xor 0x36).toByte() }
    val opad = ByteArray(64) { i -> ((if (i < blockKey.size) blockKey[i].toInt() else 0) xor 0x5C).toByte() }
    val inner = ByteArray(64 + message.size)
    ipad.copyInto(inner)
    message.copyInto(inner, 64)
    val innerHash = hash(inner)
    val outer = ByteArray(64 + innerHash.size)
    opad.copyInto(outer)
    innerHash.copyInto(outer, 64)
    return hash(outer)
}

fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray = hmac(key, message) { sha256(it) }

private fun pbkdf2(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    dkLen: Int,
    hashLen: Int,
    hash: (ByteArray) -> ByteArray
): ByteArray {
    // HMAC pads are hoisted: BYOK/vault derivations run 310k-600k iterations.
    val blockKey = if (password.size > 64) hash(password) else password
    val ipad = ByteArray(64) { i -> ((if (i < blockKey.size) blockKey[i].toInt() else 0) xor 0x36).toByte() }
    val opad = ByteArray(64) { i -> ((if (i < blockKey.size) blockKey[i].toInt() else 0) xor 0x5C).toByte() }

    fun hmacWithPads(message: ByteArray): ByteArray {
        val inner = ByteArray(64 + message.size)
        ipad.copyInto(inner)
        message.copyInto(inner, 64)
        val innerHash = hash(inner)
        val outer = ByteArray(64 + innerHash.size)
        opad.copyInto(outer)
        innerHash.copyInto(outer, 64)
        return hash(outer)
    }

    val out = mutableListOf<Byte>()
    var block = 1
    while (out.size < dkLen) {
        val blockIndex = byteArrayOf(
            (block ushr 24).toByte(), (block ushr 16).toByte(),
            (block ushr 8).toByte(), block.toByte()
        )
        var u = hmacWithPads(salt + blockIndex)
        val t = u.copyOf()
        repeat(iterations - 1) {
            u = hmacWithPads(u)
            for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        out.addAll(t.toList())
        block++
    }
    return out.toByteArray().copyOf(dkLen)
}

/** Stable 32-byte install secret; the phone proves it to approve a bridge. */
fun deviceSecret(): String {
    val existing = AppPrefs.getString("native_device_secret")
    if (existing != null && existing.length >= 32) return existing
    val secret = randomBytes(32).joinToString("") {
        (it.toInt() and 0xff).toString(16).padStart(2, '0')
    }
    AppPrefs.setString("native_device_secret", secret)
    return secret
}

/** Lower-case hex SHA-256, used for bridge pairing codes. */
fun sha256Hex(input: String): String = sha256Hex(input.encodeToByteArray())

fun sha256Hex(input: ByteArray): String {
    val digest = sha256(input)
    val out = StringBuilder(digest.size * 2)
    for (b in digest) {
        val v = b.toInt() and 0xff
        out.append("0123456789abcdef"[v shr 4])
        out.append("0123456789abcdef"[v and 0x0f])
    }
    return out.toString()
}

/** RFC 4122 v4 UUID without a platform UUID dependency (commonMain). */
fun uuidV4(): String {
    val b = randomBytes(16)
    b[6] = ((b[6].toInt() and 0x0F) or 0x40).toByte()
    b[8] = ((b[8].toInt() and 0x3F) or 0x80).toByte()
    val hex = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}

/** base64url(SHA-256(input)) without padding (PKCE challenge, RFC 7636). */
expect fun sha256Base64Url(input: String): String

/** Base64url-encode without padding. */
fun base64UrlEncode(data: ByteArray): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    val sb = StringBuilder((data.size + 2) / 3 * 4)
    var i = 0
    while (i < data.size) {
        val b0 = data[i].toInt() and 0xFF
        val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
        sb.append(alphabet[b0 ushr 2])
        sb.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        if (i + 1 < data.size) sb.append(alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
        if (i + 2 < data.size) sb.append(alphabet[b2 and 0x3F])
        i += 3
    }
    return sb.toString()
}

/**
 * Passkey outcomes (web: lib/webauthn PasskeyAuthResult). Native-first:
 * the platform prompt runs via Credential Manager (Android) against the
 * same passkey-auth function; when unavailable, callers fall back to
 * the TS-site browser flow (PasskeyPage).
 */
data class PasskeyOutcome(
    val available: Boolean,
    val session: AuthSession? = null,
    val emailConfirmation: Boolean = false,
    val registered: Boolean = false,
    val email: String? = null,
    val message: String? = null
)

sealed interface CredentialPromptResult {
    data class Success(val responseJson: String) : CredentialPromptResult
    data object Unavailable : CredentialPromptResult
    data object Cancelled : CredentialPromptResult
    data class Error(val message: String) : CredentialPromptResult
}

/**
 * Whether a platform authenticator prompt can be offered locally.
 * Android: returns true when a credential provider may exist (the
 * prompt itself reports accurately + callers fall back to browser).
 */
expect fun isPasskeyAvailable(): Boolean

enum class HapticKind { Tap, Success, Error }

/** Short tactile confirmation for native controls and upload outcomes. */
expect fun performHaptic(kind: HapticKind)

/**
 * Semantic haptics for UI controls. Taps are debounced so a fast scroll or a
 * double-fired ripple never turns into a buzz; success/error always land.
 */
object SquidHaptics {
    private var lastTapMs = 0L

    fun tap() {
        val now = nowEpochMs()
        if (now - lastTapMs < 45L) return
        lastTapMs = now
        performHaptic(HapticKind.Tap)
    }

    fun select() = tap()
    fun success() = performHaptic(HapticKind.Success)
    fun error() = performHaptic(HapticKind.Error)
}

/** System passkey picker for [requestOptionsJson]; returns assertion JSON. */
expect suspend fun credentialGet(requestOptionsJson: String): CredentialPromptResult

/** System passkey creation prompt for [creationOptionsJson]; returns attestation JSON. */
expect suspend fun credentialCreate(creationOptionsJson: String): CredentialPromptResult

/** Hides the system bars while a media viewer is fullscreen. */
expect fun setImmersiveMode(enabled: Boolean)

/** Requests landscape for fullscreen video, restoring the sensor default on exit. */
expect fun setPreviewOrientation(landscape: Boolean)

/** Android back gesture; iOS uses the navigation host. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** Base64url-decode (padding optional). */
fun base64UrlDecode(value: String): ByteArray {
    val clean = value.trim().replace('-', '+').replace('_', '/').removeSuffix("=").removeSuffix("=")
    val padded = clean + "===".substring(0, (4 - clean.length % 4) % 4)
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    fun idx(c: Char): Int = alphabet.indexOf(c).coerceAtLeast(0)
    val out = mutableListOf<Byte>()
    var i = 0
    while (i < padded.length) {
        val a = idx(padded[i]); val b = idx(padded[i + 1])
        val c = idx(padded[i + 2]); val d = idx(padded[i + 3])
        out.add(((a shl 2) or (b shr 4)).toByte())
        if (padded[i + 2] != '=') out.add((((b and 0xF) shl 4) or (c shr 2)).toByte())
        if (padded[i + 3] != '=') out.add((((c and 0x3) shl 6) or d).toByte())
        i += 4
    }
    return out.toByteArray()
}

/** System photo picker (web: file input accepting images). Null result = cancelled. */
expect object PhotoPicker {
    fun launch(onResult: (ByteArray?) -> Unit)
}

/** A file handed to the app through ACTION_SEND / share extensions. */
data class SharedFileInfo(
    val name: String,
    val sizeBytes: Long,
    val uri: String
)

expect fun pendingSharedFiles(): List<SharedFileInfo>

/** A file opened in SquidCloud from another app (ACTION_VIEW). */
object ExternalFileStore {
    var pending by mutableStateOf<SharedFileInfo?>(null)
        private set
    var pendingMagnet by mutableStateOf<String?>(null)
        private set
    fun open(file: SharedFileInfo) { pending = file; pendingMagnet = null }
    fun openMagnet(uri: String) { pendingMagnet = uri; pending = null }
    fun close() { pending = null; pendingMagnet = null }
}

/** Reads exactly [length] bytes at [offset] from a content URI without loading the whole file. */
expect suspend fun readUriChunk(uri: String, offset: Long, length: Int): ByteArray?

/** Streaming SHA-256 of a content URI, lowercase hex. Null when unreadable. */
expect suspend fun sha256Uri(uri: String): String?

/** Plain text pulled from OOXML/ODF documents, or null when unsupported. */
expect suspend fun extractOfficeText(bytes: ByteArray, name: String): String?

/** Copies an external content URI into the app cache for media players. */
expect suspend fun copyUriToCache(uri: String, name: String): String?

@Composable
expect fun PlatformImage(
    bytes: ByteArray,
    modifier: Modifier,
    contentScale: androidx.compose.ui.layout.ContentScale = androidx.compose.ui.layout.ContentScale.Crop
)

/** True when a device biometric authenticator can be offered (web: hasBiometric). */
expect fun isBiometricAvailable(): Boolean

/** Shows the system biometric prompt; true only on authenticated success. */
expect suspend fun authenticateBiometric(): Boolean

/** Opens [url] in the system browser (OAuth authorize, support links). */
expect fun openUrl(url: String)

/** Copies text into the system clipboard (share links, API keys, base URL). */
expect fun copyToClipboard(text: String)

/** Current clipboard text, used to capture a 6-digit authenticator code. */
expect fun clipboardText(): String?

/** Native share sheet for links/text (Android ACTION_SEND chooser / iOS share sheet). */
expect fun shareText(text: String, subject: String = "SquidCloud")

/** Opens the system multi-file picker; result descriptors carry content URIs. */
expect object DocumentPicker {
    fun launch(onResult: (List<SharedFileInfo>) -> Unit)
}

/** Reads bytes for a content URI (shared/picked files). */
expect fun readUriBytes(uri: String): ByteArray?

/** Reads an app-local file (torrent cache) from an absolute path. */
expect fun readLocalFileBytes(path: String): ByteArray?

/** Saves a downloaded file into the system Downloads folder; returns a display path or null. */
expect fun saveToDownloads(name: String, mime: String, bytes: ByteArray): String?

/** Local device media (images + videos) available for backup. */
expect fun localMediaFiles(): List<SharedFileInfo>

/** Small JPEG/PNG bytes for a local media URI (gallery thumbnails). */
expect fun localThumbnail(uri: String, maxPx: Int = 256): ByteArray?

/** Requests read access to device media; true when granted. */
expect fun requestMediaAccess(onResult: (Boolean) -> Unit)

/** Removes a queued shared URI after it has uploaded. */
expect fun removeSharedFile(uri: String)

/** Small persistent device prefs (device API key, media auto-backup toggle). */
expect object AppPrefs {
    fun getString(key: String): String?
    fun setString(key: String, value: String)
    fun getBool(key: String): Boolean
    fun setBool(key: String, value: Boolean)
}

/** Keeps the app process foreground while uploads run. */
expect fun keepUploadsAlive(
    active: Boolean,
    title: String = "Uploading to SquidCloud",
    progress: Int = 0,
    detail: String = ""
)

/** Wall-clock seconds — session expiry without a time library. */
expect fun nowEpochSec(): Long

expect object SessionStore {
    fun save(session: AuthSession)
    fun load(): AuthSession?
    fun clear()

    /** OAuth PKCE verifier, held between authorize and the deep-link return. */
    fun savePkceVerifier(verifier: String)
    fun loadPkceVerifier(): String?
    fun clearPkceVerifier()
}
