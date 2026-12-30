package live.squidcloud.app.screens

import live.squidcloud.app.screens.preview.PreviewModal
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.CircleCheckIcon
import live.squidcloud.app.components.icons.PlayIcon
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.components.icons.UploadIcon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.data.AppPrefs
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.MediaBackup
import live.squidcloud.app.data.performHaptic
import live.squidcloud.app.data.SharedFileInfo
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.UploadManager
import live.squidcloud.app.data.UploadState
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.localMediaFiles
import live.squidcloud.app.data.nowEpochMs
import live.squidcloud.app.data.localThumbnail
import live.squidcloud.app.data.PlatformImage
import live.squidcloud.app.data.requestMediaAccess
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.shareText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val MediaFilters = listOf("all" to "All", "image" to "Photos", "video" to "Videos", "audio" to "Audio", "doc" to "Docs")
private const val TILE_PAGE = 60
private const val THUMB_LIMIT = 36

private fun mediaKind(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp" -> "image"
        "mp4", "mov", "webm", "mkv", "3gp", "avi" -> "video"
        "m4a", "aac", "mp3", "wav", "ogg", "flac" -> "audio"
        else -> "doc"
    }
}

private fun relativeSince(ms: Long): String {
    if (ms <= 0) return "Not yet"
    val seconds = ((nowEpochMs() - ms) / 1000).coerceAtLeast(0)
    return when {
        seconds < 60 -> "Just now"
        seconds < 3600 -> "${seconds / 60}m ago"
        seconds < 86_400 -> "${seconds / 3600}h ago"
        else -> "${seconds / 86_400}d ago"
    }
}

