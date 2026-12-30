package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.TorrentFileEntry
import live.squidcloud.app.data.TorrentSource
import live.squidcloud.app.data.TorrentState
import live.squidcloud.app.data.createTorrentSession
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.readLocalFileBytes
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText
import live.squidcloud.app.components.icons.InfoIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Torrent source stage used by the normal file preview modal and the
 * ACTION_VIEW / magnet overlay. Metadata comes first, then the largest
 * playable file starts streaming through the platform engine.
 */
@Composable
internal fun TorrentStage(
    source: TorrentSource,
    file: FileItem?,
    font: FontFamily,
    reduced: Boolean,
    onToast: (String) -> Unit = {}
) {
    val session = remember(source) { createTorrentSession() }
    val state by session.state.collectAsState()
    var pickerOpen by remember { mutableStateOf(false) }
    var imageBytes by remember(source) { mutableStateOf<ByteArray?>(null) }
    var imageFile by remember(source) { mutableStateOf<FileItem?>(null) }

    DisposableEffect(session) { onDispose { session.close() } }
    LaunchedEffect(source) { session.start(source) }

    val selected = state.files.firstOrNull { it.index == state.selectedIndex }
    val selectedMime = selected?.mime.orEmpty()
    val selectedFile = selected?.let { entry ->
        FileItem(
            id = "torrent:${entry.index}:${entry.name}",
            name = entry.name.substringAfterLast('/'),
            type = entry.mime,
            sizeBytes = entry.sizeBytes
        )
    }

    LaunchedEffect(state.selectedIndex, state.selectedReady) {
        val entry = state.files.firstOrNull { it.index == state.selectedIndex } ?: return@LaunchedEffect
        if (!entry.mime.startsWith("image/")) return@LaunchedEffect
        if (!state.selectedReady) {
            imageBytes = null
            return@LaunchedEffect
        }
        val path = session.localPath(entry.index) ?: return@LaunchedEffect
        imageBytes = withContext(Dispatchers.Default) { readLocalFileBytes(path) }
        imageFile = selectedFile
    }

    Box(Modifier.fillMaxSize()) {
        when {
            state.error != null -> TorrentMessage(
                title = "Torrent unavailable",
                message = state.error!!,
                font = font,
                reduced = reduced
            )
            !state.metadataReady -> TorrentLoading(state, font, reduced)
            selected == null -> TorrentFileList(
                state = state,
                font = font,
                reduced = reduced,
                onSelect = { session.select(it) }
            )
            selectedMime.startsWith("video/") || selectedMime.startsWith("audio/") -> {
                val url = remember(selected.index, state.metadataReady) {
                    session.streamUrl(selected.index)
                }
                if (url.isNullOrBlank()) {
                    TorrentMessage("Could not start stream", "The torrent stream could not be opened.", font, reduced)
                } else {
                    Box(Modifier.fillMaxSize()) {
                        VideoStage(
                            file = selectedFile ?: file ?: FileItem(id = "torrent", name = selected.name, type = selected.mime),
                            path = url,
                            audioOnly = selectedMime.startsWith("audio/"),
                            font = font,
                            reduced = reduced
                        )
                        TorrentFilesPill(
                            state = state,
                            onClick = { pickerOpen = true },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 16.dp, top = 72.dp)
                        )
                    }
                }
            }
            selectedMime.startsWith("image/") -> {
                val bytes = imageBytes
                if (bytes != null) {
                    ZoomableImage(
                        bytes = bytes,
                        file = imageFile ?: selectedFile ?: file ?: FileItem(id = "torrent", name = selected.name, type = selected.mime),
                        reduced = reduced,
                        onZoomChanged = {}
                    )
                } else {
                    TorrentLoading(state, font, reduced, label = "Downloading image…")
                }
            }
            else -> TorrentFileList(
                state = state,
                font = font,
                reduced = reduced,
                onSelect = { session.select(it) }
            )
        }

    }

    if (pickerOpen) {
        TorrentPickerSheet(
            state = state,
            onSelect = {
                session.select(it)
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false }
        )
    }
}

