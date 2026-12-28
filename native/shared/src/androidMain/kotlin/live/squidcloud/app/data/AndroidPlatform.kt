package live.squidcloud.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.browser.customtabs.CustomTabsIntent
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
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
            val bytes = runCatching { stream?.use { it.readBytes() } }.getOrNull() ?: ByteArray(0)
            HttpResponse(code, bytes.toString(Charsets.UTF_8), bytes)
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

    /** Foreground activity (set by MainActivity), for Custom Tabs launches. */
    @Volatile
    var activity: android.app.Activity? = null

    /** Registered by MainActivity (proper lifecycle); used by PhotoPicker. */
    @Volatile
    var photoLauncher: androidx.activity.result.ActivityResultLauncher<String>? = null

    @Volatile
    var pendingPhotoCallback: ((ByteArray?) -> Unit)? = null

    /** Registered by MainActivity: multi-document picker for native uploads. */
    @Volatile
    var fileLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>? = null

    @Volatile
    var pendingFilesCallback: ((List<SharedFileInfo>) -> Unit)? = null

    /** Registered by MainActivity: media read permission request for backups. */
    @Volatile
    var mediaPermLauncher: androidx.activity.result.ActivityResultLauncher<Array<String>>? = null

    @Volatile
    var pendingMediaPermCallback: ((Boolean) -> Unit)? = null

    fun describeUri(uri: android.net.Uri): SharedFileInfo {
        val ctx = context
        var name = uri.lastPathSegment ?: "file"
        var size = 0L
        if (ctx != null) {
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
        }
        return SharedFileInfo(name.ifBlank { "file" }, size, uri.toString())
    }

    fun deliverFiles(uris: List<android.net.Uri>) {
        val cb = pendingFilesCallback
        pendingFilesCallback = null
        cb?.invoke(uris.map { describeUri(it) })
    }

    fun deliverMediaPermission(result: Map<String, Boolean>) {
        val cb = pendingMediaPermCallback
        pendingMediaPermCallback = null
        cb?.invoke(result.values.any { it })
    }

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
    val activity = AndroidHost.activity
    if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
        try {
            CustomTabsIntent.Builder().build().launchUrl(activity, android.net.Uri.parse(url))
            return
        } catch (_: Exception) {
            // fall through to the plain browser intent
        }
    }
    val context = AndroidHost.context ?: return
    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

actual fun copyToClipboard(text: String) {
    val context = AndroidHost.context ?: return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("SquidCloud", text))
}

actual fun shareText(text: String, subject: String) {
    val ctx = AndroidHost.activity ?: AndroidHost.context ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    val chooser = Intent.createChooser(intent, subject)
    if (ctx !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(chooser) }
}

actual object DocumentPicker {
    actual fun launch(onResult: (List<SharedFileInfo>) -> Unit) {
        val launcher = AndroidHost.fileLauncher
        if (launcher == null) {
            onResult(emptyList())
            return
        }
        AndroidHost.pendingFilesCallback = onResult
        runCatching { launcher.launch(arrayOf("*/*")) }.onFailure {
            AndroidHost.pendingFilesCallback = null
            onResult(emptyList())
        }
    }
}

actual fun readUriBytes(uri: String): ByteArray? {
    val ctx = AndroidHost.context ?: return null
    return runCatching {
        ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { it.readBytes() }
    }.getOrNull()
}

actual fun saveToDownloads(name: String, mime: String, bytes: ByteArray): String? {
    val ctx = AndroidHost.context ?: return null
    val safeName = name.ifBlank { "squidcloud-file" }
    val safeMime = mime.ifBlank { "application/octet-stream" }
    return runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, safeMime)
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/$safeName"
        } else {
            @Suppress("DEPRECATION")
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val file = java.io.File(dir, safeName)
            file.writeBytes(bytes)
            "Downloads/$safeName"
        }
    }.getOrNull()
}

