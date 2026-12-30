package live.squidcloud.app.data

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toCValues
import kotlinx.cinterop.ptr
import kotlinx.cinterop.convert
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.memcpy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSError
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.Foundation.NSBundle
import platform.UIKit.UIActivityViewController
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIPasteboard
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * iOS actuals. HTTP via NSURLSession shared task + semaphore-style
 * continuation; session in NSUserDefaults.
 * TODO(security): move tokens to the iOS Keychain before release — the
 * SessionStore interface already isolates that move.
 */

private fun ByteArray.toNSData(): NSData = memScoped {
    val ptr = toUByteArray().toCValues().ptr
    NSData.create(ptr, size.convert())
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size <= 0) return ByteArray(0)
    val src = bytes ?: return ByteArray(0)
    val out = ByteArray(size)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), src, length) }
    return out
}

private val encodingUtf8 = 4u.convert<UInt>() // NSUTF8StringEncoding

@OptIn(ExperimentalForeignApi::class)
actual object HttpTransport {
    actual suspend fun execute(request: HttpRequest): HttpResponse =
        kotlinx.coroutines.withContext(Dispatchers.Default) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                val url = NSURL(string = request.url)
                val nsRequest = NSMutableURLRequest.requestWithURL(url).apply {
                    setHTTPMethod(request.method)
                    request.headers.forEach { (k, v) -> setValue(v, forHTTPHeaderField = k) }
                    when {
                        request.bodyBytes != null -> setHTTPBody(request.bodyBytes.toNSData())
                        request.body != null -> setHTTPBody(request.body.dataUsingEncoding(encodingUtf8))
                    }
                }
                val task = NSURLSession.sharedSession
                    .dataTaskWithRequest(nsRequest) { data, response, error ->
                        if (error != null) {
                            cont.resumeWithException(
                                SquidApiException("Network error: ${(error as NSError).localizedDescription}")
                            )
                            return@dataTaskWithRequest
                        }
                        val status = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
                        val bodyBytes = data?.toByteArray() ?: ByteArray(0)
                        val bodyString = if (bodyBytes.isNotEmpty()) bodyBytes.decodeToString()
                            else data?.let { NSString.create(it, encodingUtf8) as? String } ?: ""
                        cont.resume(HttpResponse(status, bodyString, bodyBytes))
                    }
                cont.invokeOnCancellation { task.cancel() }
                task.resume()
            }
        }

    actual suspend fun downloadToFile(
        request: HttpRequest,
        path: String,
        onProgress: (written: Long, total: Long) -> Unit
    ): HttpResponse = withContext(Dispatchers.Default) {
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val url = NSURL(string = request.url)
            val nsRequest = NSMutableURLRequest.requestWithURL(url).apply {
                setHTTPMethod(request.method)
                request.headers.forEach { (k, v) -> setValue(v, forHTTPHeaderField = k) }
            }
            val task = NSURLSession.sharedSession
                .dataTaskWithRequest(nsRequest) { data, response, error ->
                    if (error != null) {
                        cont.resumeWithException(
                            SquidApiException("Network error: ${(error as NSError).localizedDescription}")
                        )
                        return@dataTaskWithRequest
                    }
                    val status = (response as? platform.Foundation.NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
                    val bytes = data?.toByteArray() ?: ByteArray(0)
                    if (status in 200..299) {
                        val saved = data?.writeToFile(path, atomically = true) ?: false
                        if (!saved) {
                            cont.resumeWithException(SquidApiException("Could not save the preview"))
                            return@dataTaskWithRequest
                        }
                        onProgress(bytes.size.toLong(), bytes.size.toLong())
                        cont.resume(HttpResponse(status, "", null))
                    } else {
                        cont.resume(HttpResponse(status, bytes.decodeToString(), bytes))
                    }
                }
            cont.invokeOnCancellation { task.cancel() }
            task.resume()
        }
    }
}

actual fun cacheFilePath(name: String): String = NSTemporaryDirectory() + name

