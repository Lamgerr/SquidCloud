package live.squidcloud.app.screens.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.CheckSmallIcon
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.ChevronRightIcon
import live.squidcloud.app.components.icons.Forward10Icon
import live.squidcloud.app.components.icons.GaugeIcon
import live.squidcloud.app.components.icons.PauseIcon
import live.squidcloud.app.components.icons.PlayIcon
import live.squidcloud.app.components.icons.Rewind10Icon
import live.squidcloud.app.components.icons.MaximizeIcon
import live.squidcloud.app.components.icons.RotateCwIcon
import live.squidcloud.app.components.icons.VolumeIcon
import live.squidcloud.app.components.icons.VolumeXIcon
import live.squidcloud.app.components.icons.ZoomInIcon
import live.squidcloud.app.components.icons.ZoomOutIcon
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.MediaStream
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText
import kotlinx.coroutines.delay
import kotlin.math.abs

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

@Composable
internal fun VideoStage(
    file: FileItem,
    path: String,
    audioOnly: Boolean,
    font: FontFamily,
    reduced: Boolean,
    stream: MediaStream? = null,
    onToggleFullscreen: (() -> Unit)? = null
) {
    val state = remember(path, stream) { VideoPlaybackState() }
    var chrome by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf<String?>(null) }
    var flashLeft by remember { mutableStateOf(true) }
    var widthPx by remember { mutableIntStateOf(1) }
    var speedMenu by remember { mutableStateOf(false) }
    var trackMenu by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.isPlaying, chrome, interaction) {
        if (state.isPlaying && chrome && !speedMenu && trackMenu == null) {
            delay(3200)
            chrome = false
        }
    }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(700)
            flash = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                if (audioOnly) Brush.radialGradient(
                    listOf(Color(0xFF23251F), Color(0xFF0B0C0A))
                ) else Brush.linearGradient(listOf(Color.Black, Color.Black))
            )
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
    ) {
        PlatformVideo(
            path = path,
            stream = stream,
            mimeType = file.type,
            state = state,
            modifier = if (audioOnly) Modifier.size(1.dp) else Modifier.fillMaxSize()
        )
        if (audioOnly) AudioArt(file = file, playing = state.isPlaying, font = font, reduced = reduced)

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(audioOnly, widthPx) {
                    detectTapGestures(
                        onTap = {
                            chrome = !chrome
                            speedMenu = false
                            trackMenu = null
                            interaction++
                        },
                        onDoubleTap = { offset ->
                            if (!audioOnly) {
                                when {
                                    offset.x < widthPx / 3f -> {
                                        state.seekTo(state.positionMs - 10_000)
                                        flash = "−10s"
                                        flashLeft = true
                                    }
                                    offset.x > widthPx * 2f / 3f -> {
                                        state.seekTo(state.positionMs + 10_000)
                                        flash = "+10s"
                                        flashLeft = false
                                    }
                                    else -> state.toggle()
                                }
                                interaction++
                            }
                        }
                    )
                }
        )

        if (state.isBuffering && state.error == null) {
            Box(Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
                SpokeSpinner(color = Color.White.copy(alpha = 0.85f), reduced = reduced, size = 34.dp)
            }
        }

        state.error?.let { message ->
            PreviewError(
                message = message,
                file = file,
                font = font,
                reduced = reduced,
                onRetry = { state.retry() }
            )
        }

        flash?.let { label ->
            Text(
                label,
                style = authText(font, 13, bold = true),
                color = Color.White,
                modifier = Modifier
                    .align(if (flashLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 40.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = chrome && state.error == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220))
        ) {
            VideoChrome(
                state = state,
                audioOnly = audioOnly,
                font = font,
                reduced = reduced,
                speedMenu = speedMenu,
                trackMenu = trackMenu,
                onSpeedMenu = { speedMenu = !speedMenu; trackMenu = null },
                onSpeed = {
                    state.setSpeed(it)
                    speedMenu = false
                    interaction++
                },
                onTrackMenu = { menu ->
                    trackMenu = if (trackMenu == menu) null else menu
                    speedMenu = false
                },
                onSelectAudio = {
                    state.selectAudio(it)
                    trackMenu = null
                    interaction++
                },
                onSelectSubtitle = {
                    state.selectSubtitle(it)
                    trackMenu = null
                    interaction++
                },
                onToggleFullscreen = onToggleFullscreen,
                onInteract = { interaction++ }
            )
        }
    }
}

