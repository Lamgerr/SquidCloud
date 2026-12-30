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
class MediaTrackOption(
    val id: String,
    val label: String,
    val language: String? = null,
    val selected: Boolean = false
)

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
    var audioTracks by mutableStateOf<List<MediaTrackOption>>(emptyList())
        internal set
    var subtitleTracks by mutableStateOf<List<MediaTrackOption>>(emptyList())
        internal set
    var selectedAudioId by mutableStateOf<String?>(null)
        internal set
    var selectedSubtitleId by mutableStateOf<String?>(null)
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
    fun selectAudio(id: String) {
        selectedAudioId = id
        controller?.selectAudio(id)
    }
    fun selectSubtitle(id: String?) {
        selectedSubtitleId = id
        controller?.selectSubtitle(id)
    }
}

internal interface VideoController {
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setSpeed(value: Float)
    fun setVolume(value: Float)
    fun retry()
    fun selectAudio(id: String)
    fun selectSubtitle(id: String?)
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

/**
 * Renders an HTML document inside a platform web surface. Full documents keep
 * their own <head>/<style>/<script>; fragments get the dark preview shell.
 * Relative URLs resolve against [baseUrl] when one is supplied.
 */
@Composable
expect fun HtmlPreview(html: String, modifier: Modifier, baseUrl: String? = null)

/** Wraps fragments but leaves complete HTML documents intact. */
internal fun htmlDocumentForPreview(html: String): String {
    val trimmed = html.trimStart()
    val isDocument = trimmed.startsWith("<!doctype", ignoreCase = true) ||
        trimmed.startsWith("<html", ignoreCase = true)
    if (isDocument) {
        val viewport = """<meta name="viewport" content="width=device-width,initial-scale=1">"""
        return if (trimmed.contains("name=\"viewport\"", ignoreCase = true)) trimmed
        else {
            val head = Regex("(?i)<head[^>]*>").find(trimmed)
            if (head != null) {
                val at = head.range.last + 1
                trimmed.substring(0, at) + viewport + trimmed.substring(at)
            } else viewport + trimmed
        }
    }
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
    <style>
    :root{color-scheme:dark}
    html,body{margin:0;background:#0B0C0A;color:#E3E3DD}
    body{padding:20px 18px 96px;font:15px/1.62 -apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;word-wrap:break-word}
    h1,h2,h3,h4{line-height:1.2;margin:1.3em 0 .5em;color:#fff}
    h1{font-size:28px}h2{font-size:23px}h3{font-size:19px}h4{font-size:16px}
    p,ul,ol,blockquote{margin:0 0 .9em}
    a{color:#9CC5A1}
    img{max-width:100%;height:auto;border-radius:10px}
    pre,code{font-family:ui-monospace,Menlo,monospace}
    pre{background:#141513;border:1px solid #23251F;border-radius:12px;padding:14px;overflow:auto;font-size:13px}
    code{background:#141513;border-radius:5px;padding:1px 5px;font-size:.92em}
    pre code{background:none;padding:0}
    blockquote{border-left:2px solid #3B4038;padding-left:14px;color:#A8AA9F}
    table{border-collapse:collapse;width:100%;font-size:13px}
    th,td{border:1px solid #2A2D28;padding:7px 9px;text-align:left}
    hr{border:0;border-top:1px solid #2A2D28;margin:20px 0}
    </style></head><body>$html</body></html>"""
}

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
