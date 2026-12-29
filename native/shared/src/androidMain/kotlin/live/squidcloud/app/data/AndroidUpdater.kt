package live.squidcloud.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URL

private const val REPO_API = "https://api.github.com/repos/Lamgerr/SquidCloud"
private val releaseJson = Json { ignoreUnknownKeys = true; isLenient = true }

actual object AppUpdater {
    actual suspend fun latest(includePrerelease: Boolean): AppRelease? =
        releases().firstOrNull { includePrerelease || !it.prerelease }

    actual suspend fun releases(): List<AppRelease> = withContext(Dispatchers.IO) {
        val res = HttpTransport.execute(
            HttpRequest(
                "GET",
                "$REPO_API/releases?per_page=40",
                mapOf(
                    "Accept" to "application/vnd.github+json",
                    "User-Agent" to "SquidCloud-Android"
                )
            )
        )
        if (res.statusCode !in 200..299) return@withContext emptyList()
        runCatching {
            releaseJson.parseToJsonElement(res.body).jsonArray.mapNotNull { element ->
                runCatching { parseRelease(element.jsonObject) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    actual suspend fun install(release: AppRelease, onProgress: (UpdateProgress) -> Unit): String {
        val url = release.apkUrl ?: return "This release has no Android APK asset."
        if (!release.apkUrl.endsWith(".apk", ignoreCase = true)) return "The selected asset is not an APK."
        val ctx = AndroidHost.context ?: return "Android host is not ready."
        val target = File(ctx.cacheDir, "squidcloud-${release.tag}.apk")
        onProgress(UpdateProgress(0.02f, "Downloading ${release.version}"))
        val res = HttpTransport.downloadToFile(
            HttpRequest("GET", url, mapOf("User-Agent" to "SquidCloud-Android")),
            target.absolutePath
        ) { written, total ->
            val fraction = if (total > 0) (written.toFloat() / total).coerceIn(0.02f, 0.94f) else 0.35f
            onProgress(UpdateProgress(fraction, "Downloading ${release.version}"))
        }
        if (res.statusCode !in 200..299) {
            target.delete()
            return "Download failed (${res.statusCode})"
        }
        val expected = release.sha256Url?.let { shaUrl ->
            runCatching {
                val shaRes = HttpTransport.execute(HttpRequest("GET", shaUrl, mapOf("User-Agent" to "SquidCloud-Android")))
                shaRes.body.trim().substringBefore(' ').lowercase().ifBlank { null }
            }.getOrNull()
        }
        if (!expected.isNullOrBlank()) {
            onProgress(UpdateProgress(0.96f, "Verifying signature"))
            val actual = runCatching { sha256File(target) }.getOrNull()
            if (actual != expected) {
                target.delete()
                return "Downloaded APK failed its SHA-256 check."
            }
        }
        onProgress(UpdateProgress(1f, "Opening installer"))
        return runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", target)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            "Installer opened for ${release.version}"
        }.getOrElse { "Could not open the installer: ${it.message}" }
    }

    actual fun notifyAvailable(release: AppRelease) {
        val ctx = AndroidHost.context ?: return
        if (compareVersions(release.version, AppVersion.name) <= 0) return
        val seen = AppPrefs.getString("notified_update")
        if (seen == release.tag) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("squidcloud_updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = launch?.let {
            PendingIntent.getActivity(
                ctx, 7103, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification = NotificationCompat.Builder(ctx, "squidcloud_updates")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("SquidCloud ${release.version} is ready")
            .setContentText("Tap Settings → Updates to install the new release.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(release.title + "\n" + release.notes.take(260)))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(7103, notification) }
        AppPrefs.setString("notified_update", release.tag)
    }

    actual fun openInstallSettings() {
        val ctx = AndroidHost.context ?: return
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    actual fun canInstallPackages(): Boolean {
        val ctx = AndroidHost.context ?: return false
        return if (Build.VERSION.SDK_INT >= 26) ctx.packageManager.canRequestPackageInstalls() else true
    }
}

private fun parseRelease(o: JsonObject): AppRelease {
    val assets = o["assets"]?.jsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
    val names = assets.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
    val apk = assets.firstOrNull {
        it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", true) == true
    }?.jsonObject
    val sha = assets.firstOrNull {
        it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk.sha256", true) == true
    }?.jsonObject
    val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
    return AppRelease(
        tag = tag,
        version = tag.removePrefix("v").ifBlank { "unknown" },
        title = o["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { tag } ?: tag,
        notes = o["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        apkUrl = apk?.let { it["browser_download_url"]?.jsonPrimitive?.contentOrNull },
        sha256Url = sha?.let { it["browser_download_url"]?.jsonPrimitive?.contentOrNull },
        pageUrl = o["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        publishedAt = o["published_at"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        prerelease = o["prerelease"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
    ).also { require(names.isNotEmpty() || it.apkUrl != null) }
}

private fun sha256File(file: File): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
