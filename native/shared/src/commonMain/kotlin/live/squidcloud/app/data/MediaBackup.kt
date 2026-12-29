package live.squidcloud.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Auto media backup shared by the dashboard and the Media tab.
 *
 * Each pass is deliberately small: a 400-photo library used to enqueue every
 * file at once, read each one into memory and hammer the UI with progress.
 * The queue is sequential, so the whole pending set can be handed over at
 * once without reading multiple large media files into memory.
 */
object MediaBackup {
    const val FOLDER = "Media Backup"
    const val MAX_FILE_BYTES = 150L * 1024 * 1024

    suspend fun folderPath(api: SquidApi, session: AuthSession, workspaceId: String?): String {
        val folders = api.listAllFolders(session, workspaceId)
        val existing = folders.firstOrNull {
            it.name.equals(FOLDER, true) || it.path.equals(FOLDER, true)
        }
        return existing?.path?.ifBlank { existing.name }
            ?: api.createFolder(session, FOLDER, null, workspaceId).let { it.path.ifBlank { it.name } }
    }

    suspend fun cloudFiles(api: SquidApi, session: AuthSession, workspaceId: String?): List<FileItem> =
        api.listFiles(session, FOLDER, workspaceId).filter { !it.isFolder }

    suspend fun pendingItems(
        api: SquidApi,
        session: AuthSession,
        workspaceId: String?
    ): List<SharedFileInfo> {
        val local = withContext(Dispatchers.Default) { localMediaFiles() }
        if (local.isEmpty()) return emptyList()
        val cloud = cloudFiles(api, session, workspaceId)
        val cloudKeys = cloud.mapTo(mutableSetOf()) { "${it.name}\u0000${it.sizeBytes}" }
        return local.filter { item ->
            item.sizeBytes in 1..MAX_FILE_BYTES &&
                "${item.name}\u0000${item.sizeBytes}" !in cloudKeys
        }
    }

    suspend fun enqueuePending(
        api: SquidApi,
        session: AuthSession,
        workspaceId: String?
    ): Int {
        val pending = pendingItems(api, session, workspaceId)
        if (pending.isEmpty()) return 0
        val path = folderPath(api, session, workspaceId)
        UploadManager.enqueue(api, session, workspaceId, path, pending, backup = true)
        return pending.size
    }
}