actual fun localMediaFiles(): List<SharedFileInfo> {
    val ctx = AndroidHost.context ?: return emptyList()
    val result = mutableListOf<SharedFileInfo>()
    fun collect(collection: android.net.Uri) {
        runCatching {
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE
            )
            ctx.contentResolver.query(
                collection, projection, null, null,
                "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                while (cursor.moveToNext() && result.size < 400) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1) ?: continue
                    val size = cursor.getLong(2)
                    val uri = android.content.ContentUris.withAppendedId(collection, id)
                    result.add(SharedFileInfo(name, size, uri.toString()))
                }
            }
        }
    }
    collect(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    collect(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
    return result
}

actual fun requestMediaAccess(onResult: (Boolean) -> Unit) {
    val ctx = AndroidHost.context
    if (ctx != null) {
        val granted = if (android.os.Build.VERSION.SDK_INT >= 33) {
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (granted) {
            onResult(true)
            return
        }
    }
    val launcher = AndroidHost.mediaPermLauncher
    if (launcher == null) {
        onResult(false)
        return
    }
    AndroidHost.pendingMediaPermCallback = onResult
    val perms = if (android.os.Build.VERSION.SDK_INT >= 33) {
        arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    runCatching { launcher.launch(perms) }.onFailure {
        AndroidHost.pendingMediaPermCallback = null
        onResult(false)
    }
}

actual fun removeSharedFile(uri: String) {
    val target = android.net.Uri.parse(uri)
    AndroidHost.sharedUris.removeAll { it == target }
}

actual object AppPrefs {
    private const val PREFS = "squidcloud-app-prefs"
    private fun prefs() = AndroidHost.context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    actual fun getString(key: String): String? = prefs()?.getString(key, null)
    actual fun setString(key: String, value: String) {
        prefs()?.edit()?.putString(key, value)?.apply()
    }
    actual fun getBool(key: String): Boolean = prefs()?.getBoolean(key, false) ?: false
    actual fun setBool(key: String, value: Boolean) {
        prefs()?.edit()?.putBoolean(key, value)?.apply()
    }
}

actual fun keepUploadsAlive(active: Boolean, title: String) {
    val ctx = AndroidHost.context ?: return
    val intent = Intent(ctx, UploadKeepAliveService::class.java).apply {
        action = UploadKeepAliveService.ACTION_UPDATE
        putExtra(UploadKeepAliveService.EXTRA_ACTIVE, active)
        putExtra(UploadKeepAliveService.EXTRA_TITLE, title)
    }
    runCatching {
        if (active) {
            if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
            else ctx.startService(intent)
        } else {
            ctx.stopService(Intent(ctx, UploadKeepAliveService::class.java))
        }
    }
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


actual fun isBiometricAvailable(): Boolean {
    val ctx = AndroidHost.context ?: return false
    return runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val mgr = ctx.getSystemService(android.hardware.biometrics.BiometricManager::class.java)
            mgr.canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
        } else {
            val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
            km.isDeviceSecure
        }
    }.getOrDefault(false)
}

actual suspend fun authenticateBiometric(): Boolean {
    val activity = AndroidHost.activity ?: return false
    if (android.os.Build.VERSION.SDK_INT < 28) return false
    return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val executor = androidx.core.content.ContextCompat.getMainExecutor(activity)
        val prompt = android.hardware.biometrics.BiometricPrompt.Builder(activity)
            .setTitle("Unlock SquidCloud")
            .setNegativeButton("Cancel", executor) { _, _ -> }
            .setConfirmationRequired(true)
            .build()
        val callback = object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                if (cont.isActive) cont.resume(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (cont.isActive) cont.resume(false)
            }
        }
        val signal = android.os.CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        try {
            prompt.authenticate(signal, executor, callback)
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(false)
        }
    }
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
    // Availability is decided by attempting the prompt: the credentials
    // library covers pre-34 devices via Play Services, and any failure
    // falls back to the TS-site browser flow in the callers.
    true

actual suspend fun credentialGet(requestOptionsJson: String): CredentialPromptResult {
    val ctx = AndroidHost.context ?: return CredentialPromptResult.Unavailable
    val manager = runCatching { CredentialManager.create(ctx) }.getOrNull()
        ?: return CredentialPromptResult.Unavailable
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(GetPublicKeyCredentialOption(requestOptionsJson))
        .build()
    return try {
        val response = manager.getCredential(ctx, request)
        val credential = response.credential as? PublicKeyCredential
            ?: return CredentialPromptResult.Error("Unexpected credential type from the system prompt.")
        CredentialPromptResult.Success(credential.authenticationResponseJson)
    } catch (e: GetCredentialCancellationException) {
        CredentialPromptResult.Cancelled
    } catch (e: GetCredentialException) {
        CredentialPromptResult.Error(e.message ?: e.type)
    } catch (e: Exception) {
        CredentialPromptResult.Error(e.message ?: "Passkey sign-in failed.")
    }
}

actual suspend fun credentialCreate(creationOptionsJson: String): CredentialPromptResult {
    val ctx = AndroidHost.context ?: return CredentialPromptResult.Unavailable
    val manager = runCatching { CredentialManager.create(ctx) }.getOrNull()
        ?: return CredentialPromptResult.Unavailable
    val request = CreatePublicKeyCredentialRequest(creationOptionsJson)
    return try {
        val response = manager.createCredential(ctx, request)
        val created = response as? CreatePublicKeyCredentialResponse
            ?: return CredentialPromptResult.Error("Unexpected credential type from the system prompt.")
        CredentialPromptResult.Success(created.registrationResponseJson)
    } catch (e: CreateCredentialCancellationException) {
        CredentialPromptResult.Cancelled
    } catch (e: CreateCredentialException) {
        CredentialPromptResult.Error(e.message ?: e.type)
    } catch (e: Exception) {
        CredentialPromptResult.Error(e.message ?: "Passkey registration failed.")
    }
}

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

actual fun pbkdf2Sha256Platform(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    dkLen: Int
): ByteArray = try {
    // The provider UTF-8 encodes the chars, so decoding the UTF-8 password
    // bytes back to a String round-trips to the same bytes.
    val spec = javax.crypto.spec.PBEKeySpec(
        password.decodeToString().toCharArray(),
        salt,
        iterations,
        dkLen * 8
    )
    javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(spec).encoded
} catch (_: Exception) {
    // PBKDF2WithHmacSHA256 is API 26+; minSdk is 24.
    pbkdf2Sha256Kotlin(password, salt, iterations, dkLen)
}
