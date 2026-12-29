package live.squidcloud.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class DownloadState { Running, Done, Failed }

data class DownloadTask(
    val id: Long,
    val fileId: String,
    val name: String,
    val mime: String,
    val sizeBytes: Long,
    val progress: Int,
    val state: DownloadState,
    val error: String? = null
)

/**
 * Downloads run through the same RES54 reader as previews, but outside the
 * composition so leaving the dashboard does not cancel them. Progress drives
 * the dashboard cards and the Android foreground notification, mirroring
 * [UploadManager].
 */
object DownloadManager {
    private val crashGuard = CoroutineExceptionHandler { _, e ->
        println("SquidCloud coroutine: ${e.message ?: e::class.simpleName}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + crashGuard)
    private var seq = 0L

    var tasks by mutableStateOf<List<DownloadTask>>(emptyList())
        private set
    var completedTick by mutableIntStateOf(0)
        private set
    var lastCompletedAt by mutableStateOf(0L)
        private set

    val active: Boolean
        get() = tasks.any { it.state == DownloadState.Running }

    val progress: Int
        get() = tasks.firstOrNull { it.state == DownloadState.Running }?.progress ?: 0

    fun start(
        api: SquidApi,
        session: AuthSession,
        file: FileItem,
        onFinished: (Boolean, String?) -> Unit = { _, _ -> }
    ): Long {
        val id = ++seq
        val task = DownloadTask(
            id = id,
            fileId = file.id,
            name = file.name,
            mime = file.type,
            sizeBytes = file.sizeBytes,
            progress = 0,
            state = DownloadState.Running
        )
        tasks = (tasks + task).takeLast(60)
        keepUploadsAlive(true, "Downloading from SquidCloud", 0, file.name)
        scope.launch {
            try {
                val bytes = api.cloudDownloadFile(session, file.id) { pct ->
                    val next = pct.coerceIn(0, 100)
                    update(id) { it.copy(progress = next) }
                    keepUploadsAlive(true, "Downloading from SquidCloud", next, file.name)
                }
                val mime = file.type.ifBlank { mimeTypeForName(file.name) }
                val saved = saveToDownloads(file.name, mime, bytes)
                if (saved == null) throw SquidApiException("Could not save the file to Downloads.")
                update(id) { it.copy(progress = 100, state = DownloadState.Done) }
                completedTick++
                lastCompletedAt = nowEpochMs()
                keepUploadsAlive(false, "Download complete", 100, file.name)
                onFinished(true, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = friendlyTransferError(e)
                update(id) { it.copy(state = DownloadState.Failed, error = message) }
                keepUploadsAlive(false, "Download failed", 0, message)
                onFinished(false, message)
            } finally {
                delay(6_000)
                tasks = tasks.filter { it.state == DownloadState.Running || it.id == id }
            }
        }
        return id
    }

    fun clearFinished() {
        tasks = tasks.filter { it.state == DownloadState.Running }
    }

    private fun update(id: Long, transform: (DownloadTask) -> DownloadTask) {
        tasks = tasks.map { if (it.id == id) transform(it) else it }
    }
}

/** Turns transport/decrypt failures into short, actionable copy. */
fun friendlyTransferError(error: Throwable): String {
    val raw = error.message?.trim().orEmpty()
    val lower = raw.lowercase()
    return when {
        lower.contains("network") || lower.contains("failed to fetch") ||
            lower.contains("timeout") || lower.contains("connect") ->
            "Network connection lost. Check your connection and try again."
        lower.contains("401") || lower.contains("403") || lower.contains("forbidden") ||
            lower.contains("unauthorized") || lower.contains("permission") ->
            "You do not have permission to download this file."
        lower.contains("decrypt") || lower.contains("unlock your vault") ||
            lower.contains("authentication") ->
            "This file could not be decrypted. Unlock your vault and try again."
        lower.contains("space") || lower.contains("storage full") ->
            "Not enough space on this device. Free some storage and retry."
        lower.contains("too large") || lower.contains("max") ->
            raw.ifBlank { "This file is too large to transfer on this device." }
        raw.isBlank() -> "Transfer failed. Please try again."
        raw.length > 160 -> raw.take(157).trimEnd() + "…"
        else -> raw
    }
}
