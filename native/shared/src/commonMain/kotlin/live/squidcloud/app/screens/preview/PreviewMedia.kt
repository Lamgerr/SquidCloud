package live.squidcloud.app.screens.preview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import live.squidcloud.app.data.MediaStream

/**
 * Platform video/audio playback. The common HUD owns every control and the
 * platform actual only translates commands into ExoPlayer (Android) or
 * AVPlayer (iOS), reporting state back through snapshot state. Android reads
 * the RES54 stream through a custom DataSource so seeking fetches only the
 * needed chunks.
 */
class VideoPlaybackState {
    var isPlaying by mutableStateOf(false)
        internal set
    var isBuffering by mutableStateOf(false)
        internal set
    var ready by mutableStateOf(false)
        internal set
    var ended by mutableStateOf(false)
        internal set
    var positionMs by mutableLongStateOf(0)
        internal set
    var durationMs by mutableLongStateOf(0)
        internal set
    var bufferedMs by mutableLongStateOf(0)
        internal set
    var videoWidth by mutableIntStateOf(0)
        internal set
    var videoHeight by mutableIntStateOf(0)
        internal set
    var speed by mutableFloatStateOf(1f)
        internal set
    var volume by mutableFloatStateOf(1f)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set

    internal var controller: VideoController? = null

    val hasVideo: Boolean get() = videoWidth > 0 && videoHeight > 0

    fun toggle() {
        when {
            ended -> { seekTo(0); play() }
            isPlaying -> pause()
            else -> play()
        }
    }

    fun play() { controller?.play() }
    fun pause() { controller?.pause() }
    fun seekTo(ms: Long) { controller?.seekTo(ms.coerceAtLeast(0)) }
    fun setSpeed(value: Float) {
        speed = value
        controller?.setSpeed(value)
    }
    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        controller?.setVolume(volume)
    }
    fun retry() {
        error = null
        controller?.retry()
    }
}

internal interface VideoController {
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setSpeed(value: Float)
    fun setVolume(value: Float)
    fun retry()
}

@Composable
expect fun PlatformVideo(
    path: String,
    stream: MediaStream? = null,
    mimeType: String? = null,
    state: VideoPlaybackState,
    modifier: Modifier
)

/** PDF page renderer state (page count is discovered from the document). */
class PdfPageState {
    var pageCount by mutableIntStateOf(0)
        internal set
    var loading by mutableStateOf(true)
        internal set
    var error by mutableStateOf<String?>(null)
        internal set
    var pageWidthPx by mutableIntStateOf(0)
        internal set
    var pageHeightPx by mutableIntStateOf(0)
        internal set
}

/** Renders a sandboxed HTML document (no JS, no network, no file access). */
@Composable
expect fun HtmlPreview(html: String, modifier: Modifier)

@Composable
expect fun PlatformPdfPage(
    path: String,
    pageIndex: Int,
    scale: Float,
    rotation: Int,
    retry: Int,
    state: PdfPageState,
    modifier: Modifier
)