@Composable
private fun VideoChrome(
    state: VideoPlaybackState,
    audioOnly: Boolean,
    font: FontFamily,
    reduced: Boolean,
    speedMenu: Boolean,
    trackMenu: String?,
    onSpeedMenu: () -> Unit,
    onSpeed: (Float) -> Unit,
    onTrackMenu: (String) -> Unit,
    onSelectAudio: (String) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    onInteract: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            PreviewGlassButton(description = "Back 10 seconds", size = 54.dp, onClick = {
                state.seekTo(state.positionMs - 10_000)
                onInteract()
            }) {
                V6Icon(Rewind10Icon, Color.White, 23.dp)
            }
            Box(
                Modifier
                    .size(78.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(percent = 50))
                    .clickable {
                        state.toggle()
                        onInteract()
                    },
                contentAlignment = Alignment.Center
            ) {
                V6Icon(if (state.isPlaying) PauseIcon else PlayIcon, Color.White, 31.dp)
            }
            PreviewGlassButton(description = "Forward 10 seconds", size = 54.dp, onClick = {
                state.seekTo(state.positionMs + 10_000)
                onInteract()
            }) {
                V6Icon(Forward10Icon, Color.White, 23.dp)
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xE62A2C27), Color(0xF0141512))
                    )
                )
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatClock(state.positionMs),
                    style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.width(46.dp)
                )
                PreviewSeekBar(
                    position = state.positionMs,
                    duration = state.durationMs,
                    buffered = state.bufferedMs,
                    modifier = Modifier.weight(1f),
                    onSeek = {
                        state.seekTo(it)
                        onInteract()
                    }
                )
                Text(
                    if (state.durationMs > 0) formatClock(state.durationMs) else "--:--",
                    style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                    color = Color.White.copy(alpha = 0.62f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(46.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PreviewGlassButton(
                    description = if (state.isPlaying) "Pause" else "Play",
                    size = 34.dp,
                    onClick = { state.toggle(); onInteract() }
                ) {
                    V6Icon(if (state.isPlaying) PauseIcon else PlayIcon, Color.White, 15.dp)
                }
                Spacer(Modifier.width(4.dp))
                PreviewGlassButton(description = "Mute or unmute", size = 34.dp, onClick = {
                    state.setVolume(if (state.volume > 0f) 0f else 1f)
                    onInteract()
                }) {
                    V6Icon(if (state.volume > 0f) VolumeIcon else VolumeXIcon, Color.White, 16.dp)
                }
                Spacer(Modifier.weight(1f))
                if (!audioOnly && state.videoWidth > 0) {
                    Text(
                        "${state.videoWidth}×${state.videoHeight}",
                        style = authText(font, 10).copy(fontFamily = FontFamily.Monospace),
                        color = Color.White.copy(alpha = 0.38f)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (state.audioTracks.size > 1) {
                    TrackChip(
                        label = "Audio",
                        active = trackMenu == "audio",
                        font = font,
                        onClick = { onTrackMenu("audio") }
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (state.subtitleTracks.isNotEmpty() || state.selectedSubtitleId != null) {
                    TrackChip(
                        label = "CC",
                        active = trackMenu == "subs" || state.selectedSubtitleId != null,
                        font = font,
                        onClick = { onTrackMenu("subs") }
                    )
                    Spacer(Modifier.width(6.dp))
                }
                if (onToggleFullscreen != null && !audioOnly) {
                    PreviewGlassButton(
                        description = "Full screen landscape",
                        size = 34.dp,
                        onClick = { onToggleFullscreen(); onInteract() }
                    ) {
                        V6Icon(MaximizeIcon, Color.White, 15.dp)
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (speedMenu) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                        .clickable { onSpeedMenu() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    V6Icon(GaugeIcon, Color.White.copy(alpha = 0.8f), 13.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (state.speed == 1f) "1×" else "${state.speed}×",
                        style = authText(font, 11, bold = true),
                        color = Color.White
                    )
                }
            }
        }

        if (speedMenu) {
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 122.dp)
                    .width(176.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF21A1B19))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(6.dp)
            ) {
                SPEEDS.forEach { speed ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSpeed(speed) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (speed == 1f) "Normal" else "${speed}×",
                            style = authText(font, 12),
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.speed == speed) V6Icon(CheckSmallIcon, V6Color.Sage, 14.dp)
                    }
                }
            }
        }

        if (trackMenu != null) {
            val isAudio = trackMenu == "audio"
            val options = if (isAudio) state.audioTracks else state.subtitleTracks
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 122.dp)
                    .width(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF21A1B19))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(6.dp)
            ) {
                Text(
                    if (isAudio) "Audio track" else "Subtitles",
                    style = authText(font, 9, bold = true).copy(letterSpacing = 0.8.sp),
                    color = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
                if (!isAudio) {
                    TrackRow(
                        label = "Off",
                        selected = state.selectedSubtitleId == null,
                        font = font,
                        onClick = { onSelectSubtitle(null) }
                    )
                }
                options.forEach { track ->
                    TrackRow(
                        label = track.label,
                        selected = if (isAudio) state.selectedAudioId == track.id
                        else state.selectedSubtitleId == track.id,
                        font = font,
                        onClick = {
                            if (isAudio) onSelectAudio(track.id) else onSelectSubtitle(track.id)
                        }
                    )
                }
                if (options.isEmpty()) {
                    Text(
                        "No embedded tracks",
                        style = authText(font, 11),
                        color = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackChip(label: String, active: Boolean, font: FontFamily, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (active) V6Color.Sage else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            style = authText(font, 10, bold = true),
            color = if (active) V6Color.CtaInk else Color.White
        )
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, font: FontFamily, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = authText(font, 12),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) V6Icon(CheckSmallIcon, V6Color.Sage, 14.dp)
    }
}

@Composable
private fun PreviewSeekBar(
    position: Long,
    duration: Long,
    buffered: Long,
    modifier: Modifier = Modifier,
    onSeek: (Long) -> Unit
) {
    var width by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val fraction = when {
        dragging -> dragFraction
        duration > 0 -> (position.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val bufferedFraction = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier
            .height(30.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                detectTapGestures { offset ->
                    onSeek((offset.x / width * duration).toLong())
                }
            }
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                detectDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / width).coerceIn(0f, 1f)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeek((dragFraction * duration).toLong())
                    },
                    onDragCancel = { dragging = false }
                )
            }
    ) {
        val cy = size.height / 2f
        val track = 3.dp.toPx()
        drawLine(Color.White.copy(alpha = 0.20f), Offset(0f, cy), Offset(size.width, cy), track, StrokeCap.Round)
        drawLine(
            Color.White.copy(alpha = 0.16f), Offset(0f, cy),
            Offset(size.width * bufferedFraction, cy), track, StrokeCap.Round
        )
        drawLine(
            Color.White.copy(alpha = 0.88f), Offset(0f, cy),
            Offset(size.width * fraction, cy), track, StrokeCap.Round
        )
        drawCircle(Color.White, 5.5.dp.toPx(), Offset(size.width * fraction, cy))
    }
}