@Composable
private fun TorrentLoading(
    state: TorrentState,
    font: FontFamily,
    reduced: Boolean,
    label: String = "Fetching torrent metadata…"
) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SpokeSpinner(color = Color.White.copy(alpha = 0.9f), reduced = reduced, size = 34.dp)
        Spacer(Modifier.height(16.dp))
        Text(label, style = authText(font, 13), color = Color.White.copy(alpha = 0.65f))
        if (state.progress > 0f) {
            Spacer(Modifier.height(14.dp))
            Text(
                "${(state.progress * 100).toInt()}% · ${formatRate(state.downloadRate)}",
                style = authText(font, 11),
                color = Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun TorrentMessage(
    title: String,
    message: String,
    font: FontFamily,
    reduced: Boolean
) {
    Column(
        Modifier.fillMaxSize().padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) { V6Icon(InfoIcon, Color.White.copy(alpha = 0.8f), 28.dp) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = authText(font, 16, bold = true), color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = authText(font, 12),
            color = Color.White.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun TorrentHud(
    state: TorrentState,
    selected: TorrentFileEntry,
    onFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                selected.name.substringAfterLast('/'),
                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(180.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onFiles)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    "Files ${state.files.size}",
                    style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = Color.White
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${(state.selectedProgress * 100).toInt()}%",
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontFamily = FontFamily.Monospace
                ),
                color = V6Color.Sage
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${formatRate(state.downloadRate)} · ${state.peers} peers",
                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = Color.White.copy(alpha = 0.6f)
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .width(230.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.16f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(state.selectedProgress.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(V6Color.Sage)
            )
        }
    }
}

@Composable
private fun TorrentFilesPill(state: TorrentState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(99.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${state.files.size} files",
            style = authText(FontFamily.Default, 10, bold = true),
            color = Color.White
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "${(state.selectedProgress * 100).toInt()}%",
            style = authText(FontFamily.Monospace, 10),
            color = V6Color.Sage
        )
    }
}

@Composable
private fun TorrentPickerSheet(
    state: TorrentState,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(onClick = onDismiss)
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(V6Color.Sheet)
                .clickable(enabled = false) {}
                .padding(top = 10.dp, bottom = 20.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.18f))
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Torrent files", style = authText(FontFamily.Default, 17, bold = true), color = Color.White)
                    Text(
                        "${state.files.size} available · ${formatRate(state.downloadRate)} · ${state.peers} peers",
                        style = authText(FontFamily.Default, 11),
                        color = V6Color.Mute
                    )
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", style = authText(FontFamily.Default, 13), color = Color.White.copy(alpha = 0.8f))
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                state.files.forEach { entry ->
                    TorrentFileRow(
                        entry = entry,
                        selected = entry.index == state.selectedIndex,
                        onClick = { onSelect(entry.index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TorrentFileList(
    state: TorrentState,
    font: FontFamily,
    reduced: Boolean,
    onSelect: (Int) -> Unit
) {
    if (state.files.isEmpty()) {
        TorrentMessage("No playable files", "This torrent has no media files to preview.", font, reduced)
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text("Choose a file", style = authText(font, 15, bold = true), color = Color.White)
        Spacer(Modifier.height(8.dp))
        state.files.forEach { entry ->
            TorrentFileRow(entry = entry, selected = false, onClick = { onSelect(entry.index) })
        }
    }
}

@Composable
private fun TorrentFileRow(
    entry: TorrentFileEntry,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) V6Color.Sage.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.name.substringAfterLast('/'),
                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                formatBytes(entry.sizeBytes),
                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = Color.White.copy(alpha = 0.5f)
            )
        }
        if (selected) {
            Text(
                "Playing",
                style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = V6Color.Sage
            )
        }
    }
}

private fun formatRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_048_576 -> "${(bytesPerSecond / 1_048_576.0).round1()} MB/s"
    bytesPerSecond >= 1024 -> "${(bytesPerSecond / 1024.0).round1()} KB/s"
    else -> "$bytesPerSecond B/s"
}

private fun Double.round1(): String {
    val scaled = (this * 10).toLong()
    return "${scaled / 10}.${scaled % 10}"
}
