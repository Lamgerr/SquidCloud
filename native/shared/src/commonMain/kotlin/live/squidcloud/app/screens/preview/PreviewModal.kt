package live.squidcloud.app.screens.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.InfoIcon
import live.squidcloud.app.components.icons.MaximizeIcon
import live.squidcloud.app.components.icons.MinimizeIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.PlatformBackHandler
import live.squidcloud.app.data.PlatformImage
import live.squidcloud.app.data.Res54
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.TorrentSource
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.deleteLocalFile
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.base64Encode
import live.squidcloud.app.data.setImmersiveMode
import live.squidcloud.app.data.setPreviewOrientation
import live.squidcloud.app.data.shareText
import live.squidcloud.app.screens.ShareSheet
import live.squidcloud.app.screens.ShareTarget
import live.squidcloud.app.data.extractOfficeText
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText
import live.squidcloud.app.screens.launchIfActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal sealed interface PreviewPayload {
    class Bytes(val bytes: ByteArray) : PreviewPayload
    class LocalPath(val path: String) : PreviewPayload
    class Stream(val stream: live.squidcloud.app.data.MediaStream) : PreviewPayload
}

/**
 * Full-screen file viewer shared by My Files, media and search.
 *
 * Layout: a pager of files, one always-on glass header, and per-kind stages
 * that own only their content. Video/audio is range-decrypted on demand, so
 * playback starts before the file is downloaded; PDFs still use the cache.
 */
@Composable
fun PreviewModal(
    api: SquidApi,
    session: AuthSession,
    items: List<FileItem>,
    initialIndex: Int,
    publicAppUrl: String,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit,
    onToast: (String) -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val scope = rememberCoroutineScope()
    val start = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = start) { items.size }
    val payloads = remember { mutableStateMapOf<String, PreviewPayload>() }
    DisposableEffect(Unit) {
        onDispose {
            payloads.values.forEach {
                when (it) {
                    is PreviewPayload.LocalPath -> deleteLocalFile(it.path)
                    is PreviewPayload.Stream -> it.stream.close()
                    else -> Unit
                }
            }
            payloads.clear()
        }
    }
    var fullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen) {
        setImmersiveMode(fullscreen)
        setPreviewOrientation(fullscreen)
    }
    DisposableEffect(Unit) {
        onDispose {
            setImmersiveMode(false)
            setPreviewOrientation(false)
        }
    }
    var pagerEnabled by remember { mutableStateOf(true) }
    var infoFile by remember { mutableStateOf<FileItem?>(null) }
    var shareTarget by remember { mutableStateOf<ShareTarget?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var chromeVisible by remember { mutableStateOf(true) }
    var chromePulse by remember { mutableIntStateOf(0) }
    val current = items.getOrNull(pagerState.currentPage) ?: items[start]

    LaunchedEffect(pagerState.currentPage) {
        pagerEnabled = true
        chromeVisible = true
        chromePulse++
    }
    LaunchedEffect(VaultSession.isUnlocked, current.id) {
        if (!VaultSession.isUnlocked && Res54.requiresVault(current)) {
            onToast("Vault locked")
            onClose()
        }
    }
    LaunchedEffect(chromeVisible, chromePulse, busy, infoFile, pagerState.currentPage) {
        if (!chromeVisible || busy != null || infoFile != null) return@LaunchedEffect
        delay(3200)
        chromeVisible = false
    }

    PlatformBackHandler(enabled = true) {
        when {
            infoFile != null -> infoFile = null
            fullscreen -> {
                fullscreen = false
                chromeVisible = true
                chromePulse++
            }
            else -> onClose()
        }
    }

    fun download(file: FileItem) {
        if (busy != null) return
        scope.launchIfActive {
            busy = "download"
            try {
                val bytes = api.cloudDownloadFile(session, file.id)
                val saved = saveToDownloads(file.name, file.type.ifBlank { "application/octet-stream" }, bytes)
                onToast(if (saved != null) "Saved to Downloads" else "Could not save this file")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onToast(e.message ?: "Download failed")
            } finally {
                busy = null
            }
        }
    }

    fun share(file: FileItem) {
        if (busy != null) return
        shareTarget = ShareTarget(
            id = file.id,
            name = file.name,
            type = file.type,
            sizeBytes = file.sizeBytes
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF070807))
            .pointerInput(current.id) {
                if (previewKind(current) == PreviewKind.Image) return@pointerInput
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
            val file = items[page]
            PreviewPage(
                api = api,
                session = session,
                file = file,
                active = pagerState.currentPage == page,
                payloads = payloads,
                font = font,
                reduced = reduced,
                fullscreen = fullscreen,
                onToggleFullscreen = {
                    fullscreen = !fullscreen
                    chromeVisible = true
                    chromePulse++
                },
                onZoomChanged = { zoomed -> pagerEnabled = !zoomed },
                onToggleChrome = {
                    chromeVisible = !chromeVisible
                    chromePulse++
                },
                onToast = onToast
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { -it / 2 }
        ) {
            PreviewHeader(
                current = current,
                index = pagerState.currentPage,
                count = items.size,
                busy = busy,
                font = font,
                reduced = reduced,
                fullscreen = fullscreen,
                onClose = onClose,
                onToggleFullscreen = {
                    fullscreen = !fullscreen
                    chromeVisible = true
                    chromePulse++
                },
                onInfo = { infoFile = current; chromeVisible = true; chromePulse++ },
                onShare = { share(current); chromeVisible = true; chromePulse++ },
                onDownload = { download(current); chromeVisible = true; chromePulse++ }
            )
        }

        infoFile?.let { file ->
            PreviewInfoSheet(
                file = file,
                font = font,
                reduced = reduced,
                onDismiss = { infoFile = null }
            )
        }

        shareTarget?.let { target ->
            ShareSheet(
                api = api,
                session = session,
                target = target,
                publicAppUrl = publicAppUrl,
                font = font,
                reduced = reduced,
                onDismiss = { shareTarget = null },
                onCreated = {
                    chromeVisible = true
                    chromePulse++
                    onToast("Share link ready")
                }
            )
        }
    }
}

