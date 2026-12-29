package live.squidcloud.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Auto media backup shared by the dashboard and the Media tab. The dashboard
 * run is what makes the toggle behave like a background library backup: once
 * the user opts in, every app open tops up the Media Backup folder without
 * visiting the Media screen.
 */
object MediaBackup {
    private const val FOLDER = "Media Backup"

    suspend fun enqueuePending(api: SquidApi, session: AuthSession, workspaceId: String?): Int {
        val local = withContext(Dispatchers.Default) { localMediaFiles() }
        if (local.isEmpty()) return 0
        val cloud = api.listAllFiles(session, workspaceId)
        val pending = local.filter { item ->
            item.sizeBytes > 0 && cloud.none { it.name == item.name && it.sizeBytes == item.sizeBytes }
        }
        if (pending.isEmpty()) return 0
        val folders = api.listAllFolders(session, workspaceId)
        val existing = folders.firstOrNull {
            it.name.equals(FOLDER, true) || it.path.equals(FOLDER, true)
        }
        val path = existing?.path?.ifBlank { existing.name }
            ?: api.createFolder(session, FOLDER, null, workspaceId).let { it.path.ifBlank { it.name } }
        UploadManager.enqueue(api, session, workspaceId, path, pending)
        return pending.size
    }
}
