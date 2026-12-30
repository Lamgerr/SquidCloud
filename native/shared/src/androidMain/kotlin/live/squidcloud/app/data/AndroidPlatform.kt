package live.squidcloud.app.data

import android.content.pm.ActivityInfo

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.foundation.Image
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
            val bodyBytes = request.bodyBytes ?: request.body?.toByteArray(Charsets.UTF_8)
            if (bodyBytes != null) {
                // B2's pre-signed PUT rejects chunked transfer encoding with 400.
                setFixedLengthStreamingMode(bodyBytes.size)
                doOutput = true
                outputStream.use { it.write(bodyBytes) }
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

    actual suspend fun downloadToFile(
    request: HttpRequest,
    path: String,
    onProgress: (written: Long, total: Long) -> Unit
): HttpResponse = withContext(Dispatchers.IO) {
    val target = java.io.File(path)
    target.parentFile?.mkdirs()
    val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
        requestMethod = request.method
        connectTimeout = 20_000
        readTimeout = 60_000
        request.headers.forEach { (k, v) -> setRequestProperty(k, v) }
        val bodyBytes = request.bodyBytes ?: request.body?.toByteArray(Charsets.UTF_8)
        if (bodyBytes != null) {
            setFixedLengthStreamingMode(bodyBytes.size)
            doOutput = true
            outputStream.use { it.write(bodyBytes) }
        }
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) {
            val body = runCatching { connection.errorStream?.use { it.readBytes() } }.getOrNull() ?: ByteArray(0)
            target.delete()
            return@withContext HttpResponse(code, body.toString(Charsets.UTF_8), body)
        }
        val total = connection.contentLengthLong
        var written = 0L
        connection.inputStream.use { input ->
            java.io.BufferedOutputStream(target.outputStream(), 64 * 1024).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    written += read
                    onProgress(written, total)
                }
            }
        }
        HttpResponse(code, "", null)
    } catch (e: Exception) {
        target.delete()
        throw e
    } finally {
        connection.disconnect()
    }
}
}

actual fun cacheFilePath(name: String): String {
    val dir = AndroidHost.context?.cacheDir ?: java.io.File(System.getProperty("java.io.tmpdir") ?: ".")
    return java.io.File(dir, name).absolutePath
}

actual fun deleteLocalFile(path: String) {
    runCatching { java.io.File(path).delete() }
}

actual fun writeCacheFile(name: String, bytes: ByteArray): String {
    val path = cacheFilePath(name)
    java.io.File(path).writeBytes(bytes)
    return path
}

actual class CacheFileWriter actual constructor(name: String) {
    private val file = java.io.File(cacheFilePath(name))
    private val stream = java.io.FileOutputStream(file)

    actual val path: String get() = file.absolutePath

    actual fun write(bytes: ByteArray) {
        stream.write(bytes)
    }

    actual fun close() {
        runCatching { stream.fd.sync() }
        stream.close()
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
    if (activity != null && !activity.isFinishing && !activity.isDestroyed && url.startsWith("http")) {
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

actual fun clipboardText(): String? {
    val context = AndroidHost.context ?: return null
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()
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

actual fun readLocalFileBytes(path: String): ByteArray? =
    runCatching { java.io.File(path).readBytes() }.getOrNull()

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

actual fun localThumbnail(uri: String, maxPx: Int): ByteArray? {
    val ctx = AndroidHost.context ?: return null
    return runCatching {
        val parsed = android.net.Uri.parse(uri)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            ctx.contentResolver.loadThumbnail(parsed, android.util.Size(maxPx, maxPx), null)
                .let { bmp ->
                    val out = java.io.ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
                    out.toByteArray()
                }
        } else null
    }.getOrNull()
}

actual suspend fun readUriChunk(uri: String, offset: Long, length: Int): ByteArray? = withContext(Dispatchers.IO) {
    val ctx = AndroidHost.context ?: return@withContext null
    runCatching {
        ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            var skipped = 0L
            while (skipped < offset) {
                val step = input.skip(offset - skipped)
                if (step <= 0) {
                    if (input.read() < 0) return@use null
                    skipped++
                } else skipped += step
            }
            val out = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(out, read, length - read)
                if (n < 0) break
                read += n
            }
            if (read == 0) null else out.copyOf(read)
        }
    }.getOrNull()
}

actual suspend fun sha256Uri(uri: String): String? = withContext(Dispatchers.IO) {
    val ctx = AndroidHost.context ?: return@withContext null
    runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        } ?: return@runCatching null
        digest.digest().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    }.getOrNull()
}