@Composable
internal fun PreviewHeader(
    current: FileItem,
    index: Int,
    count: Int,
    busy: String?,
    font: FontFamily,
    reduced: Boolean,
    fullscreen: Boolean,
    onClose: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onInfo: () -> Unit,
    onShare: (() -> Unit)?,
    onDownload: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.45f), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PreviewGlassButton(description = "Close preview", size = 40.dp, onClick = onClose) {
            V6Icon(XIcon, Color.White, 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                current.name,
                style = authText(font, 14, bold = true),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${index + 1} of $count · ${formatBytes(current.sizeBytes)} · ${previewLabel(previewKind(current))}",
                style = authText(font, 11),
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PreviewGlassButton(
                description = if (fullscreen) "Exit full screen" else "Full screen",
                size = 38.dp,
                onClick = onToggleFullscreen
            ) {
                V6Icon(if (fullscreen) MinimizeIcon else MaximizeIcon, Color.White, 17.dp)
            }
            PreviewGlassButton(description = "File details", size = 38.dp, onClick = onInfo) {
                V6Icon(InfoIcon, Color.White, 17.dp)
            }
            if (onShare != null) {
                PreviewGlassButton(description = "Share link", size = 38.dp, onClick = onShare) {
                    V6Icon(Share2Icon, Color.White, 17.dp)
                }
            }
            PreviewGlassButton(description = "Download", size = 38.dp, onClick = onDownload) {
                if (busy == "download") {
                    SpokeSpinner(color = Color.White, reduced = reduced, size = 16.dp)
                } else {
                    V6Icon(DownloadIcon, Color.White, 17.dp)
                }
            }
        }
    }
}

