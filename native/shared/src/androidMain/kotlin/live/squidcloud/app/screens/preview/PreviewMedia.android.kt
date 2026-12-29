package live.squidcloud.app.screens.preview

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import live.squidcloud.app.data.AndroidHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
actual fun PlatformVideo(path: String, state: VideoPlaybackState, modifier: Modifier) {
    val context = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            prepare()
            playWhenReady = false
        }
    }

    DisposableEffect(player, path) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.isPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                state.isBuffering = playbackState == Player.STATE_BUFFERING
                state.ready = playbackState == Player.STATE_READY
                if (playbackState == Player.STATE_ENDED) {
                    state.ended = true
                    state.isPlaying = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                state.error = error.message ?: "This video could not be played."
                state.isBuffering = false
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                state.videoWidth = videoSize.width
                state.videoHeight = videoSize.height
            }
        }
        player.addListener(listener)
        state.controller = object : VideoController {
            override fun play() {
                state.ended = false
                player.play()
            }
            override fun pause() = player.pause()
            override fun seekTo(ms: Long) {
                state.ended = false
                player.seekTo(ms)
            }
            override fun setSpeed(value: Float) = player.setPlaybackSpeed(value)
            override fun setVolume(value: Float) { player.volume = value }
            override fun retry() {
                state.error = null
                player.prepare()
            }
        }
        onDispose {
            state.controller = null
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        while (isActive) {
            state.positionMs = player.currentPosition.coerceAtLeast(0)
            state.durationMs = player.duration.coerceAtLeast(0)
            state.bufferedMs = player.bufferedPosition.coerceAtLeast(0)
            delay(250)
        }
    }

    // A playing video is the one place the screen must not sleep.
    DisposableEffect(player) {
        val window = AndroidHost.activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                this.player = player
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            }
        },
        modifier = modifier,
        update = { it.player = player }
    )
}

@Composable
actual fun HtmlPreview(html: String, modifier: Modifier) {
    val wrapped = remember(html) {
        """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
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
        </style></head><body>${html}</body></html>"""
    }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.rgb(11, 12, 10))
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.domStorageEnabled = false
                settings.loadsImagesAutomatically = true
                if (android.os.Build.VERSION.SDK_INT >= 26) settings.blockNetworkLoads = true
                isVerticalScrollBarEnabled = true
                loadDataWithBaseURL(null, wrapped, "text/html", "UTF-8", null)
                tag = html
            }
        },
        modifier = modifier,
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(null, wrapped, "text/html", "UTF-8", null)
            }
        }
    )
}

@Composable
actual fun PlatformPdfPage(
    path: String,
    pageIndex: Int,
    scale: Float,
    rotation: Int,
    retry: Int,
    state: PdfPageState,
    modifier: Modifier
) {
    var bitmap by remember(path) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(path, pageIndex, scale, rotation, retry) {
        state.loading = true
        state.error = null
        try {
            val result = withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) {
                            error("Page ${pageIndex + 1} is outside this document")
                        }
                        val page = renderer.openPage(pageIndex)
                        try {
                            val w = (page.width * scale).toInt().coerceIn(1, 8192)
                            val h = (page.height * scale).toInt().coerceIn(1, 8192)
                            val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            raw.eraseColor(android.graphics.Color.WHITE)
                            page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                            val rotated = if (rotation % 360 == 0) raw
                            else Bitmap.createBitmap(raw, 0, 0, w, h, matrix, true).also {
                                if (it !== raw) raw.recycle()
                            }
                            PdfRenderResult(renderer.pageCount, page.width, page.height, rotated.asImageBitmap())
                        } finally {
                            page.close()
                        }
                    }
                }
            }
            state.pageCount = result.pageCount
            state.pageWidthPx = result.width
            state.pageHeightPx = result.height
            bitmap = result.bitmap
        } catch (e: Exception) {
            state.error = e.message ?: "This PDF could not be opened."
        } finally {
            state.loading = false
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "PDF page ${pageIndex + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else {
            Box(Modifier.fillMaxSize().background(Color(0xFF101110)))
        }
    }
}

private data class PdfRenderResult(
    val pageCount: Int,
    val width: Int,
    val height: Int,
    val bitmap: androidx.compose.ui.graphics.ImageBitmap
)