actual fun deleteLocalFile(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

actual fun writeCacheFile(name: String, bytes: ByteArray): String {
    val path = cacheFilePath(name)
    val data = bytes.toNSData()
    data.writeToFile(path, atomically = true)
    return path
}

@OptIn(ExperimentalForeignApi::class)
actual class CacheFileWriter actual constructor(name: String) {
    private val filePath = cacheFilePath(name)
    private val handle: NSFileHandle

    init {
        NSFileManager.defaultManager.createFileAtPath(filePath, contents = null, attributes = null)
        handle = NSFileHandle.fileHandleForWritingAtPath(filePath)
            ?: error("Could not open cache file $filePath")
    }

    actual val path: String get() = filePath

    actual fun write(bytes: ByteArray) {
        handle.writeData(bytes.toNSData())
    }

    actual fun close() {
        handle.synchronizeFile()
        handle.closeFile()
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun openUrl(url: String) {
    val nsUrl = NSURL(string = url) ?: return
    UIApplication.sharedApplication.openURL(nsUrl)
}

actual fun copyToClipboard(text: String) {
    UIPasteboard.generalPasteboard.string = text
}

actual fun clipboardText(): String? = UIPasteboard.generalPasteboard.string

actual fun shareText(text: String, subject: String) {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    val activity = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
    root.presentViewController(activity, animated = true, completion = null)
}

actual object DocumentPicker {
    actual fun launch(onResult: (List<SharedFileInfo>) -> Unit) {
        onResult(emptyList())
    }
}

actual fun readUriBytes(uri: String): ByteArray? = null
actual fun readLocalFileBytes(path: String): ByteArray? = null

actual fun saveToDownloads(name: String, mime: String, bytes: ByteArray): String? = null

actual fun localMediaFiles(): List<SharedFileInfo> = emptyList()

actual fun localThumbnail(uri: String, maxPx: Int): ByteArray? = null

actual fun requestMediaAccess(onResult: (Boolean) -> Unit) = onResult(false)

actual fun removeSharedFile(uri: String) = Unit

actual object AppPrefs {
    private fun defaults(): NSUserDefaults = NSUserDefaults.standardUserDefaults
    actual fun getString(key: String): String? = defaults().stringForKey(key)
    actual fun setString(key: String, value: String) { defaults().setObject(value, forKey = key) }
    actual fun getBool(key: String): Boolean = defaults().boolForKey(key)
    actual fun setBool(key: String, value: Boolean) { defaults().setBool(value, forKey = key) }
}

actual fun keepUploadsAlive(active: Boolean, title: String, progress: Int, detail: String) = Unit

actual fun nowEpochSec(): Long = NSDate.timeIntervalSince1970.toLong()

@OptIn(ExperimentalForeignApi::class)
actual object SessionStore {
    private const val KEY_ACCESS = "squidcloud.access_token"
    private const val KEY_REFRESH = "squidcloud.refresh_token"
    private const val KEY_USER = "squidcloud.user_id"
    private const val KEY_EMAIL = "squidcloud.email"
    private const val KEY_EXPIRY = "squidcloud.expires_at"
    private const val KEY_PKCE = "squidcloud.pkce_verifier"

    private fun defaults(): NSUserDefaults = NSUserDefaults.standardUserDefaults

    actual fun save(session: AuthSession) {
        val d = defaults()
        d.setObject(session.accessToken, forKey = KEY_ACCESS)
        d.setObject(session.refreshToken, forKey = KEY_REFRESH)
        d.setObject(session.userId, forKey = KEY_USER)
        d.setObject(session.email, forKey = KEY_EMAIL)
        d.setDouble((session.expiresAtEpochSec ?: 0).toDouble(), forKey = KEY_EXPIRY)
        d.synchronize()
    }

    actual fun load(): AuthSession? {
        val d = defaults()
        val access = d.stringForKey(KEY_ACCESS) ?: return null
        val expiry = d.doubleForKey(KEY_EXPIRY).toLong()
        return AuthSession(
            accessToken = access,
            refreshToken = d.stringForKey(KEY_REFRESH).orEmpty(),
            userId = d.stringForKey(KEY_USER).orEmpty(),
            email = d.stringForKey(KEY_EMAIL).orEmpty(),
            expiresAtEpochSec = expiry.takeIf { it > 0 }
        )
    }

    actual fun clear() {
        val d = defaults()
        listOf(KEY_ACCESS, KEY_REFRESH, KEY_USER, KEY_EMAIL, KEY_EXPIRY, KEY_PKCE).forEach { d.removeObjectForKey(it) }
        d.synchronize()
    }

    actual fun savePkceVerifier(verifier: String) {
        val d = defaults()
        d.setObject(verifier, forKey = KEY_PKCE)
        d.synchronize()
    }

    actual fun loadPkceVerifier(): String? = defaults().stringForKey(KEY_PKCE)

    actual fun clearPkceVerifier() {
        defaults().removeObjectForKey(KEY_PKCE)
    }
}

/**
 * TODO(ios-fonts): register the bundled Lato TTFs via UIAppFonts in the
 * Swift host's Info.plist, then FontFamily(Font("Lato")) can resolve them.
 * Until then iOS renders the system sans at the same weights — layout and
 * motion are unaffected.
 */
actual fun authFontFamily(): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily.Default

actual fun prefersReducedMotion(): Boolean = platform.UIKit.UIAccessibility.isReduceMotionEnabled


actual fun isBiometricAvailable(): Boolean {
    val ctx = platform.LocalAuthentication.LAContext()
    return ctx.canEvaluatePolicy(
        platform.LocalAuthentication.LAPolicy.LAPolicyDeviceOwnerAuthenticationWithBiometrics,
        null
    )
}

actual suspend fun authenticateBiometric(): Boolean =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val ctx = platform.LocalAuthentication.LAContext()
        ctx.evaluatePolicy(
            platform.LocalAuthentication.LAPolicy.LAPolicyDeviceOwnerAuthenticationWithBiometrics,
            "Unlock SquidCloud"
        ) { success, _ ->
            if (cont.isActive) cont.resume(success)
        }
    }

actual fun platformUserAgent(): String = "SquidCloud/12.0.0-alpha.2 (iPhone; iOS)"

actual fun deviceInfo(): DeviceInfo {
    val defaults = NSUserDefaults.standardUserDefaults
    val stored = defaults.stringForKey("native_device_id")
    val id = stored?.takeIf { it.length >= 16 } ?: randomBytes(16).joinToString("") {
        (it.toInt() and 0xff).toString(16).padStart(2, '0')
    }.also { defaults.setObject(it, forKey = "native_device_id") }
    val device = UIDevice.currentDevice
    val version = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
        ?.takeIf { it.isNotBlank() } ?: "1.0.0"
    val model = device.model
    return DeviceInfo(
        deviceId = id,
        name = device.name.ifBlank { "iPhone" },
        model = model,
        brand = "Apple",
        osVersion = "${device.systemName} ${device.systemVersion}",
        appVersion = version,
        platform = "ios"
    )
}

actual fun listStorageRoots(): List<StorageRoot> = emptyList()
actual fun listStorage(rootId: String, limit: Int): List<StorageEntry> = emptyList()
actual fun readStorageFile(path: String, maxBytes: Long): ByteArray? = null

@OptIn(ExperimentalForeignApi::class)
actual fun nowEpochMs(): Long = (NSDate.timeIntervalSince1970 * 1000).toLong()

actual fun nowIsoUtc(): String = isoFromEpochMs(nowEpochMs())

actual fun isoFromEpochMs(ms: Long): String {
    val formatter = platform.Foundation.NSDateFormatter()
    formatter.dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
    formatter.timeZone = platform.Foundation.NSTimeZone.timeZoneWithAbbreviation("UTC")
    formatter.locale = platform.Foundation.NSLocale.localeWithLocaleIdentifier("en_US_POSIX")
    return formatter.stringFromDate(
        platform.Foundation.NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)
    )
}

actual fun randomBytes(count: Int): ByteArray {
    // NSUUID v4 bytes are OS-random; gather enough UUIDs for the request.
    val hex = buildString {
        while (length < count * 2) {
            append(platform.Foundation.NSUUID().UUIDString.replace("-", ""))
        }
    }
    return ByteArray(count) { i ->
        val hi = Character.getNumericValue(hex[i * 2]).toByte()
        val lo = Character.getNumericValue(hex[i * 2 + 1]).toByte()
        ((hi.toInt() shl 4) or lo.toInt()).toByte()
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun sha256(data: ByteArray): ByteArray {
    val digest = ByteArray(32)
    memScoped {
        val dataPtr = data.toUByteArray().toCValues().ptr
        val outPtr = digest.toUByteArray().toCValues().ptr
        platform.CommonCrypto.CC_SHA256(dataPtr, data.size.convert(), outPtr)
        for (i in 0 until 32) {
            digest[i] = outPtr[i].toByte()
        }
    }
    return digest
}

actual fun sha512(data: ByteArray): ByteArray {
    val digest = ByteArray(64)
    memScoped {
        val dataPtr = data.toUByteArray().toCValues().ptr
        val outPtr = digest.toUByteArray().toCValues().ptr
        platform.CommonCrypto.CC_SHA512(dataPtr, data.size.convert(), outPtr)
        for (i in 0 until 64) {
            digest[i] = outPtr[i].toByte()
        }
    }
    return digest
}

actual fun sha256Base64Url(input: String): String =
    base64UrlEncode(sha256(input.encodeToByteArray()))

// TODO(ios-passkey): wire ASAuthorizationPlatformPublicKeyCredentialProvider
// here — the passkey-auth server flow in SquidApi is platform-neutral and
// only the system prompt is missing on iOS.
// Ceremonies run on the TS site in the browser on iOS (see PasskeyPage);
// availability is decided there, so the row/button stays enabled.
actual fun isPasskeyAvailable(): Boolean = true

actual fun performHaptic(kind: HapticKind) {
    when (kind) {
        HapticKind.Tap -> UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
            .impactOccurred()
        HapticKind.Success -> UINotificationFeedbackGenerator()
            .notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
        HapticKind.Error -> UINotificationFeedbackGenerator()
            .notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeError)
    }
}

actual suspend fun credentialGet(requestOptionsJson: String): CredentialPromptResult =
    CredentialPromptResult.Unavailable

actual suspend fun credentialCreate(creationOptionsJson: String): CredentialPromptResult =
    CredentialPromptResult.Unavailable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

actual fun setImmersiveMode(enabled: Boolean) {
    // The Swift host owns status-bar visibility on iOS.
}

actual fun setPreviewOrientation(landscape: Boolean) {
    // The Swift host owns supported orientations on iOS.
}

actual object PhotoPicker {
    actual fun launch(onResult: (ByteArray?) -> Unit) {
        // TODO(ios-photo): PHPickerViewController behind the Swift host.
        onResult(null)
    }
}

actual fun pendingSharedFiles(): List<SharedFileInfo> = emptyList()

actual suspend fun readUriChunk(uri: String, offset: Long, length: Int): ByteArray? = null

actual suspend fun sha256Uri(uri: String): String? = null

actual suspend fun extractOfficeText(bytes: ByteArray, name: String): String? = null

actual suspend fun copyUriToCache(uri: String, name: String): String? = null

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformImage(
    bytes: ByteArray,
    modifier: Modifier,
    contentScale: androidx.compose.ui.layout.ContentScale
) {
    // TODO(ios-photo): decode via UIImage(data:) in the Swift host bridge.
    androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.DarkGray))
}

actual fun pbkdf2Sha256Platform(
    password: ByteArray,
    salt: ByteArray,
    iterations: Int,
    dkLen: Int
): ByteArray = pbkdf2Sha256Kotlin(password, salt, iterations, dkLen)


internal actual fun platformAesGcmEncrypt(
    key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray
): ByteArray? = null

internal actual fun platformAesGcmDecrypt(
    key: ByteArray, iv: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray
): ByteArray? = null
