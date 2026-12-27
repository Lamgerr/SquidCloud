package live.squidcloud.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

/**
 * Android actuals. HTTP via HttpURLConnection (no third-party client to
 * go wrong on the first build); session in SharedPreferences.
 * TODO(security): move the stored tokens behind Android Keystore-backed
 * encryption before release — the interface already isolates that move.
 */

actual object HttpTransport {
    actual suspend fun execute(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
            requestMethod = request.method
            connectTimeout = 20_000
            readTimeout = 30_000
            request.headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (request.bodyBytes != null) {
                doOutput = true
                outputStream.use { it.write(request.bodyBytes) }
            } else if (request.body != null) {
                doOutput = true
                outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            HttpResponse(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

actual fun nowEpochSec(): Long = System.currentTimeMillis() / 1000

/** Set by the Android host (androidApp) before the Compose tree mounts. */
object AndroidHost {
    @Volatile
    var context: Context? = null

    /** Registered by MainActivity (proper lifecycle); used by PhotoPicker. */
    @Volatile
    var photoLauncher: androidx.activity.result.ActivityResultLauncher<String>? = null

    @Volatile
    var pendingPhotoCallback: ((ByteArray?) -> Unit)? = null

    /** URIs from ACTION_SEND(_MULTIPLE) share intents, queued for the vault. */
    val sharedUris: MutableList<android.net.Uri> = mutableListOf()

    fun deliverPhoto(uri: android.net.Uri?) {
        val bytes = runCatching {
            if (uri == null) null
            else context?.contentResolver?.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        val callback = pendingPhotoCallback
        pendingPhotoCallback = null
        callback?.invoke(bytes)
    }
}

actual fun openUrl(url: String) {
    val context = AndroidHost.context ?: return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

actual object SessionStore {
    private const val PREFS = "squidcloud-session"
    private const val KEY_ACCESS = "access_token"
    private const val KEY_REFRESH = "refresh_token"
    private const val KEY_USER = "user_id"
    private const val KEY_EMAIL = "email"
    private const val KEY_EXPIRY = "expires_at"
    private const val KEY_PKCE = "pkce_verifier"

    private fun prefs() = AndroidHost.context
        ?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        ?: error("AndroidHost.context is not set")

    actual fun save(session: AuthSession) {
        prefs().edit()
            .putString(KEY_ACCESS, session.accessToken)
            .putString(KEY_REFRESH, session.refreshToken)
            .putString(KEY_USER, session.userId)
            .putString(KEY_EMAIL, session.email)
            .putLong(KEY_EXPIRY, session.expiresAtEpochSec ?: 0L)
            .apply()
    }

    actual fun load(): AuthSession? {
        val p = prefs()
        val access = p.getString(KEY_ACCESS, null) ?: return null
        return AuthSession(
            accessToken = access,
            refreshToken = p.getString(KEY_REFRESH, "").orEmpty(),
            userId = p.getString(KEY_USER, "").orEmpty(),
            email = p.getString(KEY_EMAIL, "").orEmpty(),
            expiresAtEpochSec = p.getLong(KEY_EXPIRY, 0L).takeIf { it > 0 }
        )
    }

    actual fun clear() {
        prefs().edit().clear().apply()
    }

    actual fun savePkceVerifier(verifier: String) {
        prefs().edit().putString(KEY_PKCE, verifier).apply()
    }

    actual fun loadPkceVerifier(): String? = prefs().getString(KEY_PKCE, null)

    actual fun clearPkceVerifier() {
        prefs().edit().remove(KEY_PKCE).apply()
    }
}

/** Bundled Lato (300/400/700) — see res/font. */
actual fun authFontFamily(): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily(
        androidx.compose.ui.text.font.Font(live.squidcloud.shared.R.font.lato_light, androidx.compose.ui.text.font.FontWeight.Light),
        androidx.compose.ui.text.font.Font(live.squidcloud.shared.R.font.lato_regular, androidx.compose.ui.text.font.FontWeight.Normal),
        androidx.compose.ui.text.font.Font(live.squidcloud.shared.R.font.lato_bold, androidx.compose.ui.text.font.FontWeight.Bold)
    )

actual fun prefersReducedMotion(): Boolean {
    val context = AndroidHost.context ?: return false
    val scale = android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    return scale == 0f
}

actual fun platformUserAgent(): String =
    "SquidCloud/12.0.0 (Android ${android.os.Build.VERSION.RELEASE}; ${android.os.Build.MODEL})"

actual fun nowEpochMs(): Long = System.currentTimeMillis()

actual fun nowIsoUtc(): String {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
    fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return fmt.format(java.util.Date())
}

actual fun randomBytes(count: Int): ByteArray =
    ByteArray(count).also { java.security.SecureRandom().nextBytes(it) }

private val sha256Digest = ThreadLocal.withInitial {
    java.security.MessageDigest.getInstance("SHA-256")
}

actual fun sha256(data: ByteArray): ByteArray {
    val digest = sha256Digest.get()!!
    digest.reset()
    return digest.digest(data)
}

private val sha512Digest = ThreadLocal.withInitial {
    java.security.MessageDigest.getInstance("SHA-512")
}

actual fun sha512(data: ByteArray): ByteArray {
    val digest = sha512Digest.get()!!
    digest.reset()
    return digest.digest(data)
}

actual fun sha256Base64Url(input: String): String =
    base64UrlEncode(sha256(input.toByteArray(Charsets.UTF_8)))

actual fun isPasskeyAvailable(): Boolean =
    // No local passkey plumbing on Android: ceremonies run on the TS site
    // in the browser (PasskeyPage), which reports "unsupported" itself
    // when the device/browser really has no platform authenticator.
    // A Credential Manager feature check here would only wrongly disable
    // the row on devices where Chrome/GMS can still do passkeys.
    true

actual object PhotoPicker {
    actual fun launch(onResult: (ByteArray?) -> Unit) {
        val launcher = AndroidHost.photoLauncher
        if (launcher == null) {
            onResult(null)
            return
        }
        AndroidHost.pendingPhotoCallback = onResult
        runCatching { launcher.launch("image/*") }
            .onFailure {
                AndroidHost.pendingPhotoCallback = null
                onResult(null)
            }
    }
}

actual fun pendingSharedFiles(): List<SharedFileInfo> {
    val ctx = AndroidHost.context ?: return emptyList()
    return AndroidHost.sharedUris.map { uri ->
        var name = uri.lastPathSegment ?: "shared-file"
        var size = 0L
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    name = cursor.getString(0) ?: name
                    size = cursor.getLong(1)
                }
            }
        }
        SharedFileInfo(name.ifBlank { "shared-file" }, size, uri.toString())
    }
}

@Composable
actual fun PlatformImage(bytes: ByteArray, modifier: Modifier, contentScale: ContentScale) {
    val bitmap = remember(bytes) {
        runCatching {
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        androidx.compose.foundation.layout.Box(modifier.background(Color.DarkGray))
    }
}
