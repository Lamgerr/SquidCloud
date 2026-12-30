package live.squidcloud.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class UploadState { Queued, Running, Done, Failed, Cancelled }

data class UploadTask(
    val id: Long,
    val name: String,
    val sizeBytes: Long,
    val progress: Int,
    val state: UploadState,
    val uri: String = "",
    val error: String? = null,
    val backup: Boolean = false
)

/**
 * Background upload queue for the dashboard and media backup. The mockup
 * keeps uploads alive across tab switches (`Background upload · chunked`)
 * and reports progress through the avatar ring, so the queue lives outside
 * the composition and only exposes snapshot state.
 */
object UploadManager {
    private val crashGuard = CoroutineExceptionHandler { _, e ->
        println("SquidCloud coroutine: ${e.message ?: e::class.simpleName}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + crashGuard)
    private var seq = 0L

    var tasks by mutableStateOf<List<UploadTask>>(emptyList())
        private set
    var completedTick by mutableIntStateOf(0)
        private set
    var lastCompletedAt by mutableStateOf(0L)
        private set
    private var lastNotifyBucket = -1
    private var backupJob: Job? = null

    val active: Boolean
        get() = tasks.any { it.state == UploadState.Queued || it.state == UploadState.Running }

    val progress: Int
        get() {
            val running = tasks.filter { it.state == UploadState.Queued || it.state == UploadState.Running }
            if (running.isEmpty()) return if (tasks.isNotEmpty()) 100 else 0
            return running.sumOf { it.progress } / running.size
        }

    val backupActive: Boolean
        get() = tasks.any { it.backup && (it.state == UploadState.Queued || it.state == UploadState.Running) }

    val backupProgress: Int
        get() {
            val running = tasks.filter { it.backup && (it.state == UploadState.Queued || it.state == UploadState.Running) }
            if (running.isEmpty()) return if (tasks.any { it.backup }) 100 else 0
            return running.sumOf { it.progress } / running.size
        }

    val backupFailed: Boolean
        get() = tasks.any { it.backup && it.state == UploadState.Failed }

    fun enqueue(
        api: SquidApi,
        session: AuthSession,
        workspaceId: String?,
        folderPath: String?,
        items: List<SharedFileInfo>,
        backup: Boolean = false
    ) {
        if (items.isEmpty()) return
        // A backup pass can finish and clear its rows before a second pass has
        // read the cloud listing. Treat recently completed backup rows as
        // queued too, or every relaunch re-uploads the same media.
        val alreadyQueued = tasks
            .filter {
                it.state == UploadState.Queued || it.state == UploadState.Running ||
                    (backup && it.backup && it.state == UploadState.Done)
            }
            .mapTo(mutableSetOf()) { it.uri }
        val fresh = items.filter { it.uri !in alreadyQueued }
        if (fresh.isEmpty()) return
        val queued = fresh.map { item ->
            UploadTask(
                id = ++seq,
                name = item.name,
                sizeBytes = item.sizeBytes,
                progress = 0,
                state = UploadState.Queued,
                uri = item.uri,
                backup = backup
            )
        }
        if (backup) backupJob?.cancel()
        tasks = (tasks + queued).takeLast(400)
        keepUploadsAlive(true, "Preparing ${fresh.size} upload${if (fresh.size == 1) "" else "s"}", 0, fresh.first().name)
        val job = scope.launch {
            queued.forEach { task ->
                val item = fresh.firstOrNull { it.uri == task.uri && it.name == task.name }
                if (item == null) {
                    update(task.id) { it.copy(state = UploadState.Failed, error = "File is no longer available") }
                    return@forEach
                }
                if (item.sizeBytes > 150L * 1024 * 1024) {
                    update(task.id) {
                        it.copy(state = UploadState.Failed, error = "Too large for on-device upload (max 150 MB)")
                    }
                    return@forEach
                }
                update(task.id) { it.copy(state = UploadState.Running, progress = 2) }
                lastNotifyBucket = -1
                publishStatus()
                try {
                    val uploaded = api.cloudUploadUri(
                        session = session,
                        name = item.name,
                        mime = mimeTypeForName(item.name),
                        sizeBytes = item.sizeBytes,
                        uri = item.uri,
                        parentFolder = folderPath?.takeIf { it.isNotBlank() },
                        workspaceId = workspaceId,
                        onProgress = { p ->
                            val next = p.coerceIn(2, 99)
                            if (next >= task.progress + 2 || next == 99) {
                                update(task.id) { it.copy(progress = next) }
                                publishStatus()
                            }
                        }
                    )
                    if (FileSnapshotStore.isEnabled() && VaultSession.isUnlocked) {
                        FileSnapshotStore.captureFromUri(
                            api = api,
                            session = session,
                            fileId = uploaded.id,
                            name = uploaded.name,
                            mime = uploaded.type.ifBlank { mimeTypeForName(item.name) },
                            uri = item.uri
                        )
                    }
                    removeSharedFile(item.uri)
                    update(task.id) { it.copy(progress = 100, state = UploadState.Done) }
                    completedTick++
                    lastCompletedAt = nowEpochMs()
                    publishStatus()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    update(task.id) {
                        it.copy(state = UploadState.Failed, error = friendlyTransferError(e))
                    }
                }
                delay(80)
            }
            keepUploadsAlive(
                active,
                if (active) "Backing up your library" else "Upload complete",
                progress,
                tasks.firstOrNull { it.state == UploadState.Running }?.name.orEmpty()
            )
            lastNotifyBucket = -1
            delay(5_000)
            tasks = tasks.filter { it.state == UploadState.Queued || it.state == UploadState.Running }
        }
        if (backup) {
            backupJob = job
            job.invokeOnCompletion { if (backupJob === job) backupJob = null }
        }
    }

    /** Stops the current backup queue; individual dashboard uploads keep running. */
    fun stopBackup(): Int {
        val stopped = tasks.count {
            it.backup && (it.state == UploadState.Queued || it.state == UploadState.Running)
        }
        backupJob?.cancel()
        backupJob = null
        if (stopped > 0) {
            tasks = tasks.map {
                if (it.backup && (it.state == UploadState.Queued || it.state == UploadState.Running)) {
                    it.copy(state = UploadState.Cancelled, error = "Backup stopped")
                } else it
            }
            lastNotifyBucket = -1
            keepUploadsAlive(false, "Backup stopped", 0, "")
        }
        return stopped
    }

    fun clearFinished() {
        tasks = tasks.filter { it.state == UploadState.Queued || it.state == UploadState.Running }
    }

    private fun publishStatus() {
        val activeTasks = tasks.filter { it.state == UploadState.Queued || it.state == UploadState.Running }
        if (activeTasks.isEmpty()) return
        val pct = progress
        val bucket = pct / 5
        if (bucket == lastNotifyBucket) return
        lastNotifyBucket = bucket
        val done = tasks.count { it.state == UploadState.Done }
        val current = activeTasks.firstOrNull { it.state == UploadState.Running } ?: activeTasks.first()
        keepUploadsAlive(
            true,
            "Backing up ${(done + 1).coerceAtMost(tasks.size)} of ${tasks.size}",
            pct,
            current.name
        )
    }

    private fun update(id: Long, transform: (UploadTask) -> UploadTask) {
        tasks = tasks.map { if (it.id == id) transform(it) else it }
    }
}

fun mimeTypeForName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "heic", "heif" -> "image/heic"
    "mp4" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    "m4a", "aac" -> "audio/mp4"
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/wav"
    "ogg" -> "audio/ogg"
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "zip" -> "application/zip"
    "txt", "md", "log" -> "text/plain"
    "json" -> "application/json"
    "csv" -> "text/csv"
    "svg" -> "image/svg+xml"
    else -> "application/octet-stream"
}

fun isMediaName(name: String): Boolean {
    val kind = name.substringAfterLast('.', "").lowercase()
    return kind in setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp",
        "mp4", "mov", "webm", "mkv", "3gp", "avi",
        "m4a", "aac", "mp3", "wav", "ogg", "flac"
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (value >= 10) "${value.toInt()} ${units[unit]}" else {
        val rounded = (value * 10).toInt() / 10.0
        "$rounded ${units[unit]}"
    }
}