@Composable
private fun AudioArt(file: FileItem, playing: Boolean, font: FontFamily, reduced: Boolean) {
    val transition = rememberInfiniteTransition(label = "audio-art")
    val pulse by transition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(
            tween(if (reduced) 1 else 3600, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "audio-pulse"
    )
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (reduced) 1 else 28_000, easing = LinearEasing)),
        label = "audio-drift"
    )
    Column(
        Modifier.fillMaxSize().padding(top = 56.dp, bottom = 128.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(248.dp)
                .graphicsLayer { scaleX = if (playing) pulse else 1f; scaleY = if (playing) pulse else 1f }
                .clip(RoundedCornerShape(76.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF34382F), Color(0xFF171814))))
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(76.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(196.dp)
                    .graphicsLayer { rotationZ = drift }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFF6D7565), Color(0xFF3A3E36), Color(0xFF9A927F),
                                Color(0xFF3A3E36), Color(0xFF6D7565)
                            )
                        )
                    )
            )
            Box(
                Modifier
                    .size(112.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color(0xFF0E0F0D).copy(alpha = 0.82f)),
                contentAlignment = Alignment.Center
            ) {
                PebbleFileIcon(file.name, 44.dp)
            }
        }
        Spacer(Modifier.height(26.dp))
        Text(
            file.name,
            style = authText(font, 18, bold = true),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 36.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Audio · ${formatBytes(file.sizeBytes)}",
            style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
            color = Color.White.copy(alpha = 0.5f)
        )
    }
}

