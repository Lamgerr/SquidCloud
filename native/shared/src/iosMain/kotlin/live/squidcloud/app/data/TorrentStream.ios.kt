package live.squidcloud.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual fun createTorrentSession(): TorrentSession = TorrentSession()

actual class TorrentSession internal constructor() {
    private val _state = MutableStateFlow(
        TorrentState(error = "Torrent streaming is available in the Android app.")
    )
    actual val state: StateFlow<TorrentState> = _state.asStateFlow()

    actual suspend fun start(source: TorrentSource) = Unit
    actual fun select(index: Int) = Unit
    actual fun streamUrl(index: Int): String? = null
    actual fun localPath(index: Int): String? = null
    actual fun close() = Unit
}