@Composable
private fun BackupStat(label: String, value: String, font: FontFamily, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(V6Color.Row)
            .padding(horizontal = 13.dp, vertical = 12.dp)
    ) {
        Text(
            label.uppercase(),
            style = authText(font, 9, bold = true).copy(letterSpacing = 1.2.sp),
            color = V6Color.Mute
        )
        Text(
            value,
            style = authText(font, 16, bold = true).copy(fontFamily = FontFamily.Monospace),
            color = V6Color.Ink,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/**
 * Media backup surface (mobile references/sqc-dashboard.html `#media`):
 * status card, auto-backup toggle, filter chips and a tile grid. Local
 * media is diffed against the cloud listing by name + size, then uploaded
 * through the shared [UploadManager] into the `Media Backup` folder.
 */
@Composable
fun MediaScreen(
    api: SquidApi,
    session: AuthSession,
    workspaceId: String?,
    publicAppUrl: String,
    onBack: () -> Unit,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var cloud by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var local by remember { mutableStateOf<List<SharedFileInfo>>(emptyList()) }
    val localThumbs = remember { mutableStateMapOf<String, ByteArray>() }
    var loading by remember { mutableStateOf(true) }
    var scanning by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("all") }
    var tileLimit by remember { mutableIntStateOf(TILE_PAGE) }
    var autoBackup by remember { mutableStateOf(AppPrefs.getBool("media_auto_backup")) }
    var lastBackupMs by remember {
        mutableStateOf(AppPrefs.getString("media_last_backup")?.toLongOrNull() ?: 0L)
    }
    val toastState = remember { V6ToastState() }
    val sheet = remember { V6SheetController(scope, toastState, reduced) }
    var vaultPw by remember { mutableStateOf("") }
    var reloadTick by remember { mutableIntStateOf(0) }
    var awaitingBackup by remember { mutableStateOf(false) }
    var backupStartTick by remember { mutableIntStateOf(0) }
    var previewFile by remember { mutableStateOf<FileItem?>(null) }
    var shareTarget by remember { mutableStateOf<ShareTarget?>(null) }

    fun showToast(message: String) {
        toastState.show(message)
    }

    val cloudKeys = remember(cloud) {
        cloud.mapTo(mutableSetOf()) { "${it.name}\u0000${it.sizeBytes}" }
    }
    val pending = remember(local, cloudKeys) {
        local.filter { item ->
            item.sizeBytes in 1..MediaBackup.MAX_FILE_BYTES &&
                "${item.name}\u0000${item.sizeBytes}" !in cloudKeys
        }
    }
    val filtered = remember(cloud, filter) {
        cloud.filter { filter == "all" || mediaKind(it.name) == filter }
    }
    val filteredPending = remember(pending, filter) {
        pending.filter { filter == "all" || mediaKind(it.name) == filter }
    }
    val totalBytes = remember(cloud) { cloud.sumOf { it.sizeBytes } }

    fun startBatch(items: List<SharedFileInfo>) {
        if (!VaultSession.isUnlocked) {
            showToast("Unlock your vault to back up")
            return
        }
        if (items.isEmpty()) {
            showToast("Everything is backed up")
            return
        }
        awaitingBackup = true
        backupStartTick = UploadManager.completedTick
        scope.launchIfActive {
            try {
                val path = MediaBackup.folderPath(api, session, workspaceId)
                UploadManager.enqueue(api, session, workspaceId, path, items, backup = true)
                showToast("Backing up ${items.size} item${if (items.size == 1) "" else "s"}")
            } catch (e: Exception) {
                awaitingBackup = false
                showToast(e.message ?: "Could not start backup")
            }
        }
    }

    fun withVault(action: () -> Unit) {
        if (VaultSession.isUnlocked) {
            action()
            return
        }
        vaultPw = ""
        sheet.open(
            V6SheetSpec(
                title = "Unlock vault",
                okText = "Unlock",
                check = {
                    when {
                        vaultPw.isBlank() -> "Enter your password"
                        vaultPw.length < 8 -> "Use at least 8 characters"
                        else -> null
                    }
                },
                apply = {
                    val meta = api.getVaultMeta(session)
                    if (meta == null) api.createVault(session, vaultPw)
                    else if (!api.unlockVaultWithPassword(session, vaultPw)) {
                        throw live.squidcloud.app.data.SquidApiException("Incorrect vault password")
                    }
                    action()
                },
                content = { V6Field("Vault password", vaultPw, { vaultPw = it }, font, password = true) }
            )
        )
    }

    fun backupNow() {
        if (loading) {
            showToast("Still opening your backup")
            return
        }
        withVault { startBatch(pending) }
    }

    fun loadThumbnails(items: List<SharedFileInfo>) {
        val images = items.filter { mediaKind(it.name) == "image" }.take(THUMB_LIMIT)
        if (images.isEmpty()) return
        scope.launchIfActive {
            val decoded = withContext(Dispatchers.IO) {
                images.mapNotNull { item ->
                    if (localThumbs.containsKey(item.uri)) null
                    else localThumbnail(item.uri, 512)?.let { item.uri to it }
                }
            }
            decoded.forEach { (uri, bytes) -> localThumbs[uri] = bytes }
        }
    }

    fun scanLocal(autoStart: Boolean = false) {
        if (scanning) return
        requestMediaAccess { granted ->
            if (!granted) {
                showToast("Allow photo access to back up this device")
                return@requestMediaAccess
            }
            scope.launchIfActive {
                scanning = true
                val found = withContext(Dispatchers.Default) { localMediaFiles() }
                local = found
                scanning = false
                val missing = found.filter { item ->
                    item.sizeBytes in 1..MediaBackup.MAX_FILE_BYTES &&
                        "${item.name}\u0000${item.sizeBytes}" !in cloudKeys
                }
                // Start the upload before thumbnail work: a 400-photo library
                // used to spend its first 30 seconds decoding thumbnails.
                if (autoStart) withVault { startBatch(missing) }
                loadThumbnails(found)
            }
        }
    }

    fun openPreview(file: FileItem) {
        if (live.squidcloud.app.data.Res54.requiresVault(file) && !live.squidcloud.app.data.VaultSession.isUnlocked) {
            vaultPw = ""
            sheet.open(
                V6SheetSpec(
                    title = "Unlock vault",
                    okText = "Unlock",
                    check = {
                        when {
                            vaultPw.isBlank() -> "Enter your password"
                            vaultPw.length < 8 -> "Use at least 8 characters"
                            else -> null
                        }
                    },
                    apply = {
                        val meta = api.getVaultMeta(session)
                        if (meta == null) {
                            api.createVault(session, vaultPw)
                        } else if (!api.unlockVaultWithPassword(session, vaultPw)) {
                            throw live.squidcloud.app.data.SquidApiException("Incorrect vault password")
                        }
                        previewFile = file
                    },
                    content = { V6Field("Vault password", vaultPw, { vaultPw = it }, font, password = true) }
                )
            )
        } else {
            previewFile = file
        }
    }

    fun download(file: FileItem) {
        scope.launchIfActive {
            runSuspendCatching { api.cloudDownloadFile(session, file.id) }
                .onSuccess { bytes ->
                    val saved = saveToDownloads(file.name, file.type, bytes)
                    showToast(if (saved != null) "Saved to Downloads" else "Could not save the file")
                }
                .onFailure { showToast(it.message ?: "Download failed") }
        }
    }

    fun share(file: FileItem) {
        shareTarget = ShareTarget(
            id = file.id,
            name = file.name,
            type = file.type,
            sizeBytes = file.sizeBytes
        )
    }

    LaunchedEffect(session, workspaceId, reloadTick) {
        loading = true
        runSuspendCatching { MediaBackup.cloudFiles(api, session, workspaceId) }
            .onSuccess { cloud = it }
            .onFailure { showToast(it.message ?: "Could not load backup") }
        loading = false
    }
    LaunchedEffect(autoBackup) {
        if (autoBackup && local.isEmpty() && !scanning) scanLocal(autoStart = true)
    }
    LaunchedEffect(UploadManager.completedTick, UploadManager.active, autoBackup) {
        if (awaitingBackup && !UploadManager.active && UploadManager.completedTick > backupStartTick) {
            awaitingBackup = false
            lastBackupMs = nowEpochMs()
            AppPrefs.setString("media_last_backup", lastBackupMs.toString())
            reloadTick++
            performHaptic(HapticKind.Success)
            showToast("Backup complete")
            if (autoBackup) {
                delay(900)
                val more = runSuspendCatching { MediaBackup.pendingItems(api, session, workspaceId) }
                    .getOrDefault(emptyList())
                if (more.isNotEmpty() && VaultSession.isUnlocked) startBatch(more)
            }
        }
    }

    val busy = UploadManager.active
    val progress = UploadManager.progress
    Box(modifier.fillMaxSize().background(V6Color.Bg)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 28.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                V6RoundButton(onClick = onBack, reduced = reduced, description = "Back", size = 44.dp) {
                    V6Icon(ChevronLeftIcon, V6Color.Ink, 20.dp)
                }
                Spacer(Modifier.weight(1f))
                AutoBackupToggle(on = autoBackup, font = font) {
                    autoBackup = it
                    AppPrefs.setBool("media_auto_backup", it)
                    if (!it) {
                        val stopped = UploadManager.stopBackup()
                        awaitingBackup = false
                        showToast(if (stopped > 0) "Auto backup off · backup stopped" else "Auto backup off")
                    } else {
                        showToast("Auto backup on · continuous")
                    }
                }
            }
            Text(
                "Backup",
                style = authText(font, 34, bold = true),
                color = V6Color.Ink,
                modifier = Modifier.padding(top = 18.dp)
            )
            Text(
                "Your photo library, encrypted on this phone before upload.",
                style = authText(font, 14),
                color = V6Color.Mute,
                modifier = Modifier.padding(top = 6.dp)
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF1C1F1C), Color(0xFF141514)))
                    )
                    .border(1.dp, Color(0xFF222522), RoundedCornerShape(28.dp))
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (busy || pending.isNotEmpty()) V6Color.Sage.copy(alpha = 0.16f)
                                else Color.White.copy(alpha = 0.06f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy || pending.isNotEmpty()) {
                            V6Icon(UploadIcon, V6Color.Sage, 22.dp)
                        } else {
                            V6Icon(CircleCheckIcon, V6Color.Sage, 22.dp)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                busy -> "Backing up your library"
                                scanning -> "Scanning this device…"
                                pending.isNotEmpty() -> "${pending.size} item${if (pending.size == 1) "" else "s"} ready to back up"
                                else -> "All backed up"
                            },
                            style = authText(font, 17, bold = true),
                            color = V6Color.Ink
                        )
                        val runningName = UploadManager.tasks
                            .firstOrNull { it.state == UploadState.Running }?.name
                        val remainingCount = UploadManager.tasks.count {
                            it.state == UploadState.Queued || it.state == UploadState.Running
                        }
                        Text(
                            when {
                                busy -> "$progress% · ${remainingCount.coerceAtLeast(1)} queued · ${runningName ?: "uploading"}"
                                scanning -> "Reading media metadata"
                                pending.isNotEmpty() -> "${cloud.size} in backup · ${formatBytes(totalBytes)}"
                                else -> "${cloud.size} items · ${formatBytes(totalBytes)} secured"
                            },
                            style = authText(font, 12),
                            color = V6Color.Mute,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
                if (busy) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceIn(0, 100) / 100f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(V6Color.Sage)
                        )
                    }
                }
                if (busy && UploadManager.backupActive) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Coral.copy(alpha = 0.13f))
                            .border(0.5.dp, V6Color.Coral.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                            .clickable {
                                val stopped = UploadManager.stopBackup()
                                awaitingBackup = false
                                showToast(if (stopped > 0) "Backup stopped" else "Nothing to stop")
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        V6Icon(XIcon, V6Color.Coral, 15.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Stop backup",
                            style = authText(font, 13, bold = true),
                            color = V6Color.Coral
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    V6Icon(ShieldCheckIcon, V6Color.Mute, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("End-to-end encrypted", style = authText(font, 11), color = V6Color.Mute)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Last backup · ${relativeSince(lastBackupMs)}",
                        style = authText(font, 11),
                        color = V6Color.Mute
                    )
                }
                if (!autoBackup && pending.isNotEmpty() && !busy) {
                    Text(
                        "Auto backup is off. Turn it on to keep topping up in small background batches.",
                        style = authText(font, 11),
                        color = V6Color.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                if (pending.isNotEmpty() && !busy) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                            .clickable { backupNow() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        V6Icon(UploadIcon, V6Color.CtaInk, 17.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Back up ${pending.size} item${if (pending.size == 1) "" else "s"}",
                            style = authText(font, 14, bold = true),
                            color = V6Color.CtaInk
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackupStat("In vault", cloud.size.toString(), font, Modifier.weight(1f))
                BackupStat("To back up", if (scanning) "…" else pending.size.toString(), font, Modifier.weight(1f))
                BackupStat("Secure size", formatBytes(totalBytes), font, Modifier.weight(1f))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MediaFilters.forEach { (key, label) ->
                    val selected = filter == key
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) V6Color.Sage else Color.Transparent)
                            .border(
                                1.dp,
                                if (selected) V6Color.Sage else V6Color.LineBtn.copy(alpha = 0.7f),
                                RoundedCornerShape(99.dp)
                            )
                            .clickable { filter = key; tileLimit = TILE_PAGE }
                            .padding(horizontal = 15.dp, vertical = 9.dp)
                    ) {
                        Text(
                            label,
                            style = authText(font, 13, bold = selected),
                            color = if (selected) V6Color.CtaInk else V6Color.Mute
                        )
                    }
                }
            }

            if (loading) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SpokeSpinner(color = V6Color.Sage, reduced = reduced, size = 26.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("Loading media…", style = authText(font, 13), color = V6Color.Mute)
                }
            } else if (filtered.isEmpty() && filteredPending.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PebbleFileIcon("photo.jpg", 46.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (filter == "all") "No backup yet" else "No ${filter} items yet",
                        style = authText(font, 14),
                        color = V6Color.Mute,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Turn on auto backup or tap Back up now. Only the Media Backup folder appears here.",
                        style = authText(font, 12),
                        color = V6Color.Mute.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tiles = mutableListOf<Pair<FileItem?, SharedFileInfo?>>()
                    if (filteredPending.isNotEmpty()) {
                        tiles += filteredPending.map { null to it }
                        tiles += filtered.map { it to null }
                    } else {
                        tiles += filtered.map { it to null }
                    }
                    val visibleTiles = tiles.take(tileLimit)
                    visibleTiles.chunked(3).forEachIndexed { rowIndex, row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.forEachIndexed { colIndex, pair ->
                                val (cloudFile, localFile) = pair
                                val displayName = cloudFile?.name ?: localFile!!.name
                                val matchedLocal = localFile ?: local.firstOrNull { it.name == displayName }
                                MediaTile(
                                    name = displayName,
                                    kind = mediaKind(displayName),
                                    pending = cloudFile == null,
                                    imageBytes = matchedLocal?.let { localThumbs[it.uri] }
                                        ?: cloudFile?.let { live.squidcloud.app.data.FileSnapshotStore.bytesFor(it.id) },
                                    index = rowIndex * 3 + colIndex,
                                    font = font,
                                    reduced = reduced,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        when {
                                            cloudFile != null -> openPreview(cloudFile)
                                            else -> showToast("Waiting for backup")
                                        }
                                    }
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (tiles.size > visibleTiles.size) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(V6Color.Row)
                                .clickable { tileLimit += TILE_PAGE },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Show more · ${tiles.size - visibleTiles.size} remaining",
                                style = authText(font, 13, bold = true),
                                color = V6Color.Mute
                            )
                        }
                    }
                }
            }
        }

        previewFile?.let { file ->
            val queue = cloud.ifEmpty { listOf(file) }
            PreviewModal(
                api = api,
                session = session,
                items = queue,
                initialIndex = queue.indexOfFirst { it.id == file.id }.coerceAtLeast(0),
                publicAppUrl = publicAppUrl,
                font = font,
                reduced = reduced,
                onClose = { previewFile = null },
                onToast = { showToast(it) }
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
                onCreated = { showToast("Share link ready") }
            )
        }
        V6ToastHost(state = toastState, reduced = reduced, font = font)
        V6SheetHost(controller = sheet, maxHeight = 620.dp, font = font, reduced = reduced)
    }
}

