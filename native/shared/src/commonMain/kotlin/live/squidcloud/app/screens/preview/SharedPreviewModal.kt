package live.squidcloud.app.screens.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.PublicShareDownload
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.TorrentSource
import live.squidcloud.app.data.deleteLocalFile
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.setImmersiveMode
import live.squidcloud.app.data.writeCacheFile
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.launchIfActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One file a share recipient is allowed to preview. */
internal data class SharedPreviewEntry(
    val file: FileItem,
    val key: String?
)

/**
 * The native SquidCloud viewer for public share links.
 *
 * It deliberately mirrors [PreviewModal]: the same header, pager, stage
 * vocabulary and chrome behaviour. The only difference is where the bytes come
 * from — a share download index instead of an authenticated file read.
 */
@Composable
internal fun SharedPreviewModal(
    api: SquidApi,
    shareId: String,
    password: String?,
    country: String?,
    entries: List<SharedPreviewEntry>,
    initialIndex: Int,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit,
    onToast: (String) -> Unit
) {
    if (entries.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val scope = rememberCoroutineScope()
    val start = initialIndex.coerceIn(0, entries.lastIndex)
    val pagerState = rememberPagerState(initialPage = start) { entries.size }
    val payloads = remember { mutableStateMapOf<String, PreviewPayload>() }
    val progress = remember { mutableStateMapOf<String, Float>() }
    val errors = remember { mutableStateMapOf<String, String>() }
    var fullscreen by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var chromePulse by remember { mutableStateOf(0) }
    var infoFile by remember { mutableStateOf<FileItem?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pagerEnabled by remember { mutableStateOf(true) }
    val current = entries.getOrNull(pagerState.currentPage) ?: entries[start]

    DisposableEffect(Unit) {
        onDispose {
            payloads.values.forEach {
                if (it is PreviewPayload.LocalPath) deleteLocalFile(it.path)
            }
            payloads.clear()
        }
    }
    LaunchedEffect(fullscreen) {
        setImmersiveMode(fullscreen)
        setScreenOrientationForPreview(fullscreen)
    }
    DisposableEffect(Unit) {
        onDispose {
            setImmersiveMode(false)
            setScreenOrientationForPreview(false)
        }
    }
    LaunchedEffect(chromeVisible, chromePulse, busy, infoFile, pagerState.currentPage) {
        if (!chromeVisible || busy || infoFile != null) return@LaunchedEffect
        delay(3200)
        chromeVisible = false
    }
    LaunchedEffect(pagerState.currentPage) {
        chromeVisible = true
        chromePulse++
        pagerEnabled = true
    }

    suspend fun load(entry: SharedPreviewEntry) {
        val file = entry.file
        if (payloads.containsKey(file.id)) return
        errors.remove(file.id)
        progress[file.id] = 0f
        val kind = previewKind(file)
        if (kind == PreviewKind.Archive || kind == PreviewKind.Generic) return
        try {
            val index = api.getShareDownloadIndex(
                shareId = shareId,
                fileId = file.id,
                password = password,
                country = country
            )
            val item: PublicShareDownload = index.copy(
                encryptionKey = entry.key?.takeIf { it.isNotBlank() } ?: index.encryptionKey
            )
            val bytes = api.downloadPublicShare(
                shareId = shareId,
                item = item,
                password = password,
                country = country,
                onProgress = { progress[file.id] = it }
            )
            payloads[file.id] = when (kind) {
                PreviewKind.Video, PreviewKind.Audio, PreviewKind.Pdf ->
                    PreviewPayload.LocalPath(writeCacheFile(file.name, bytes))
                else -> PreviewPayload.Bytes(bytes)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors[file.id] = e.message ?: "Could not open this file."
        }
    }

    LaunchedEffect(pagerState.currentPage, entries.getOrNull(pagerState.currentPage)?.file?.id) {
        val entry = entries.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        load(entry)
    }

    fun download(entry: SharedPreviewEntry) {
        if (busy) return
        val file = entry.file
        scope.launchIfActive {
            busy = true
            try {
                val index = api.getShareDownloadIndex(
                    shareId = shareId,
                    fileId = file.id,
                    password = password,
                    country = country
                )
                val item = index.copy(
                    encryptionKey = entry.key?.takeIf { it.isNotBlank() } ?: index.encryptionKey
                )
                val bytes = api.downloadPublicShare(
                    shareId = shareId,
                    item = item,
                    password = password,
                    country = country,
                    onProgress = { progress[file.id] = it }
                )
                val saved = saveToDownloads(
                    file.name,
                    file.type.ifBlank { item.fileType }.ifBlank { "application/octet-stream" },
                    bytes
                )
                onToast(if (saved != null) "Saved to Downloads" else "Downloaded")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onToast(e.message ?: "Download failed")
            } finally {
                busy = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF070807))
            .pointerInput(current.file.id) {
                if (previewKind(current.file) == PreviewKind.Image) return@pointerInput
                detectTapGestures {
                    chromeVisible = !chromeVisible
                    chromePulse++
                }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = pagerEnabled
        ) { page ->
            val entry = entries[page]
            val file = entry.file
            val kind = previewKind(file)
            val payload = payloads[file.id]
            val error = errors[file.id]
            Box(Modifier.fillMaxSize()) {
                when {
                    error != null -> PreviewError(
                        message = error,
                        file = file,
                        font = font,
                        reduced = reduced,
                        onRetry = {
                            errors.remove(file.id)
                            payloads.remove(file.id)
                            scope.launchIfActive { load(entry) }
                        }
                    )
                    kind == PreviewKind.Archive || kind == PreviewKind.Generic -> GenericStage(
                        file = file,
                        font = font,
                        reduced = reduced
                    )
                    payload == null -> PreviewLoading(
                        kind = kind,
                        progress = progress[file.id] ?: 0f,
                        font = font,
                        reduced = reduced
                    )
                    payload is PreviewPayload.Bytes && kind == PreviewKind.Image -> ZoomableImage(
                        bytes = payload.bytes,
                        file = file,
                        reduced = reduced,
                        onZoomChanged = { zoomed -> pagerEnabled = !zoomed },
                        onToggleChrome = {
                            chromeVisible = !chromeVisible
                            chromePulse++
                        }
                    )
                    payload is PreviewPayload.Bytes && kind == PreviewKind.Text -> TextStage(
                        bytes = payload.bytes,
                        file = file,
                        font = font,
                        reduced = reduced
                    )
                    payload is PreviewPayload.Bytes && kind == PreviewKind.Office -> OfficeStage(
                        bytes = payload.bytes,
                        file = file,
                        font = font,
                        reduced = reduced
                    )
                    payload is PreviewPayload.Bytes && kind == PreviewKind.Model3D -> ModelStage(
                        bytes = payload.bytes,
                        file = file,
                        font = font
                    )
                    payload is PreviewPayload.Bytes && kind == PreviewKind.Torrent -> TorrentStage(
                        source = TorrentSource.TorrentFile(file.name, payload.bytes),
                        file = file,
                        font = font,
                        reduced = reduced,
                        onToast = onToast
                    )
                    payload is PreviewPayload.LocalPath && (kind == PreviewKind.Video || kind == PreviewKind.Audio) ->
                        VideoStage(
                            file = file,
                            path = payload.path,
                            audioOnly = kind == PreviewKind.Audio,
                            font = font,
                            reduced = reduced,
                            onToggleFullscreen = {
                                fullscreen = !fullscreen
                                chromeVisible = true
                                chromePulse++
                            }
                        )
                    payload is PreviewPayload.LocalPath && kind == PreviewKind.Pdf -> PdfStage(
                        path = payload.path,
                        file = file,
                        font = font,
                        reduced = reduced,
                        fullscreen = fullscreen
                    )
                    else -> GenericStage(file = file, font = font, reduced = reduced)
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { -it / 2 }
        ) {
            Box(Modifier.statusBarsPadding()) {
                PreviewHeader(
                    current = current.file,
                    index = pagerState.currentPage,
                    count = entries.size,
                    busy = if (busy) "download" else null,
                    font = font,
                    reduced = reduced,
                    fullscreen = fullscreen,
                    onClose = onClose,
                    onToggleFullscreen = {
                        fullscreen = !fullscreen
                        chromeVisible = true
                        chromePulse++
                    },
                    onInfo = {
                        infoFile = current.file
                        chromeVisible = true
                        chromePulse++
                    },
                    onShare = null,
                    onDownload = {
                        download(current)
                        chromeVisible = true
                        chromePulse++
                    }
                )
            }
        }

        infoFile?.let { file ->
            PreviewInfoSheet(
                file = file,
                font = font,
                reduced = reduced,
                onDismiss = { infoFile = null }
            )
        }
    }
}

/**
 * Fullscreen video is the one place where a phone held upright wastes half the
 * picture. The platform helper is a no-op on iOS until its host opts in.
 */
private fun setScreenOrientationForPreview(landscape: Boolean) {
    live.squidcloud.app.data.setPreviewOrientation(landscape)
}
