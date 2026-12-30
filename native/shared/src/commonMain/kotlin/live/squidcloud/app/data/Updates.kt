package live.squidcloud.app.data

/** Installed build identity, filled by the Android/iOS host before Compose. */
object AppVersion {
    var name: String = "12.0.12"
    var code: Int = 0
}

data class AppRelease(
    val tag: String,
    val version: String,
    val title: String,
    val notes: String,
    val apkUrl: String?,
    val sha256Url: String?,
    val pageUrl: String,
    val publishedAt: String,
    val prerelease: Boolean
)

data class UpdateProgress(
    val fraction: Float = 0f,
    val label: String = ""
)

/**
 * GitHub-release updater. There is no backend rewrite here: the release
 * assets are the same APK the CI publishes, and installation goes through
 * Android's package installer with a FileProvider URI.
 */
expect object AppUpdater {
    suspend fun latest(includePrerelease: Boolean = false): AppRelease?
    suspend fun releases(): List<AppRelease>
    suspend fun install(release: AppRelease, onProgress: (UpdateProgress) -> Unit): String
    fun notifyAvailable(release: AppRelease)
    fun openInstallSettings()
    fun canInstallPackages(): Boolean
}

fun compareVersions(a: String, b: String): Int {
    fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
    val x = parts(a)
    val y = parts(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0)
        if (d != 0) return d
    }
    return 0
}
