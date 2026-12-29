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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.LiquidGlassSurface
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
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.deleteLocalFile
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.setImmersiveMode
import live.squidcloud.app.data.shareText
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
}

/**
 * Full-screen file viewer shared by My Files, media and search.
 *
 * Layout: a pager of files, one always-on glass header, and per-kind stages
 * that own only their content. Large media streams to the app cache and is
 * played/rendered by the platform; the heap only ever holds images and text.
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
            payloads.values.forEach { if (it is PreviewPayload.LocalPath) deleteLocalFile(it.path) }
            payloads.clear()
        }
    }
    var fullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen) { setImmersiveMode(fullscreen) }
    DisposableEffect(Unit) { onDispose { setImmersiveMode(false) } }
    var pagerEnabled by remember { mutableStateOf(true) }
    var infoFile by remember { mutableStateOf<FileItem?>(null) }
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
        scope.launchIfActive {
            busy = "share"
            try {
                val shareId = api.createFileShare(session, file.id)
                val url = "$publicAppUrl/s/$shareId"
                copyToClipboard(url)
                shareText(url, file.name)
                onToast("Share link copied")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onToast(e.message ?: "Could not create a link")
            } finally {
                busy = null
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF070807))
            .pointerInput(Unit) {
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
                onZoomChanged = { zoomed -> pagerEnabled = !zoomed }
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
    }
}

@Composable
private fun PreviewHeader(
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
    onShare: () -> Unit,
    onDownload: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        shape = RoundedCornerShape(28.dp),
        intensity = 1.05f,
        reduced = reduced,
        elevation = 18.dp
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PreviewGlassButton(description = "Close preview", size = 38.dp, onClick = onClose) {
                V6Icon(XIcon, Color.White, 17.dp)
            }
            Spacer(Modifier.width(10.dp))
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
                    style = authText(font, 10),
                    color = Color.White.copy(alpha = 0.60f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PreviewGlassButton(
                    description = if (fullscreen) "Exit full screen" else "Full screen",
                    size = 36.dp,
                    onClick = onToggleFullscreen
                ) {
                    V6Icon(
                        if (fullscreen) MinimizeIcon else MaximizeIcon,
                        Color.White,
                        16.dp
                    )
                }
                PreviewGlassButton(description = "File details", size = 36.dp, onClick = onInfo) {
                    V6Icon(InfoIcon, Color.White, 16.dp)
                }
                PreviewGlassButton(description = "Share link", size = 36.dp, onClick = onShare) {
                    V6Icon(Share2Icon, Color.White, 16.dp)
                }
                PreviewGlassButton(description = "Download", size = 36.dp, onClick = onDownload) {
                    if (busy == "download") {
                        SpokeSpinner(color = Color.White, reduced = reduced, size = 15.dp)
                    } else {
                        V6Icon(DownloadIcon, Color.White, 16.dp)
                    }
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
    live.squidcloud.app.components.LiquidGlassIconButton(
        description = description,
        size = size,
        enabled = enabled,
        intensity = 0.72f,
        reduced = reduced,
        onClick = onClick,
        content = content
    )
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
    onZoomChanged: (Boolean) -> Unit
) {
    val kind = previewKind(file)
    var loading by remember(file.id) { mutableStateOf(false) }
    var progress by remember(file.id) { mutableFloatStateOf(0f) }
    var error by remember(file.id) { mutableStateOf<String?>(null) }
    var retry by remember(file.id) { mutableIntStateOf(0) }
    val payload = payloads[file.id]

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
                PreviewKind.Office, PreviewKind.Model3D -> {
                    val bytes = api.previewFile(session, file, null) { p -> progress = p }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.Bytes(bytes)
                }
                PreviewKind.Video, PreviewKind.Audio, PreviewKind.Pdf -> {
                    val path = api.downloadToCache(session, file.id, file.name) { p -> progress = p }
                    currentCoroutineContext().ensureActive()
                    payloads[file.id] = PreviewPayload.LocalPath(path)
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
                onZoomChanged = onZoomChanged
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
            payload is PreviewPayload.LocalPath && (kind == PreviewKind.Video || kind == PreviewKind.Audio) ->
                VideoStage(
                    file = file,
                    path = payload.path,
                    audioOnly = kind == PreviewKind.Audio,
                    font = font,
                    reduced = reduced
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
    onZoomChanged: (Boolean) -> Unit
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
internal fun TextStage(bytes: ByteArray, file: FileItem, font: FontFamily, reduced: Boolean) {
    var textScale by remember(bytes) { mutableFloatStateOf(1f) }
    val text = remember(bytes) { bytes.decodeToString().take(400_000) }
    Box(Modifier.fillMaxSize()) {
        SelectionContainer {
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
private fun PreviewInfoSheet(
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
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            base = Color(0xFF0B0E0B),
            intensity = 1.2f,
            reduced = reduced,
            elevation = 28.dp
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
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
