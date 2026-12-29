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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import live.squidcloud.app.data.AndroidHost
import live.squidcloud.app.data.MediaStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@Composable
actual fun PlatformVideo(
    path: String,
    stream: MediaStream?,
    mimeType: String?,
    state: VideoPlaybackState,
    modifier: Modifier
) {
    val context = LocalContext.current
    val player = remember(path, stream) {
        val builder = ExoPlayer.Builder(context)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(4_000, 20_000, 1_000, 2_000)
                    .build()
            )
        val mediaItem: MediaItem
        if (stream != null) {
            val uri = Uri.parse("res54://media/${stream.hashCode()}")
            builder.setMediaSourceFactory(
                DefaultMediaSourceFactory(object : DataSource.Factory {
                    override fun createDataSource(): DataSource = Res54DataSource(stream, uri)
                })
            )
            val item = MediaItem.Builder().setUri(uri)
            if (!mimeType.isNullOrBlank()) item.setMimeType(mimeType)
            mediaItem = item.build()
        } else {
            val localOrHttp = if (path.startsWith("http://") || path.startsWith("https://")) {
                Uri.parse(path)
            } else {
                Uri.fromFile(File(path))
            }
            mediaItem = MediaItem.fromUri(localOrHttp)
        }
        builder.build().apply {
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = false
        }
    }

    DisposableEffect(player) {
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

/**
 * ExoPlayer DataSource over the decrypted RES54 stream. Reads are blocking on
 * ExoPlayer's loading thread; each read only touches the covering chunks.
 */
private class Res54DataSource(
    private val stream: MediaStream,
    private val uri: Uri
) : BaseDataSource(false) {
    private var position = 0L
    private var remaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        position = dataSpec.position.coerceAtLeast(0)
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            (stream.length - position).coerceAtLeast(0)
        } else {
            dataSpec.length.coerceAtMost((stream.length - position).coerceAtLeast(0))
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return C.RESULT_END_OF_INPUT
        val ask = minOf(length.toLong(), remaining).toInt()
        val bytes = try {
            runBlocking(kotlinx.coroutines.Dispatchers.IO) { stream.read(position, ask) }
        } catch (e: Exception) {
            throw IOException(e.message ?: "Could not read this video", e)
        }
        if (bytes == null || bytes.isEmpty()) return C.RESULT_END_OF_INPUT
        bytes.copyInto(buffer, offset)
        position += bytes.size
        remaining -= bytes.size
        bytesTransferred(bytes.size)
        return bytes.size
    }

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    override fun getUri(): Uri = uri
}

@Composable
actual fun HtmlPreview(html: String, modifier: Modifier, baseUrl: String?) {
    val document = remember(html) { htmlDocumentForPreview(html) }
    val origin = baseUrl?.takeIf { it.isNotBlank() } ?: "https://squidcloud.vercel.app/"
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.rgb(11, 12, 10))
                // HTML files are documents, not escaped text. Keep file/content
                // access off, but allow the CSS, images and scripts a real page
                // needs. Scripts stay inside this WebView's origin.
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.loadsImagesAutomatically = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.setSupportZoom(true)
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                isVerticalScrollBarEnabled = true
                webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): Boolean = false
                }
                loadDataWithBaseURL(origin, document, "text/html", "UTF-8", null)
                tag = html
            }
        },
        modifier = modifier,
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(origin, document, "text/html", "UTF-8", null)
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
