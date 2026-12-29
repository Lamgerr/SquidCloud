package live.squidcloud.app.data

actual object AppUpdater {
    actual suspend fun latest(includePrerelease: Boolean): AppRelease? = null
    actual suspend fun releases(): List<AppRelease> = emptyList()
    actual suspend fun install(release: AppRelease, onProgress: (UpdateProgress) -> Unit): String =
        "Updates install through TestFlight or the App Store."
    actual fun notifyAvailable(release: AppRelease) = Unit
    actual fun openInstallSettings() = Unit
    actual fun canInstallPackages(): Boolean = false
}
