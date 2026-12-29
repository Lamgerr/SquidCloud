package live.squidcloud.app.data

import kotlinx.coroutines.flow.StateFlow

/** A torrent opened from a magnet URI or a .torrent payload. */
sealed interface TorrentSource {
    data class Magnet(val uri: String) : TorrentSource
    data class TorrentFile(val name: String, val bytes: ByteArray) : TorrentSource
}

data class TorrentFileEntry(
    val index: Int,
    val name: String,
    val sizeBytes: Long,
    val mime: String
) {
    val playable: Boolean
        get() = mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/")
}

data class TorrentState(
    val title: String = "",
    val files: List<TorrentFileEntry> = emptyList(),
    val metadataReady: Boolean = false,
    val progress: Float = 0f,
    val downloadRate: Long = 0L,
    val peers: Int = 0,
    val selectedIndex: Int = -1,
    val selectedProgress: Float = 0f,
    val selectedReady: Boolean = false,
    val error: String? = null
)

/**
 * Platform torrent engine. Android backs this with libtorrent4j and a loopback
 * HTTP server so ExoPlayer can range-stream the selected file while pieces
 * arrive; other platforms report an unsupported error.
 */
expect class TorrentSession {
    val state: StateFlow<TorrentState>
    suspend fun start(source: TorrentSource)
    fun select(index: Int)
    fun streamUrl(index: Int): String?
    fun localPath(index: Int): String?
    fun close()
}

expect fun createTorrentSession(): TorrentSession