@Composable
internal fun PdfStage(
    path: String,
    file: FileItem,
    font: FontFamily,
    reduced: Boolean,
    fullscreen: Boolean = false
) {
    var page by remember(path) { mutableIntStateOf(0) }
    var zoom by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    var rotation by remember(path) { mutableIntStateOf(0) }
    var retry by remember(path) { mutableIntStateOf(0) }
    val state = remember(path) { PdfPageState() }

    fun clamp() {
        val maxX = (viewport.width * (zoom - 1f)) / 2f
        val maxY = (viewport.height * (zoom - 1f)) / 2f
        offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(state.pageCount) {
        if (state.pageCount > 0) page = page.coerceIn(0, state.pageCount - 1)
    }
    LaunchedEffect(page) {
        zoom = 1f
        offset = Offset.Zero
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0C0A))) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = if (fullscreen) 22.dp else 76.dp, bottom = if (fullscreen) 92.dp else 98.dp)
                .onSizeChanged { viewport = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
                .pointerInput(state.pageCount, zoom) {
                    var total = 0f
                    awaitEachGesture {
                        var pinched = false
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size > 1) {
                                pinched = true
                                val next = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                                if (next != zoom) {
                                    zoom = next
                                    offset += event.calculatePan()
                                    clamp()
                                } else if (zoom > 1.01f) {
                                    offset += event.calculatePan()
                                    clamp()
                                }
                                event.changes.forEach { it.consume() }
                            } else if (zoom > 1.01f) {
                                offset += event.calculatePan()
                                clamp()
                                event.changes.forEach { it.consume() }
                            } else if (event.changes.any { it.pressed }) {
                                total += event.calculatePan().x
                            }
                        } while (event.changes.any { it.pressed })
                        if (!pinched && zoom <= 1.01f && state.pageCount > 1 && abs(total) > 70f) {
                            if (total > 0f) page = (page - 1).coerceAtLeast(0)
                            else page = (page + 1).coerceAtMost(state.pageCount - 1)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoom > 1.01f) {
                                zoom = 1f
                                offset = Offset.Zero
                            } else {
                                zoom = 2.5f
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            PlatformPdfPage(
                path = path,
                pageIndex = page,
                scale = 2f,
                rotation = rotation,
                retry = retry,
                state = state,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
            if (state.loading) {
                SpokeSpinner(color = Color.White.copy(alpha = 0.85f), reduced = reduced, size = 30.dp)
            }
            state.error?.let { message ->
                PreviewError(
                    message = message,
                    file = file,
                    font = font,
                    reduced = reduced,
                    onRetry = { retry++ }
                )
            }
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color(0xF2141513))
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PdfToolButton(
                description = "Previous page",
                enabled = page > 0,
                onClick = { page = (page - 1).coerceAtLeast(0) }
            ) { V6Icon(ChevronLeftIcon, Color.White, 17.dp) }
            Text(
                "${page + 1} / ${state.pageCount.coerceAtLeast(1)}",
                style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            PdfToolButton(
                description = "Next page",
                enabled = state.pageCount > 0 && page < state.pageCount - 1,
                onClick = { page = (page + 1).coerceAtMost(state.pageCount - 1) }
            ) { V6Icon(ChevronRightIcon, Color.White, 17.dp) }
            Box(Modifier.width(0.5.dp).height(20.dp).background(Color.White.copy(alpha = 0.14f)))
            PdfToolButton(
                description = "Zoom out",
                enabled = zoom > 1f,
                onClick = {
                    zoom = (zoom - 0.25f).coerceAtLeast(1f)
                    clamp()
                }
            ) { V6Icon(ZoomOutIcon, Color.White, 16.dp) }
            Text(
                "${(zoom * 100).toInt()}%",
                style = authText(font, 10).copy(fontFamily = FontFamily.Monospace),
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.width(38.dp),
                textAlign = TextAlign.Center
            )
            PdfToolButton(
                description = "Zoom in",
                enabled = zoom < 4f,
                onClick = {
                    zoom = (zoom + 0.25f).coerceAtMost(4f)
                    clamp()
                }
            ) { V6Icon(ZoomInIcon, Color.White, 16.dp) }
            PdfToolButton(description = "Rotate page", enabled = true, onClick = {
                rotation = (rotation + 90) % 360
            }) { V6Icon(RotateCwIcon, Color.White, 16.dp) }
        }
    }
}

@Composable
private fun PdfToolButton(
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (enabled) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(enabled = enabled) {
                live.squidcloud.app.data.SquidHaptics.tap()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.3f }) { content() }
    }
}