@Composable
private fun AutoBackupToggle(on: Boolean, font: FontFamily, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (on) V6Color.Sage.copy(alpha = 0.14f) else Color.Transparent)
            .border(1.dp, if (on) V6Color.Sage.copy(alpha = 0.5f) else V6Color.LineBtn, RoundedCornerShape(99.dp))
            .clickable { onChange(!on) }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Auto backup",
            style = authText(font, 12, bold = on),
            color = if (on) V6Color.Sage else V6Color.Mute
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .width(32.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (on) V6Color.Sage else Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                Modifier
                    .align(if (on) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(2.dp)
                    .size(14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) V6Color.CtaInk else V6Color.Mute)
            )
        }
    }
}

@Composable
private fun MediaTile(
    name: String,
    kind: String,
    pending: Boolean,
    imageBytes: ByteArray?,
    index: Int,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val appear = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) {
            kotlinx.coroutines.delay((index.coerceAtMost(18)) * 32L)
            appear.animateTo(1f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }
    val tint = when (kind) {
        "image" -> Color(0xFF93D3C3)
        "video" -> Color(0xFFC3B5E3)
        "audio" -> Color(0xFFE6C98F)
        else -> Color(0xFFC9CECB)
    }
    Column(
        modifier
            .aspectRatio(0.92f)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.14f), Color(0xFF141614))
                )
            )
            .border(1.dp, Color(0xFF222522), RoundedCornerShape(18.dp))
            .graphicsLayer {
                alpha = appear.value
                scaleX = 0.92f + 0.08f * appear.value
                scaleY = 0.92f + 0.08f * appear.value
            }
            .clickable { onClick() }
            .padding(8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (imageBytes != null) {
                PlatformImage(
                    bytes = imageBytes,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                PebbleFileIcon(name, 38.dp)
            }
            if (kind == "video") {
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    V6Icon(PlayIcon, V6Color.Ink, 12.dp)
                }
            }
            if (pending) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(V6Color.Sage),
                    contentAlignment = Alignment.Center
                ) {
                    V6Icon(UploadIcon, V6Color.CtaInk, 11.dp)
                }
            }
        }
        Text(
            name,
            style = authText(font, 9),
            color = if (pending) V6Color.Mute else V6Color.Ink,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 5.dp)
        )
    }
}
