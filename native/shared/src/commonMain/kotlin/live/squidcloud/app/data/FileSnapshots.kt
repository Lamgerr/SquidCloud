package live.squidcloud.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A thumbnail sealed with the user's vault key. The server stores only this
 * envelope; there is no server path that can turn it back into pixels.
 */
data class FileSnapshotRecord(
    val fileId: String,
    val ciphertext: String,
    val iv: String,
    val salt: String
)

object FileSnapshotStore {
    var enabled by mutableStateOf(false)
        private set
    private val previews = mutableStateMapOf<String, ByteArray>()
    private var loadedFor: String? = null

    fun isEnabled(): Boolean = enabled
    fun applyEnabled(value: Boolean) {
        enabled = value
        if (!value) previews.clear()
    }
    fun bytesFor(fileId: String): ByteArray? = previews[fileId]
    fun has(fileId: String): Boolean = previews.containsKey(fileId)

    fun clear() {
        previews.clear()
        loadedFor = null
    }

    /** Loads and opens every thumbnail for this vault in one pass. */
    suspend fun load(api: SquidApi, session: AuthSession) {
        if (!VaultSession.isUnlocked) return
        if (loadedFor == session.userId) return
        enabled = runCatching { api.getFileSnapshotSetting(session) }.getOrDefault(false)
        if (!enabled) return
        val key = VaultSession.vaultKeyCopy() ?: return
        try {
            val records = runCatching { api.listFileSnapshots(session) }.getOrDefault(emptyList())
            val opened = withContext(Dispatchers.Default) {
                records.mapNotNull { record ->
                    val salt = base64UrlDecode(record.salt)
                    val iv = base64UrlDecode(record.iv)
                    val bytes = base64UrlDecode(record.ciphertext)
                    val plain = AesGcm.decrypt(key, iv, bytes, snapshotAad(session.userId, record.fileId, salt))
                    plain?.let { record.fileId to it }
                }
            }
            previews.clear()
            previews.putAll(opened)
            loadedFor = session.userId
        } finally {
            key.fill(0)
        }
    }

    /**
     * Captures, encrypts and stores a thumbnail. Called after a successful
     * upload and on first preview of an eligible existing file.
     */
    suspend fun capture(
        api: SquidApi,
        session: AuthSession,
        fileId: String,
        name: String,
        mime: String,
        bytes: ByteArray,
        force: Boolean = false
    ): Boolean {
        if (!VaultSession.isUnlocked) return false
        if (!force && !enabled) return false
        if (!force && previews.containsKey(fileId)) return true
        val thumb = captureFileSnapshot(name, mime, bytes) ?: return false
        return persist(api, session, fileId, thumb)
    }

    suspend fun captureFromUri(
        api: SquidApi,
        session: AuthSession,
        fileId: String,
        name: String,
        mime: String,
        uri: String,
        force: Boolean = false
    ): Boolean {
        if (!VaultSession.isUnlocked) return false
        if (!force && !enabled) return false
        if (!force && previews.containsKey(fileId)) return true
        val thumb = captureFileSnapshotFromUri(name, mime, uri) ?: return false
        return persist(api, session, fileId, thumb)
    }

    private suspend fun persist(api: SquidApi, session: AuthSession, fileId: String, thumb: ByteArray): Boolean {
        val key = VaultSession.vaultKeyCopy() ?: return false
        return try {
            val salt = randomBytes(16)
            val iv = randomBytes(12)
            val cipher = AesGcm.encrypt(key, iv, thumb, snapshotAad(session.userId, fileId, salt))
            api.putFileSnapshot(
                session = session,
                fileId = fileId,
                ciphertext = base64Encode(cipher),
                iv = base64Encode(iv),
                salt = base64Encode(salt)
            )
            previews[fileId] = thumb
            true
        } catch (e: Exception) {
            false
        } finally {
            key.fill(0)
        }
    }

    suspend fun remove(api: SquidApi, session: AuthSession, fileId: String) {
        previews.remove(fileId)
        runCatching { api.deleteFileSnapshot(session, fileId) }
    }
}

internal fun snapshotAad(userId: String, fileId: String, salt: ByteArray): ByteArray =
    "sq-snapshot-v1|$userId|$fileId|${base64Encode(salt)}".encodeToByteArray()

/**
 * Platform thumbnail capture. Returns a small JPEG, never the original.
 * Formats a viewer can render as a still frame are supported; everything
 * else returns null and keeps its file-type icon.
 */
expect suspend fun captureFileSnapshot(name: String, mime: String, bytes: ByteArray): ByteArray?

expect suspend fun captureFileSnapshotFromUri(name: String, mime: String, uri: String): ByteArray?