@Composable
internal fun PreviewGlassButton(
    description: String,
    size: androidx.compose.ui.unit.Dp,
    enabled: Boolean = true,
    reduced: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(percent = 50))
            .clickable(enabled = enabled) {
                live.squidcloud.app.data.SquidHaptics.tap()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PreviewPage(
    api: SquidApi,
    session: AuthSession,
    file: FileItem,
    active: Boolean,
    payloads: MutableMap<String, PreviewPayload>,
    font: FontFamily,
    reduced: Boolean,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onToggleChrome: () -> Unit,
    onToast: (String) -> Unit
) {
    val kind = previewKind(file)
    var loading by remember(file.id) { mutableStateOf(false) }
    var progress by remember(file.id) { mutableFloatStateOf(0f) }
    var error by remember(file.id) { mutableStateOf<String?>(null) }
    var retry by remember(file.id) { mutableIntStateOf(0) }
    val payload = payloads[file.id]

    LaunchedEffect(active, file.id) {
        if (!active) {
            (payloads[file.id] as? PreviewPayload.Stream)?.stream?.close()
            payloads.remove(file.id)
        }
    }

    LaunchedEffect(file.id, active, retry) {
        if (!active || payloads.containsKey(file.id)) return@LaunchedEffect
        if (kind == PreviewKind.Archive || kind == PreviewKind.Generic) return@LaunchedEffect
        loading = true
        error = null
        progress = 0f
        try {
            when (kind) {
                PreviewKind.Image -> {
                    // The dashboard previews the first RES54 frames and falls
                    // back to the full file only when those cannot decode.
                    val bytes = try {
                        api.previewFile(session, file, 3) { p -> progress = p }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        progress = 0f
                        api.previewFile(session, file, null) { p -> progress = p }
                    }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.Bytes(bytes)
                    if (live.squidcloud.app.data.FileSnapshotStore.isEnabled()) {
                        live.squidcloud.app.data.FileSnapshotStore.capture(
                            api, session, file.id, file.name, file.type, bytes
                        )
                    }
                }
                PreviewKind.Text -> {
                    val bytes = try {
                        api.previewFile(session, file, 3) { p -> progress = p }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        progress = 0f
                        api.previewFile(session, file, null) { p -> progress = p }
                    }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.Bytes(bytes)
                }
                PreviewKind.Office, PreviewKind.Model3D, PreviewKind.Torrent -> {
                    val bytes = api.previewFile(session, file, null) { p -> progress = p }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.Bytes(bytes)
                }
                PreviewKind.Video, PreviewKind.Audio -> {
                    try {
                        val stream = api.openMediaStream(session, file)
                        currentCoroutineContext().ensureActive()
                        payloads[file.id] = PreviewPayload.Stream(stream)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Legacy seals and BYOK files cannot be range-decrypted.
                        // Fall back to the old cache path instead of failing.
                        progress = 0f
                        val path = api.downloadToCache(session, file.id, file.name) { p -> progress = p }
                        currentCoroutineContext().ensureActive()
                        payloads[file.id] = PreviewPayload.LocalPath(path)
                    }
                }
                PreviewKind.Pdf -> {
                    val path = api.downloadToCache(session, file.id, file.name) { p -> progress = p }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.LocalPath(path)
                    if (live.squidcloud.app.data.FileSnapshotStore.isEnabled()) {
                        live.squidcloud.app.data.readLocalFileBytes(path)?.let { pdfBytes ->
                            live.squidcloud.app.data.FileSnapshotStore.capture(
                                api, session, file.id, file.name, file.type, pdfBytes
                            )
                        }
                    }
                }
                else -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not load this file."
        } finally {
            loading = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            !active && payload == null && kind != PreviewKind.Archive && kind != PreviewKind.Generic ->
                InactiveStage(file = file, font = font)
            loading -> PreviewLoading(kind, progress, font, reduced)
            error != null -> PreviewError(
                message = error!!,
                file = file,
                font = font,
                reduced = reduced,
                onRetry = { error = null; retry++ }
            )
            payload is PreviewPayload.Bytes && kind == PreviewKind.Image -> ZoomableImage(
                bytes = payload.bytes,
                file = file,
                reduced = reduced,
                onZoomChanged = onZoomChanged,
                onToggleChrome = onToggleChrome
            )
            payload is PreviewPayload.Bytes && kind == PreviewKind.Text -> {
                val ext = file.name.substringAfterLast('.', "").lowercase()
                val editable = ext in setOf("md", "markdown", "html", "htm")
                TextStage(
                    bytes = payload.bytes,
                    file = file,
                    font = font,
                    reduced = reduced,
                    onSave = if (!editable) null else { updated ->
                        try {
                            val saved = api.replaceFileContent(session, file, updated.encodeToByteArray())
                            payloads[file.id] = PreviewPayload.Bytes(updated.encodeToByteArray())
                            live.squidcloud.app.data.SquidHaptics.success()
                            onToast("Saved · ${formatBytes(saved.sizeBytes)}")
                            null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            live.squidcloud.app.data.SquidHaptics.error()
                            e.message ?: "Could not save this file"
                        }
                    }
                )
            }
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
            payload is PreviewPayload.Stream && (kind == PreviewKind.Video || kind == PreviewKind.Audio) ->
                VideoStage(
                    file = file,
                    path = "",
                    stream = payload.stream,
                    audioOnly = kind == PreviewKind.Audio,
                    font = font,
                    reduced = reduced,
                    onToggleFullscreen = onToggleFullscreen
                )
            payload is PreviewPayload.LocalPath && (kind == PreviewKind.Video || kind == PreviewKind.Audio) ->
                VideoStage(
                    file = file,
                    path = payload.path,
                    audioOnly = kind == PreviewKind.Audio,
                    font = font,
                    reduced = reduced,
                    onToggleFullscreen = onToggleFullscreen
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

@Composable
internal fun PreviewLoading(kind: PreviewKind, progress: Float, font: FontFamily, reduced: Boolean) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SpokeSpinner(color = Color.White.copy(alpha = 0.9f), reduced = reduced, size = 34.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            when (kind) {
                PreviewKind.Video -> "Preparing video…"
                PreviewKind.Audio -> "Preparing audio…"
                PreviewKind.Pdf -> "Preparing document…"
                PreviewKind.Image -> "Loading image…"
                PreviewKind.Text -> "Loading text…"
                PreviewKind.Torrent -> "Opening torrent…"
                else -> "Loading…"
            },
            style = authText(font, 13),
            color = Color.White.copy(alpha = 0.65f)
        )
        if (progress > 0f && progress < 1f) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .width(180.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(V6Color.Sage)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "${(progress * 100).toInt()}%",
                style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                color = Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
internal fun PreviewError(
    message: String,
    file: FileItem,
    font: FontFamily,
    reduced: Boolean,
    onRetry: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        PebbleFileIcon(file.name, 46.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            "Preview unavailable",
            style = authText(font, 17, bold = true),
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = authText(font, 13),
            color = Color.White.copy(alpha = 0.58f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "You can still download it from the header.",
            style = authText(font, 11),
            color = Color.White.copy(alpha = 0.38f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        PreviewPill(label = "Try again", primary = true, onClick = onRetry)
    }
}

@Composable
private fun InactiveStage(file: FileItem, font: FontFamily) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            PebbleFileIcon(file.name, 48.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            file.name,
            style = authText(font, 14, bold = true),
            color = Color.White.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Swipe to load this file",
            style = authText(font, 11),
            color = Color.White.copy(alpha = 0.42f)
        )
    }
}

@Composable
internal fun PreviewPill(label: String, primary: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (primary) V6Color.Sage else Color.White.copy(alpha = 0.10f))
            .border(0.5.dp, if (primary) V6Color.Sage else Color.White.copy(alpha = 0.18f), RoundedCornerShape(99.dp))
            .clickable { onClick() }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = authText(FontFamily.Default, 13, bold = true),
            color = if (primary) V6Color.CtaInk else Color.White
        )
    }
}

@Composable
internal fun GenericStage(file: FileItem, font: FontFamily, reduced: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(30.dp)),
            contentAlignment = Alignment.Center
        ) {
            PebbleFileIcon(file.name, 54.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            file.name,
            style = authText(font, 16, bold = true),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "${formatBytes(file.sizeBytes)} · ${file.type.ifBlank { "unknown type" }}",
            style = authText(font, 12).copy(fontFamily = FontFamily.Monospace),
            color = Color.White.copy(alpha = 0.5f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "This format can’t be previewed on your phone. Download it to open it in another app.",
            style = authText(font, 13),
            color = Color.White.copy(alpha = 0.62f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun ZoomableImage(
    bytes: ByteArray,
    file: FileItem,
    reduced: Boolean,
    onZoomChanged: (Boolean) -> Unit,
    onToggleChrome: () -> Unit = {}
) {
    var scale by remember(bytes) { mutableFloatStateOf(1f) }
    var offset by remember(bytes) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }

    fun clamp() {
        val maxX = (size.width * (scale - 1f)) / 2f
        val maxY = (size.height * (scale - 1f)) / 2f
        offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    DisposableEffect(Unit) { onDispose { onZoomChanged(false) } }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(bytes) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 6f)
                    if (next != scale) {
                        scale = next
                        offset += pan
                        clamp()
                        onZoomChanged(scale > 1.01f)
                    } else if (scale > 1.01f) {
                        offset += pan
                        clamp()
                    }
                }
            }
            .pointerInput(bytes) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = { tap ->
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            val target = 2.5f
                            val center = Offset(size.width / 2f, size.height / 2f)
                            scale = target
                            offset = (tap - center) * (1f - target)
                            clamp()
                            onZoomChanged(true)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        PlatformImage(
            bytes = bytes,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            contentScale = ContentScale.Fit
        )
        if (scale > 1.01f) {
            Text(
                "${(scale * 100).toInt()}%",
                style = authText(FontFamily.Monospace, 11),
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
internal fun OfficeStage(bytes: ByteArray, file: FileItem, font: FontFamily, reduced: Boolean) {
    val scope = rememberCoroutineScope()
    var text by remember(file.id) { mutableStateOf<String?>(null) }
    var loading by remember(file.id) { mutableStateOf(true) }
    LaunchedEffect(file.id) {
        text = extractOfficeText(bytes, file.name)
        loading = false
    }
    when {
        loading -> PreviewLoading(PreviewKind.Office, 0f, font, reduced)
        text == null -> TextStage(
            bytes = "Preview unavailable for this document. Use Download to open it in its native app.".encodeToByteArray(),
            file = file, font = font, reduced = reduced
        )
        else -> TextStage(bytes = text!!.encodeToByteArray(), file = file, font = font, reduced = reduced)
    }
}

@Composable
internal fun TextStage(
    bytes: ByteArray,
    file: FileItem,
    font: FontFamily,
    reduced: Boolean,
    onSave: (suspend (String) -> String?)? = null
) {
    val source = remember(bytes) { bytes.decodeToString().take(2_000_000) }
    var text by remember(source) { mutableStateOf(source) }
    var savedText by remember(source) { mutableStateOf(source) }
    var mode by remember(file.id) { mutableStateOf("preview") }
    var saving by remember(file.id) { mutableStateOf(false) }
    var saveError by remember(file.id) { mutableStateOf<String?>(null) }
    var textScale by remember(source) { mutableFloatStateOf(1f) }
    val scope = rememberCoroutineScope()
    val ext = file.name.substringAfterLast('.', "").lowercase()
    val markdown = ext == "md" || ext == "markdown"
    val html = ext == "html" || ext == "htm"
    val editable = onSave != null
    val dirty = text != savedText

    fun save() {
        if (saving || onSave == null) return
        saving = true
        saveError = null
        scope.launchIfActive {
            try {
                val error = onSave(text)
                if (error == null) {
                    savedText = text
                } else {
                    saveError = error
                }
            } finally {
                saving = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when {
            editable && mode == "edit" -> BasicTextField(
                value = text,
                onValueChange = { text = it; saveError = null },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 18.dp, top = 78.dp, bottom = 100.dp),
                textStyle = authText(font, 13).copy(
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 20.sp,
                    color = Color(0xFFE3E3DD)
                ),
                cursorBrush = SolidColor(V6Color.Sage)
            )
            markdown -> MarkdownPreview(
                markdown = text,
                font = font,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 78.dp, bottom = 96.dp)
            )
            html -> HtmlPreview(
                html = text,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 76.dp, bottom = 92.dp)
            )
            else -> SelectionContainer {
                Box(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 78.dp, bottom = 96.dp)
                ) {
                    Text(
                        text,
                        style = authText(font, (13f * textScale).toInt()).copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = (19f * textScale).sp
                        ),
                        color = Color(0xFFE3E3DD)
                    )
                }
            }
        }

        if (editable) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                saveError?.let {
                    Text(
                        it,
                        style = authText(font, 11),
                        color = Color(0xFFFF8B7A),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xF2141513))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SegmentPill("Preview", mode == "preview") { mode = "preview" }
                    SegmentPill("Edit", mode == "edit") { mode = "edit" }
                    Spacer(Modifier.weight(1f))
                    if (dirty || saving) {
                        Box(
                            Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(V6Color.Sage)
                                .clickable(enabled = !saving) { save() }
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (saving) {
                                SpokeSpinner(color = V6Color.CtaInk, reduced = reduced, size = 15.dp)
                            } else {
                                Text("Save", style = authText(font, 12, bold = true), color = V6Color.CtaInk)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xE6151614))
                    .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextToolButton("A−") { textScale = (textScale - 0.1f).coerceAtLeast(0.7f) }
                Text(
                    "${(textScale * 100).toInt()}%",
                    style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                TextToolButton("A+") { textScale = (textScale + 0.1f).coerceAtMost(2f) }
            }
        }
    }
}

@Composable
private fun SegmentPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = authText(FontFamily.Default, 12, bold = selected),
            color = if (selected) Color.White else Color.White.copy(alpha = 0.55f)
        )
    }
}

@Composable
private fun MarkdownPreview(markdown: String, font: FontFamily, modifier: Modifier = Modifier) {
    val document = remember(markdown) { markdownDocument(markdown) }
    HtmlPreview(html = document, modifier = modifier)
}

/**
 * GitHub-flavoured Markdown with KaTeX math. marked handles tables, task
 * lists, footnotes and GFM line breaks; KaTeX auto-render handles $…$ and
 * $$…$$. The Markdown is base64-packed so </script> inside a fenced block
 * cannot terminate the host script.
 */
private fun markdownDocument(markdown: String): String {
    val packed = base64Encode(markdown.encodeToByteArray())
    return """<!doctype html>
<html><head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/github-markdown-css@5.7.0/github-markdown-dark.min.css">
<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/katex@0.16.11/dist/katex.min.css">
<style>
html,body{margin:0;background:#0B0C0A;color:#E3E3DD}
body{padding:22px 18px 104px}
.markdown-body{box-sizing:border-box;min-width:0;max-width:100%;background:transparent;color:#E3E3DD;
  font:15px/1.65 -apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif}
.markdown-body h1,.markdown-body h2{border-bottom-color:#2A2D28}
.markdown-body a{color:#9CC5A1}
.markdown-body code,.markdown-body pre{background:#141513}
.markdown-body pre{border:1px solid #23251F;border-radius:12px}
.markdown-body blockquote{color:#A8AA9F;border-left-color:#3B4038}
.markdown-body table tr{background:transparent;border-color:#2A2D28}
.markdown-body table tr:nth-child(2n){background:#141513}
.markdown-body th,.markdown-body td{border-color:#2A2D28}
.markdown-body img{background:transparent}
.katex-display{overflow-x:auto;overflow-y:hidden;padding:4px 0}
</style>
</head><body>
<article id="content" class="markdown-body"></article>
<script src="https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/katex@0.16.11/dist/katex.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/katex@0.16.11/dist/contrib/auto-render.min.js"></script>
<script>
(function () {
  var content = document.getElementById('content');
  var b64 = "$packed";
  var raw = new Uint8Array(Array.prototype.map.call(atob(b64), function (c) { return c.charCodeAt(0); }));
  var md = new TextDecoder('utf-8').decode(raw);
  try {
    if (window.marked) {
      content.innerHTML = marked.parse(md, { gfm: true, breaks: false, headerIds: false, mangle: false });
    } else {
      content.textContent = md;
    }
  } catch (e) {
    content.textContent = md;
  }
  if (window.renderMathInElement) {
    renderMathInElement(content, {
      delimiters: [
        { left: '$$', right: '$$', display: true },
        { left: '\\[', right: '\\]', display: true },
        { left: '$', right: '$', display: false },
        { left: '\\(', right: '\\)', display: false }
      ],
      throwOnError: false
    });
  }
})();
</script>
</body></html>"""
}

@Composable
private fun TextToolButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = authText(FontFamily.Default, 13, bold = true), color = Color.White)
    }
}

@Composable
internal fun PreviewInfoSheet(
    file: FileItem,
    font: FontFamily,
    reduced: Boolean,
    onDismiss: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {}
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color(0xFF151614))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .padding(20.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            )
            Spacer(Modifier.height(18.dp))
            Text("File details", style = authText(font, 17, bold = true), color = Color.White)
            Spacer(Modifier.height(14.dp))
            InfoRow("Name", file.name, font)
            InfoRow("Type", file.type.ifBlank { previewLabel(previewKind(file)) }, font)
            InfoRow("Size", formatBytes(file.sizeBytes), font)
            InfoRow("Created", file.createdAt.ifBlank { "—" }, font)
            InfoRow("Encryption", if (file.encrypted) "Client-side encrypted" else "Not encrypted", font)
            InfoRow("Sharing", if (file.shared) "Link shared" else "Private", font)
            InfoRow("File ID", file.id, font, mono = true)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, font: FontFamily, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = authText(font, 12),
            color = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.width(92.dp)
        )
        Text(
            value,
            style = if (mono) authText(font, 11).copy(fontFamily = FontFamily.Monospace)
            else authText(font, 12),
            color = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.weight(1f)
        )
    }
}