actual suspend fun extractOfficeText(bytes: ByteArray, name: String): String? = withContext(Dispatchers.IO) {
    runCatching {
        val ext = name.substringAfterLast('.', "").lowercase()
        val wanted = when (ext) {
            "docx" -> listOf("word/document.xml")
            "xlsx" -> listOf("xl/sharedStrings.xml", "xl/worksheets/sheet1.xml")
            "pptx" -> emptyList()
            "odt", "ods", "odp" -> listOf("content.xml")
            else -> emptyList()
        }
        if (ext == "rtf") {
            return@runCatching bytes.decodeToString().replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), " ")
                .replace(Regex("[{}]"), "").trim().ifBlank { null }
        }
        val out = StringBuilder()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name
                val take = wanted.isEmpty() && entryName.startsWith("ppt/slides/slide") && entryName.endsWith(".xml") ||
                    wanted.any { entryName == it }
                if (take) {
                    val xml = zip.readBytes().decodeToString()
                    val values = Regex("<(?:w:t|a:t|text:p|text:span)[^>]*>(.*?)</(?:w:t|a:t|text:p|text:span)>", RegexOption.DOT_MATCHES_ALL)
                        .findAll(xml).map { it.groupValues[1] }
                        .map { it.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").trim() }
                        .filter { it.isNotEmpty() }.toList()
                    if (values.isNotEmpty()) {
                        if (out.isNotEmpty()) out.append("\n\n")
                        out.append(values.joinToString("  "))
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        out.toString().trim().ifBlank { null }
    }.getOrNull()
}

actual suspend fun copyUriToCache(uri: String, name: String): String? = withContext(Dispatchers.IO) {
    val ctx = AndroidHost.context ?: return@withContext null
    runCatching {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(72).ifBlank { "external" }
        val file = java.io.File(ctx.cacheDir, "sq_external_${nowEpochMs()}_$safe")
        ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null
        file.absolutePath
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
            listOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_AUDIO
            ).all {
                androidx.core.content.ContextCompat.checkSelfPermission(ctx, it) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            }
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
        arrayOf(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            android.Manifest.permission.READ_MEDIA_VIDEO,
            android.Manifest.permission.READ_MEDIA_AUDIO
        )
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

actual fun keepUploadsAlive(active: Boolean, title: String, progress: Int, detail: String) {
    val ctx = AndroidHost.context ?: return
    val intent = Intent(ctx, UploadKeepAliveService::class.java).apply {
        action = UploadKeepAliveService.ACTION_UPDATE
        putExtra(UploadKeepAliveService.EXTRA_ACTIVE, active)
        putExtra(UploadKeepAliveService.EXTRA_TITLE, title)
        putExtra(UploadKeepAliveService.EXTRA_PROGRESS, progress)
        putExtra(UploadKeepAliveService.EXTRA_DETAIL, detail)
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
    "SquidCloud/12.0.0-alpha.2 (Android ${android.os.Build.VERSION.RELEASE}; ${android.os.Build.MODEL})"

actual fun deviceInfo(): DeviceInfo {
    val ctx = AndroidHost.context
    val stored = AppPrefs.getString("native_device_id")
    val id = stored?.takeIf { it.length >= 16 } ?: randomBytes(16).joinToString("") {
        (it.toInt() and 0xff).toString(16).padStart(2, '0')
    }.also { AppPrefs.setString("native_device_id", it) }
    val brand = android.os.Build.MANUFACTURER?.replaceFirstChar { c -> c.uppercase() }?.trim().orEmpty()
    val model = android.os.Build.MODEL?.trim().orEmpty().ifBlank { "Android device" }
    val appVersion = runCatching {
        ctx?.packageManager?.getPackageInfo(ctx.packageName, 0)?.versionName
    }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    return DeviceInfo(
        deviceId = id,
        name = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { model },
        model = model,
        brand = brand.ifBlank { "Android" },
        osVersion = "Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})",
        appVersion = appVersion,
        platform = "android"
    )
}

actual fun listStorageRoots(): List<StorageRoot> {
    val ctx = AndroidHost.context ?: return emptyList()
    val roots = mutableListOf<StorageRoot>()
    fun add(id: String, label: String, uri: android.net.Uri) {
        val ok = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.count >= 0 } ?: false
        }.getOrDefault(false)
        if (ok) roots.add(StorageRoot(id, label))
    }
    add("images", "Photos", android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    add("video", "Videos", android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
    add("audio", "Audio", android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        add("downloads", "Downloads", android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI)
    }
    return roots
}

actual fun listStorage(rootId: String, limit: Int): List<StorageEntry> {
    val ctx = AndroidHost.context ?: return emptyList()
    val uri = when (rootId) {
        "images" -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        "video" -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        "audio" -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        "downloads" -> if (android.os.Build.VERSION.SDK_INT >= 29)
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI else return emptyList()
        else -> return emptyList()
    }
    val cols = mutableListOf(
        android.provider.MediaStore.MediaColumns._ID,
        android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
        android.provider.MediaStore.MediaColumns.SIZE,
        android.provider.MediaStore.MediaColumns.MIME_TYPE,
        android.provider.MediaStore.MediaColumns.DATE_MODIFIED
    )
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        cols.add(android.provider.MediaStore.MediaColumns.RELATIVE_PATH)
    }
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
        timeZone = java.util.TimeZone.getTimeZone("UTC")
    }
    val out = mutableListOf<StorageEntry>()
    runCatching {
        ctx.contentResolver.query(
            uri, cols.toTypedArray(), null, null,
            "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndex(android.provider.MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = c.getColumnIndex(android.provider.MediaStore.MediaColumns.SIZE)
            val mimeCol = c.getColumnIndex(android.provider.MediaStore.MediaColumns.MIME_TYPE)
            val dateCol = c.getColumnIndex(android.provider.MediaStore.MediaColumns.DATE_MODIFIED)
            val relCol = if (android.os.Build.VERSION.SDK_INT >= 29)
                c.getColumnIndex(android.provider.MediaStore.MediaColumns.RELATIVE_PATH) else -1
            var n = 0
            while (c.moveToNext() && n < limit) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol) ?: "file-$id"
                val size = c.getLong(sizeCol)
                val mime = c.getString(mimeCol) ?: "application/octet-stream"
                val secs = c.getLong(dateCol)
                val rel = if (relCol >= 0) c.getString(relCol) else null
                out.add(
                    StorageEntry(
                        name = name,
                        path = android.content.ContentUris.withAppendedId(uri, id).toString(),
                        sizeBytes = size,
                        mime = mime,
                        modifiedAt = if (secs > 0) fmt.format(java.util.Date(secs * 1000)) else null,
                        folder = rel
                    )
                )
                n++
            }
        }
    }
    return out
}

actual fun readStorageFile(path: String, maxBytes: Long): ByteArray? {
    val ctx = AndroidHost.context ?: return null
    return runCatching {
        ctx.contentResolver.openInputStream(android.net.Uri.parse(path))?.use { input ->
            val buf = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                buf.write(chunk, 0, n)
            }
            buf.toByteArray()
        }
    }.getOrNull()
}

actual fun nowEpochMs(): Long = System.currentTimeMillis()

actual fun nowIsoUtc(): String = isoFromEpochMs(System.currentTimeMillis())

actual fun isoFromEpochMs(ms: Long): String {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
    fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return fmt.format(java.util.Date(ms))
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

actual fun isPasskeyAvailable(): Boolean = true

actual fun performHaptic(kind: HapticKind) {
    val context = AndroidHost.activity ?: AndroidHost.context
    val feedback = when (kind) {
        HapticKind.Tap -> android.view.HapticFeedbackConstants.VIRTUAL_KEY
        HapticKind.Success ->
            if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM
            else android.view.HapticFeedbackConstants.LONG_PRESS
        HapticKind.Error ->
            if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.REJECT
            else android.view.HapticFeedbackConstants.LONG_PRESS
    }
    val performed = runCatching {
        AndroidHost.activity?.window?.decorView?.performHapticFeedback(feedback) == true
    }.getOrDefault(false)
    if (performed && kind == HapticKind.Tap) return
    if (context == null) return

    val vibrator = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        }
    }.getOrNull() ?: return

    runCatching {
        when {
            android.os.Build.VERSION.SDK_INT >= 26 -> {
                val effect = if (kind == HapticKind.Error) {
                    android.os.VibrationEffect.createWaveform(
                        longArrayOf(0L, 16L, 42L, 22L),
                        intArrayOf(0, 110, 0, 110),
                        -1
                    )
                } else {
                    android.os.VibrationEffect.createOneShot(
                        if (kind == HapticKind.Success) 18L else 10L,
                        if (kind == HapticKind.Success) 95 else 45
                    )
                }
                vibrator.vibrate(effect)
            }
            else -> {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (kind == HapticKind.Error) 70L else 14L)
            }
        }
    }
}

actual suspend fun credentialGet(requestOptionsJson: String): CredentialPromptResult {
    val ctx = AndroidHost.activity ?: AndroidHost.context ?: return CredentialPromptResult.Unavailable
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

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = enabled, onBack = onBack)
}

actual fun setPreviewOrientation(landscape: Boolean) {
    val activity = AndroidHost.activity ?: return
    activity.runOnUiThread {
        activity.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

actual fun setImmersiveMode(enabled: Boolean) {
    val activity = AndroidHost.activity ?: return
    activity.runOnUiThread {
        val window = activity.window
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        // The activity is already edge-to-edge; only the bars' visibility
        // changes, so the Compose inset tree stays stable.
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

actual suspend fun credentialCreate(creationOptionsJson: String): CredentialPromptResult {
    val ctx = AndroidHost.activity ?: AndroidHost.context ?: return CredentialPromptResult.Unavailable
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

internal actual fun platformAesGcmEncrypt(
    key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray
): ByteArray? = runCatching {
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        javax.crypto.Cipher.ENCRYPT_MODE,
        javax.crypto.spec.SecretKeySpec(key, "AES"),
        javax.crypto.spec.GCMParameterSpec(128, iv)
    )
    if (aad.isNotEmpty()) cipher.updateAAD(aad)
    cipher.doFinal(plaintext)
}.getOrNull()

internal actual fun platformAesGcmDecrypt(
    key: ByteArray, iv: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray
): ByteArray? = runCatching {
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        javax.crypto.Cipher.DECRYPT_MODE,
        javax.crypto.spec.SecretKeySpec(key, "AES"),
        javax.crypto.spec.GCMParameterSpec(128, iv)
    )
    if (aad.isNotEmpty()) cipher.updateAAD(aad)
    cipher.doFinal(ciphertextAndTag)
}.getOrNull()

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
