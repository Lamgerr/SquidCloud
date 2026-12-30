package live.squidcloud.app.screens

import live.squidcloud.app.screens.preview.PreviewModal
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import live.squidcloud.app.components.SnapshotThumb
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ArrowUpDownIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.BellIcon
import live.squidcloud.app.components.icons.ChevronRightIcon
import live.squidcloud.app.components.icons.CircleCheckIcon
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.EyeIcon
import live.squidcloud.app.components.icons.FolderInputIcon
import live.squidcloud.app.components.icons.FolderPlusIcon
import live.squidcloud.app.components.icons.HouseFillIcon
import live.squidcloud.app.components.icons.HouseIcon
import live.squidcloud.app.components.icons.ImageIcon
import live.squidcloud.app.components.icons.PebbleFolderGlyph
import live.squidcloud.app.components.icons.PebbleIconStyle
import live.squidcloud.app.components.icons.InboxFillIcon
import live.squidcloud.app.components.icons.InboxIcon
import live.squidcloud.app.components.icons.InfoIcon
import live.squidcloud.app.components.icons.LinkIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.LockKeyholeOpenIcon
import live.squidcloud.app.components.icons.MoreVerticalIcon
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.components.icons.PebbleFolderGlyph
import live.squidcloud.app.components.icons.PlusIcon
import live.squidcloud.app.components.icons.SearchIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.SlidersIcon
import live.squidcloud.app.components.icons.Trash2FillIcon
import live.squidcloud.app.components.icons.Trash2Icon
import live.squidcloud.app.components.icons.UploadIcon
import live.squidcloud.app.components.icons.UsersFillIcon
import live.squidcloud.app.components.icons.UsersIcon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.DocumentPicker
import live.squidcloud.app.data.DownloadManager
import live.squidcloud.app.data.DownloadState
import live.squidcloud.app.data.DownloadTask
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.FileRequest
import live.squidcloud.app.data.FolderItem
import live.squidcloud.app.data.AppPrefs
import live.squidcloud.app.data.MediaBackup
import live.squidcloud.app.data.requestMediaAccess
import live.squidcloud.app.data.Res54
import live.squidcloud.app.data.ShareLink
import live.squidcloud.app.data.SignalItem
import live.squidcloud.app.data.SharedFileInfo
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.SquidApiException
import live.squidcloud.app.data.UploadManager
import live.squidcloud.app.data.UploadState
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.UploadTask
import live.squidcloud.app.data.performHaptic
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.Workspace
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.nowEpochMs
import live.squidcloud.app.data.openUrl
import live.squidcloud.app.data.nowEpochSec
import live.squidcloud.app.data.pendingSharedFiles
import live.squidcloud.app.data.prefersReducedMotion
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.shareText

private enum class DashTab { Files, Shared, Requests, Trash }

private const val PAGE_SIZE = 60

private enum class SortOrder(val label: String) {
    Newest("Newest first"),
    Oldest("Oldest first"),
    NameAZ("Name A–Z"),
    NameZA("Name Z–A"),
    Largest("Largest first"),
    Smallest("Smallest first")
}

/**
 * Dashboard rebuilt from mobile references/sqc-dashboard.html and wired to
 * the same backend as src/pages/Dashboard.tsx (+ FilesPage / TrashTab /
 * SharedView / ManageFileRequests): workspaces, files/folders (PostgREST
 * with workspace scope), trash RPCs, share links, file requests, vault
 * lock/unlock, and the add / item sheets with the floating five-button dock.
 */
@Composable
fun DashboardScreen(
    api: SquidApi,
    session: AuthSession,
    modifier: Modifier = Modifier,
    publicAppUrl: String = "https://squidcloud.vercel.app",
    onOpenAccount: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val reduced = remember { prefersReducedMotion() }
    val font = remember { authFontFamily() }
    val toast = remember { V6ToastState() }
    val sheet = remember { V6SheetController(scope, toast, reduced) }

    var tab by remember { mutableStateOf(DashTab.Files) }
    var workspaces by remember { mutableStateOf<List<Workspace>>(emptyList()) }
    var activeWorkspaceId by remember { mutableStateOf<String?>(null) }
    var workspaceReady by remember { mutableStateOf(false) }
    var folderPath by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var findMode by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(SortOrder.Newest) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var files by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var folders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var filesHasMore by remember { mutableStateOf(false) }
    var filesLoadingMore by remember { mutableStateOf(false) }
    var filesOffset by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var reloadTick by remember { mutableStateOf(0) }
    var storageBytes by remember { mutableStateOf(0L) }
    var vaultTick by remember { mutableStateOf(0) }
    val publishedSites = remember { mutableStateMapOf<String, live.squidcloud.app.data.SitePublication?>() }

    var shares by remember { mutableStateOf<List<ShareLink>>(emptyList()) }
    var sharesLoading by remember { mutableStateOf(false) }
    var requests by remember { mutableStateOf<List<FileRequest>>(emptyList()) }
    var requestsLoading by remember { mutableStateOf(false) }
    var trash by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var trashLoading by remember { mutableStateOf(false) }
    var sharedQueue by remember { mutableStateOf<List<SharedFileInfo>>(emptyList()) }
    var signals by remember { mutableStateOf<List<SignalItem>>(emptyList()) }
    var signalsLoading by remember { mutableStateOf(false) }

    var mediaOpen by remember { mutableStateOf(false) }
    var previewTarget by remember { mutableStateOf<FileItem?>(null) }
    var shareTarget by remember { mutableStateOf<ShareTarget?>(null) }
    var showUploadDone by remember { mutableStateOf(false) }
    var showUploadFailed by remember { mutableStateOf(false) }
    var seenCompletion by remember { mutableStateOf(UploadManager.completedTick) }
    var seenFailure by remember { mutableStateOf(UploadManager.tasks.count { it.state == UploadState.Failed }) }
    var dockVisible by remember { mutableStateOf(true) }
    val scrollState = rememberScrollState()

    var folderNameInput by remember { mutableStateOf("") }
    var requestTitleInput by remember { mutableStateOf("") }
    var vaultPwInput by remember { mutableStateOf("") }
    var workspaceNameInput by remember { mutableStateOf("") }

    val vaultUnlocked = if (vaultTick >= 0) VaultSession.isUnlocked else false

    fun unlockVaultSheet(afterUnlock: () -> Unit = {}) {
        vaultPwInput = ""
        sheet.open(
            V6SheetSpec(
                title = "Unlock vault",
                okText = "Unlock",
                check = {
                    when {
                        vaultPwInput.isBlank() -> "Enter your password"
                        vaultPwInput.length < 8 -> "Use at least 8 characters"
                        else -> null
                    }
                },
                apply = {
                    val meta = api.getVaultMeta(session)
                    if (meta == null) {
                        api.createVault(session, vaultPwInput)
                        vaultTick++
                        toast.show("Vault created and unlocked")
                    } else {
                        val ok = api.unlockVaultWithPassword(session, vaultPwInput)
                        if (!ok) throw SquidApiException("Incorrect vault password")
                        vaultTick++
                        toast.show("Vault unlocked")
                    }
                    afterUnlock()
                },
                content = { V6Field("Vault password", vaultPwInput, { vaultPwInput = it }, font, password = true) }
            )
        )
    }

    fun loadSignals() {
        if (signalsLoading) return
        signalsLoading = true
        scope.launchIfActive {
            signals = runSuspendCatching { api.listSignals(session) }.getOrDefault(signals)
            signalsLoading = false
        }
    }

    fun openSignal(signal: SignalItem) {
        if (signal.readAt == null) {
            signals = signals.map { if (it.id == signal.id) it.copy(readAt = "now") else it }
            scope.launchIfActive { runCatching { api.markSignalRead(session, signal.id) } }
        }
        val link = signal.link
        if (!link.isNullOrBlank()) {
            sheet.close()
            openUrl(if (link.startsWith("http")) link else publicAppUrl + link)
        }
    }

    fun signalsSheet() {
        loadSignals()
        sheet.open(
            V6SheetSpec(
                title = "Signals",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (signalsLoading) "Checking for signals…" else
                                    if (signals.isEmpty()) "No signals yet" else
                                        "${signals.count { it.readAt == null }} unread · ${signals.size} total",
                                style = authText(font, 11),
                                color = V6Color.Mute
                            )
                            Spacer(Modifier.weight(1f))
                            if (signals.any { it.readAt == null }) {
                                Text(
                                    "Mark all read",
                                    style = authText(font, 11, bold = true),
                                    color = V6Color.Sage,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .clickable {
                                            signals = signals.map { it.copy(readAt = "now") }
                                            scope.launchIfActive {
                                                runCatching { api.markAllSignalsRead(session) }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (signals.isEmpty() && !signalsLoading) {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 30.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                                        .background(V6Color.Row),
                                    contentAlignment = Alignment.Center
                                ) { V6Icon(BellIcon, V6Color.Mute, 21.dp) }
                                Spacer(Modifier.height(12.dp))
                                Text("Shares, views and downloads land here.",
                                    style = authText(font, 12), color = V6Color.Mute)
                            }
                        }
                        signals.forEach { signal ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (signal.readAt == null) V6Color.Row else Color.Transparent)
                                    .clickable { openSignal(signal) }
                                    .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    Modifier.padding(top = 5.dp).width(3.dp).height(30.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(
                                            when (signal.severity) {
                                                "urgent" -> SquidColor.Danger
                                                "warning" -> V6Color.Sage
                                                else -> V6Color.Mute
                                            }
                                        )
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(signal.title, style = authText(font, 13, bold = true),
                                            color = V6Color.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f))
                                        Text(relativeTime(signal.createdAt), style = authText(font, 9),
                                            color = V6Color.Mute)
                                    }
                                    signal.body?.takeIf { it.isNotBlank() }?.let {
                                        Spacer(Modifier.height(3.dp))
                                        Text(it, style = authText(font, 11), color = V6Color.Mute,
                                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        SignalChip(signal.serviceId, font)
                                        if (signal.type.isNotBlank()) SignalChip(signal.type.replace('_', ' '), font)
                                    }
                                }
                                Box(
                                    Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            signals = signals.filterNot { it.id == signal.id }
                                            scope.launchIfActive {
                                                runCatching { api.clearSignal(session, signal.id) }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) { V6Icon(XIcon, V6Color.Mute, 13.dp) }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            )
        )
    }

    LaunchedEffect(session) {
        runSuspendCatching { api.listWorkspaces(session) }
            .onSuccess { list ->
                workspaces = list
                if (activeWorkspaceId == null) {
                    activeWorkspaceId = (list.firstOrNull { it.isDefault } ?: list.firstOrNull())?.id
                }
            }
        sharedQueue = runSuspendCatching { pendingSharedFiles() }.getOrDefault(emptyList())
    }

    LaunchedEffect(session.userId) {
        while (true) {
            signals = runSuspendCatching { api.listSignals(session) }.getOrDefault(signals)
            delay(60_000)
        }
    }

    LaunchedEffect(sharedQueue) {
        val queued = sharedQueue
        if (queued.isNotEmpty()) {
            if (!VaultSession.isUnlocked) {
                unlockVaultSheet {
                    UploadManager.enqueue(api, session, activeWorkspaceId, folderPath.ifBlank { null }, queued)
                    sharedQueue = emptyList()
                    toast.show("Uploading ${queued.size} shared file${if (queued.size == 1) "" else "s"}")
                }
                return@LaunchedEffect
            }
            UploadManager.enqueue(api, session, activeWorkspaceId, folderPath.ifBlank { null }, queued)
            sharedQueue = emptyList()
            toast.show("Uploading ${queued.size} shared file${if (queued.size == 1) "" else "s"}")
        }
    }

    LaunchedEffect(UploadManager.completedTick) {
        if (UploadManager.completedTick != seenCompletion) {
            seenCompletion = UploadManager.completedTick
            reloadTick++
            if (!UploadManager.active) toast.show("Upload complete")
        }
    }

    LaunchedEffect(UploadManager.lastCompletedAt) {
        if (UploadManager.lastCompletedAt > 0) {
            showUploadDone = true
            performHaptic(HapticKind.Success)
            delay(2_600)
            showUploadDone = false
        }
    }

    LaunchedEffect(UploadManager.tasks) {
        val failures = UploadManager.tasks.count { it.state == UploadState.Failed }
        if (failures > seenFailure) {
            seenFailure = failures
            showUploadFailed = true
            performHaptic(HapticKind.Error)
            delay(3_200)
            showUploadFailed = false
        } else if (failures == 0) {
            seenFailure = 0
        }
    }

    LaunchedEffect(VaultSession.isUnlocked, session.userId) {
        if (VaultSession.isUnlocked) {
            live.squidcloud.app.data.FileSnapshotStore.load(api, session)
        }
    }

    LaunchedEffect(tab) {
        scrollState.scrollTo(0)
        dockVisible = true
    }

    LaunchedEffect(scrollState) {
        var last = 0
        snapshotFlow { scrollState.value }.collect { y ->
            if (y <= 8) dockVisible = true
            else if (y > last + 8) dockVisible = false
            else if (y < last - 8) dockVisible = true
            last = y
        }
    }


    LaunchedEffect(session, activeWorkspaceId, folderPath, tab, reloadTick) {
        when (tab) {
            DashTab.Files -> {
                loading = true
                files = emptyList()
                folders = emptyList()
                filesOffset = 0
                filesHasMore = false
                // First paint is one small page. Shares/storage load afterwards
                // so a slow aggregate query cannot hold the file list hostage.
                runSuspendCatching {
                    api.listFolders(session, folderPath.ifBlank { null }, activeWorkspaceId)
                }.onSuccess { folders = it }
                    .onFailure { toast.show(it.message ?: "Failed to load folders") }
                runSuspendCatching {
                    api.listFilesPage(session, folderPath.ifBlank { null }, activeWorkspaceId, PAGE_SIZE + 1, 0)
                }.onSuccess { page ->
                    files = page.take(PAGE_SIZE)
                    filesHasMore = page.size > PAGE_SIZE
                    filesOffset = files.size
                }.onFailure { toast.show(it.message ?: "Failed to load files") }
                loading = false
                runSuspendCatching { api.listShares(session) }.onSuccess { shares = it }
                runSuspendCatching { api.getStorageUsage(session) }.onSuccess { storageBytes = it.first }
            }
            DashTab.Shared -> {
                sharesLoading = true
                runSuspendCatching { api.listShares(session) }
                    .onSuccess { shares = it }
                    .onFailure { toast.show(it.message ?: "Failed to load shared links") }
                sharesLoading = false
            }
            DashTab.Requests -> {
                requestsLoading = true
                runSuspendCatching { api.listFileRequests(session) }
                    .onSuccess { requests = it }
                    .onFailure { toast.show(it.message ?: "Failed to load file requests") }
                requestsLoading = false
            }
            DashTab.Trash -> {
                trashLoading = true
                runSuspendCatching { api.listTrash(session, activeWorkspaceId) }
                    .onSuccess { trash = it }
                    .onFailure { toast.show(it.message ?: "Failed to load trash") }
                trashLoading = false
            }
        }
    }

    LaunchedEffect(session.userId, activeWorkspaceId, workspaceReady) {
        if (!AppPrefs.getBool("media_auto_backup")) return@LaunchedEffect
        if (!workspaceReady) return@LaunchedEffect
        requestMediaAccess { granted ->
            if (!granted) return@requestMediaAccess
            scope.launchIfActive {
                runSuspendCatching { MediaBackup.enqueuePending(api, session, activeWorkspaceId) }
                    .onSuccess { count ->
                        if (count > 0) toast.show("Backing up $count media item${if (count == 1) "" else "s"}")
                    }
            }
        }
    }

    val q = query.trim()
    val visibleFolders = remember(folders, q, sortOrder) {
        val base = if (q.isBlank()) folders else folders.filter { it.name.contains(q, ignoreCase = true) }
        when (sortOrder) {
            SortOrder.NameAZ -> base.sortedBy { it.name.lowercase() }
            SortOrder.NameZA -> base.sortedByDescending { it.name.lowercase() }
            SortOrder.Oldest -> base.sortedBy { it.createdAt }
            else -> base.sortedByDescending { it.createdAt }
        }
    }
    val visibleFiles = remember(files, q, sortOrder) {
        val base = if (q.isBlank()) files else files.filter { it.name.contains(q, ignoreCase = true) }
        when (sortOrder) {
            SortOrder.NameAZ -> base.sortedBy { it.name.lowercase() }
            SortOrder.NameZA -> base.sortedByDescending { it.name.lowercase() }
            SortOrder.Oldest -> base.sortedBy { it.createdAt }
            SortOrder.Largest -> base.sortedByDescending { it.sizeBytes }
            SortOrder.Smallest -> base.sortedBy { it.sizeBytes }
            else -> base.sortedByDescending { it.createdAt }
        }
    }

    fun copyLink(value: String, message: String) {
        copyToClipboard(value)
        toast.show(message)
    }

    fun openFolder(folder: FolderItem) {
        val path = folder.path.ifBlank {
            listOf(folderPath, folder.name).filter { it.isNotBlank() }.joinToString("/")
        }
        folderPath = path
        query = ""
        selected = emptySet()
    }

    fun goUp() {
        val parts = folderPath.split("/").filter { it.isNotBlank() }
        folderPath = parts.dropLast(1).joinToString("/")
        query = ""
        selected = emptySet()
    }

    fun loadMoreFiles() {
        if (filesLoadingMore || !filesHasMore) return
        filesLoadingMore = true
        scope.launchIfActive {
            runSuspendCatching {
                api.listFilesPage(
                    session,
                    folderPath.ifBlank { null },
                    activeWorkspaceId,
                    PAGE_SIZE + 1,
                    filesOffset
                )
            }.onSuccess { page ->
                files = files + page.take(PAGE_SIZE)
                filesOffset += page.take(PAGE_SIZE).size
                filesHasMore = page.size > PAGE_SIZE
            }.onFailure { toast.show(it.message ?: "Could not load more files") }
            filesLoadingMore = false
        }
    }

    fun toggleSelect(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun startUpload() {
        sheet.close()
        if (!VaultSession.isUnlocked) {
            unlockVaultSheet { startUpload() }
            return
        }
        DocumentPicker.launch { picked ->
            if (picked.isNotEmpty()) {
                UploadManager.enqueue(
                    api = api,
                    session = session,
                    workspaceId = activeWorkspaceId,
                    folderPath = folderPath.ifBlank { null },
                    items = picked
                )
                toast.show("Uploading ${picked.size} file${if (picked.size == 1) "" else "s"}")
            }
        }
    }

    fun downloadFile(file: FileItem) {
        DownloadManager.start(api, session, file) { ok, message ->
            toast.show(if (ok) "Saved to Downloads" else (message ?: "Download failed"))
        }
    }

    fun openShare(file: FileItem) {
        shareTarget = ShareTarget(
            id = file.id,
            name = file.name,
            isFolder = file.isFolder,
            type = file.type,
            sizeBytes = file.sizeBytes
        )
    }

    fun shareFile(file: FileItem) {
        if (!file.isFolder && Res54.requiresVault(file) && !VaultSession.isUnlocked) {
            unlockVaultSheet { openShare(file) }
            return
        }
        openShare(file)
    }

    fun iconColourSheet() {
        sheet.open(
            V6SheetSpec(
                title = "File icon colour",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Folders and file art follow this colour on this device.",
                            style = authText(font, 12), color = V6Color.Mute
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PebbleFolderGlyph(42.dp)
                            Column(Modifier.weight(1f)) {
                                Text(PebbleIconStyle.label, style = authText(font, 15, bold = true), color = V6Color.Ink)
                                Text("Tap a swatch to apply", style = authText(font, 11), color = V6Color.Mute)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            (PebbleIconStyle.palettes.take(5)).forEach { p ->
                                Box(
                                    Modifier.size(42.dp)
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(p.base)
                                        .clickable { PebbleIconStyle.set(p.key) },
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            (PebbleIconStyle.palettes.drop(5)).forEach { p ->
                                Box(
                                    Modifier.size(42.dp)
                                        .clip(RoundedCornerShape(percent = 50))
                                        .background(p.base)
                                        .clickable { PebbleIconStyle.set(p.key) },
                                )
                            }
                        }
                        OptionRow(
                            glyph = { PebbleFolderGlyph(40.dp, color = "green") },
                            title = "Natural artwork",
                            sub = "Keep the original multi-colour Pebble files",
                            font = font,
                            reduced = reduced
                        ) {
                            PebbleIconStyle.set("natural")
                        }
                    }
                }
            )
        )
    }

    fun profileSheet() {
        val initial = (session.fullName.ifBlank { null } ?: session.email)
            .firstOrNull()?.uppercase() ?: "A"
        sheet.open(
            V6SheetSpec(
                title = "Profile",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(V6Color.Ink),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(initial, style = authText(font, 22, bold = true), color = Color.Black)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    session.fullName.ifBlank { "SquidCloud user" },
                                    style = authText(font, 17, bold = true),
                                    color = V6Color.Ink,
                                    maxLines = 1
                                )
                                Text(
                                    session.email,
                                    style = authText(font, 12),
                                    color = V6Color.Mute,
                                    maxLines = 1
                                )
                            }
                        }
                        OptionRow(
                            icon = ImageIcon,
                            title = "Backup",
                            sub = if (UploadManager.active) "Backing up · ${UploadManager.progress}%" else "Photos, videos & files",
                            font = font,
                            reduced = reduced,
                            badgeColor = V6Color.Sage
                        ) {
                            sheet.close()
                            mediaOpen = true
                        }
                        OptionRow(
                            glyph = { PebbleFolderGlyph(40.dp) },
                            title = "File icon colour",
                            sub = PebbleIconStyle.label,
                            font = font,
                            reduced = reduced
                        ) {
                            sheet.close()
                            iconColourSheet()
                        }
                        OptionRow(
                            icon = SlidersIcon,
                            title = "Settings",
                            sub = "Account, security & vault",
                            font = font,
                            reduced = reduced
                        ) {
                            sheet.close()
                            onOpenAccount()
                        }
                    }
                }
            )
        )
    }

    fun newFolderSheet() {
        folderNameInput = ""
        sheet.open(
            V6SheetSpec(
                title = "New folder",
                okText = "Save",
                check = { if (folderNameInput.isBlank()) "Name the folder" else null },
                apply = {
                    api.createFolder(session, folderNameInput.trim(), folderPath.ifBlank { null }, activeWorkspaceId)
                    toast.show("Folder created")
                    reloadTick++
                },
                content = { V6Field("Folder name", folderNameInput, { folderNameInput = it }, font) }
            )
        )
    }

    fun newWorkspaceSheet() {
        workspaceNameInput = ""
        sheet.open(
            V6SheetSpec(
                title = "New workspace",
                okText = "Save",
                check = { if (workspaceNameInput.isBlank()) "Workspace name required" else null },
                apply = {
                    val created = api.createWorkspace(session, workspaceNameInput.trim())
                    workspaces = workspaces + created
                    activeWorkspaceId = created.id
                    folderPath = ""
                    query = ""
                    selected = emptySet()
                    toast.show("Workspace created")
                    reloadTick++
                },
                content = { V6Field("Name", workspaceNameInput, { workspaceNameInput = it }, font) }
            )
        )
    }

    fun workspaceSheet() {
        sheet.open(
            V6SheetSpec(
                title = "Workspaces",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        workspaces.forEach { ws ->
                            OptionRow(
                                icon = UsersIcon,
                                title = ws.name,
                                font = font,
                                reduced = reduced,
                                badgeColor = if (ws.id == activeWorkspaceId) V6Color.Sage else V6Color.Ink
                            ) {
                                if (ws.id != activeWorkspaceId) {
                                    activeWorkspaceId = ws.id
                                    folderPath = ""
                                    query = ""
                                    selected = emptySet()
                                    findMode = false
                                    reloadTick++
                                }
                                sheet.close()
                            }
                        }
                        OptionRow(
                            icon = FolderPlusIcon,
                            title = "New workspace",
                            font = font,
                            reduced = reduced
                        ) { newWorkspaceSheet() }
                    }
                }
            )
        )
    }

    fun addSheet() {
        sheet.open(
            V6SheetSpec(
                title = "Add",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OptionRow(
                            icon = UploadIcon,
                            title = "Upload files",
                            sub = "From this device · chunked + encrypted",
                            font = font,
                            reduced = reduced,
                            badgeColor = V6Color.Sage
                        ) { startUpload() }
                        OptionRow(
                            icon = FolderPlusIcon,
                            title = "New folder",
                            font = font,
                            reduced = reduced
                        ) { newFolderSheet() }
                    }
                }
            )
        )
    }

    fun toggleVault() {
        if (VaultSession.isUnlocked) {
            VaultSession.lock()
            vaultTick++
            toast.show("Vault locked")
        } else {
            unlockVaultSheet()
        }
    }

    fun openPreview(file: FileItem) {
        sheet.close()
        if (live.squidcloud.app.data.Res54.requiresVault(file) && !live.squidcloud.app.data.VaultSession.isUnlocked) {
            unlockVaultSheet { previewTarget = file }
        } else {
            previewTarget = file
        }
    }

    fun showFileDetails(file: FileItem) {
        sheet.open(
            V6SheetSpec(
                title = file.name,
                showOk = false,
                cancelText = "Close",
                content = {
                    Column {
                        val lines = listOfNotNull(
                            if (file.sizeBytes > 0) formatBytes(file.sizeBytes) else null,
                            file.type.takeIf { it.isNotBlank() },
                            "Folder: ${file.parentFolder?.takeIf { it.isNotBlank() } ?: "My files"}",
                            if (file.encrypted) "Encrypted" else "Not encrypted",
                            relativeTime(file.createdAt).takeIf { it.isNotBlank() }?.let { "Added $it" }
                        )
                        lines.forEach { line ->
                            Text(
                                line,
                                style = authText(font, 15),
                                color = V6Color.Mute,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                }
            )
        )
    }

    fun showFolderDetails(folder: FolderItem) {
        sheet.open(
            V6SheetSpec(
                title = folder.name,
                showOk = false,
                cancelText = "Close",
                content = {
                    Column {
                        listOfNotNull(
                            "Folder",
                            "Path: ${folder.path.ifBlank { folder.name }}",
                            relativeTime(folder.createdAt).takeIf { it.isNotBlank() }?.let { "Added $it" }
                        ).forEach { line ->
                            Text(
                                line,
                                style = authText(font, 15),
                                color = V6Color.Mute,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                }
            )
        )
    }

    fun moveFileSheet(file: FileItem) {
        scope.launchIfActive {
            val allFolders = runSuspendCatching { api.listAllFolders(session, activeWorkspaceId) }.getOrDefault(emptyList())
            sheet.open(
                V6SheetSpec(
                    title = "Move to",
                    showOk = false,
                    cancelText = "Close",
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OptionRow(
                                glyph = { PebbleFolderGlyph(46.dp) },
                                title = "My files",
                                font = font,
                                reduced = reduced,
                                untinted = true
                            ) {
                                sheet.close()
                                scope.launchIfActive {
                                    runSuspendCatching { api.moveFile(session, file.id, null) }
                                        .onSuccess { toast.show("Moved"); reloadTick++ }
                                        .onFailure { toast.show(it.message ?: "Move failed") }
                                }
                            }
                            allFolders.forEach { folder ->
                                OptionRow(
                                    glyph = { PebbleFolderGlyph(46.dp) },
                                    title = folder.name,
                                    font = font,
                                    reduced = reduced,
                                    untinted = true
                                ) {
                                    sheet.close()
                                    scope.launchIfActive {
                                        val target = folder.path.ifBlank { folder.name }
                                        runSuspendCatching { api.moveFile(session, file.id, target) }
                                            .onSuccess { toast.show("Moved"); reloadTick++ }
                                            .onFailure { toast.show(it.message ?: "Move failed") }
                                    }
                                }
                            }
                        }
                    }
                )
            )
        }
    }

    fun sortSheet() {
        sheet.open(
            V6SheetSpec(
                title = "Sort files",
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SortOrder.entries.forEach { order ->
                            val selectedOrder = order == sortOrder
                            PressBox(
                                onClick = { sortOrder = order; sheet.close() },
                                reduced = reduced,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (selectedOrder) V6Color.Sage.copy(alpha = 0.16f) else V6Color.Row)
                                        .padding(horizontal = 16.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        order.label,
                                        style = authText(font, 15, bold = selectedOrder),
                                        color = if (selectedOrder) V6Color.Sage else V6Color.Ink,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (selectedOrder) V6Icon(CircleCheckIcon, V6Color.Sage, 20.dp)
                                }
                            }
                        }
                    }
                }
            )
        )
    }


    fun stopSharingSheet(share: ShareLink) {
        sheet.open(
            V6SheetSpec(
                title = share.name,
                okText = "Stop sharing",
                danger = true,
                apply = {
                    when {
                        share.kind == "folder" && !share.shareId.isNullOrBlank() -> api.deleteShare(session, share.shareId!!)
                        share.fileId != null -> api.revokeFileShare(session, share.fileId)
                        !share.shareId.isNullOrBlank() -> api.deleteShare(session, share.shareId!!)
                    }
                    shares = shares.filterNot { it.id == share.id }
                    toast.show("Link removed")
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val url = share.shareId?.takeIf { it.isNotBlank() }?.let { "$publicAppUrl/s/$it" }
                        if (url != null) {
                            OptionRow(
                                icon = LinkIcon,
                                title = "Copy link",
                                font = font,
                                reduced = reduced
                            ) { copyLink(url, "Link copied") }
                            OptionRow(
                                icon = Share2Icon,
                                title = "Share link",
                                font = font,
                                reduced = reduced
                            ) {
                                copyToClipboard(url)
                                shareText(url, share.name)
                                toast.show("Share sheet opened")
                            }
                        }
                        Text(
                            "Anyone with this link will lose access.",
                            style = authText(font, 13),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            )
        )
    }


    fun openItemSheet(file: FileItem) {
        val activeShare = shares.firstOrNull { it.fileId == file.id && it.active }
            ?: shares.firstOrNull { it.folderId == file.id && it.active }
        val isHtml = file.name.endsWith(".html", true) || file.name.endsWith(".htm", true)
        if (isHtml) {
            scope.launchIfActive {
                runSuspendCatching { api.getPublication(session, file.id) }
                    .onSuccess { publishedSites[file.id] = it }
            }
        }
        sheet.open(
            V6SheetSpec(
                title = file.name,
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OptionRow(
                            icon = EyeIcon,
                            title = "Preview",
                            font = font,
                            reduced = reduced
                        ) { openPreview(file) }
                        OptionRow(
                            icon = DownloadIcon,
                            title = "Download",
                            font = font,
                            reduced = reduced
                        ) {
                            sheet.close()
                            downloadFile(file)
                        }
                        OptionRow(
                            icon = FolderInputIcon,
                            title = "Move",
                            font = font,
                            reduced = reduced
                        ) { moveFileSheet(file) }
                        OptionRow(
                            icon = CircleCheckIcon,
                            title = "Select",
                            font = font,
                            reduced = reduced
                        ) {
                            selected = selected + file.id
                            sheet.close()
                        }
                        if (activeShare?.shareId != null) {
                            OptionRow(
                                icon = CopyIcon,
                                title = "Copy link",
                                sub = "Shared link is live",
                                font = font,
                                reduced = reduced
                            ) {
                                sheet.close()
                                copyLink("$publicAppUrl/s/${activeShare.shareId}", "Link copied")
                            }
                            OptionRow(
                                icon = Share2Icon,
                                title = "Manage share",
                                sub = "${activeShare.views} views · ${activeShare.downloads} downloads",
                                font = font,
                                reduced = reduced
                            ) { stopSharingSheet(activeShare) }
                            OptionRow(
                                icon = Trash2Icon,
                                title = "Stop sharing",
                                font = font,
                                reduced = reduced,
                                badgeColor = V6Color.Coral
                            ) {
                                sheet.close()
                                scope.launchIfActive {
                                    runSuspendCatching { api.revokeFileShare(session, file.id) }
                                        .onSuccess { toast.show("Sharing stopped"); reloadTick++ }
                                        .onFailure { toast.show(it.message ?: "Could not stop sharing") }
                                }
                            }
                        } else {
                            OptionRow(
                                icon = Share2Icon,
                                title = "Share link",
                                sub = if (file.shared) "Link already exists" else "Create a public link",
                                font = font,
                                reduced = reduced
                            ) {
                                sheet.close()
                                shareFile(file)
                            }
                        }
                        if (isHtml) {
                            val pub = publishedSites[file.id]
                            OptionRow(
                                icon = LinkIcon,
                                title = if (pub?.status == "live") "Manage published site" else "Publish as website",
                                sub = if (pub?.status == "live") pub.siteUrl else "Turn this HTML file into a site",
                                font = font,
                                reduced = reduced,
                                badgeColor = if (pub?.status == "live") V6Color.Sage else V6Color.Ink
                            ) {
                                sheet.close()
                                if (pub?.status == "live" && pub.siteUrl.isNotBlank()) {
                                    live.squidcloud.app.data.openUrl(pub.siteUrl)
                                } else {
                                    toast.show("Publish this file from the web dashboard")
                                    live.squidcloud.app.data.openUrl("$publicAppUrl/file/${file.id}")
                                }
                            }
                        }
                        OptionRow(
                            icon = InfoIcon,
                            title = "Details",
                            font = font,
                            reduced = reduced
                        ) { showFileDetails(file) }
                        OptionRow(
                            icon = Trash2Icon,
                            title = "Move to trash",
                            font = font,
                            reduced = reduced,
                            badgeColor = V6Color.Coral
                        ) {
                            sheet.close()
                            scope.launchIfActive {
                                runSuspendCatching { api.moveFileToTrash(session, file.id, folderPath.ifBlank { null }) }
                                    .onSuccess { toast.show("Moved to trash"); reloadTick++ }
                                    .onFailure { toast.show(it.message ?: "Failed to move to trash") }
                            }
                        }
                    }
                }
            )
        )
    }

    fun openFolderSheet(folder: FolderItem) {
        sheet.open(
            V6SheetSpec(
                title = folder.name,
                showOk = false,
                cancelText = "Close",
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OptionRow(
                            icon = CircleCheckIcon,
                            title = "Select",
                            font = font,
                            reduced = reduced
                        ) {
                            selected = selected + folder.id
                            sheet.close()
                        }
                        OptionRow(
                            icon = Share2Icon,
                            title = "Share link",
                            font = font,
                            reduced = reduced
                        ) {
                            sheet.close()
                            shareTarget = ShareTarget(
                                id = folder.id,
                                name = folder.name,
                                isFolder = true
                            )
                        }
                        OptionRow(
                            icon = InfoIcon,
                            title = "Details",
                            font = font,
                            reduced = reduced
                        ) { showFolderDetails(folder) }
                        OptionRow(
                            icon = Trash2Icon,
                            title = "Move to trash",
                            font = font,
                            reduced = reduced,
                            badgeColor = V6Color.Coral
                        ) {
                            sheet.close()
                            scope.launchIfActive {
                                runSuspendCatching { api.deleteFolder(session, folder.id) }
                                    .onSuccess { toast.show("Moved to trash"); reloadTick++ }
                                    .onFailure { toast.show(it.message ?: "Failed to delete folder") }
                            }
                        }
                    }
                }
            )
        )
    }

    fun bulkDelete() {
        val ids = selected
        if (ids.isEmpty()) return
        scope.launchIfActive {
            val failed = mutableListOf<String>()
            files.filter { it.id in ids }.forEach { file ->
                runSuspendCatching { api.moveFileToTrash(session, file.id, folderPath.ifBlank { null }) }
                    .onFailure { failed += file.name }
            }
            folders.filter { it.id in ids }.forEach { folder ->
                runSuspendCatching { api.deleteFolder(session, folder.id) }
                    .onFailure { failed += folder.name }
            }
            selected = emptySet()
            if (failed.isEmpty()) toast.show("Moved to trash")
            else toast.show("Could not move ${failed.size} item${if (failed.size == 1) "" else "s"}")
            reloadTick++
        }
    }

        fun newRequestSheet() {
        requestTitleInput = ""
        sheet.open(
            V6SheetSpec(
                title = "New file request",
                okText = "Save",
                check = { if (requestTitleInput.isBlank()) "Add a title" else null },
                apply = {
                    val created = api.createFileRequest(session, requestTitleInput.trim())
                    requests = runSuspendCatching { api.listFileRequests(session) }
                        .getOrElse { listOf(created) + requests }
                    toast.show("Request created")
                },
                content = { V6Field("Title", requestTitleInput, { requestTitleInput = it }, font) }
            )
        )
    }

    fun restoreSheet(file: FileItem) {
        sheet.open(
            V6SheetSpec(
                title = file.name,
                okText = "Restore",
                apply = {
                    api.restoreFromTrash(session, file.id)
                    trash = trash.filterNot { it.id == file.id }
                    toast.show("Restored")
                },
                content = {
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            "Files in trash are deleted permanently after 30 days.",
                            style = authText(font, 13),
                            color = V6Color.Mute
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp)
                                .clickable {
                                    scope.launchIfActive {
                                        runSuspendCatching { api.permanentlyDeleteFile(session, file.id) }
                                            .onSuccess {
                                                trash = trash.filterNot { it.id == file.id }
                                                toast.show("Deleted permanently")
                                                sheet.close()
                                            }
                                            .onFailure { toast.show(it.message ?: "Could not delete file") }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Delete forever",
                                style = authText(font, 15, bold = true),
                                color = V6Color.Coral,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            )
        )
    }

    if (mediaOpen) {
        MediaScreen(
            api = api,
            session = session,
            workspaceId = activeWorkspaceId,
            publicAppUrl = publicAppUrl,
            onBack = { mediaOpen = false },
            font = font,
            reduced = reduced,
            modifier = modifier
        )
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(V6Color.Bg)) {
        val rootMaxHeight = maxHeight
        val activeWorkspace = workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.firstOrNull()
        val workspaceName = activeWorkspace?.name?.ifBlank { "Personal" } ?: "Personal"
        val workspaceInitial = workspaceName.firstOrNull()?.uppercase() ?: "P"
        val userInitial = (session.fullName.ifBlank { null } ?: session.email).firstOrNull()?.uppercase() ?: "A"

        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = rootMaxHeight)
                        .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 116.dp)
                        .imePadding()
                ) {
                    Column(Modifier.fillMaxWidth().widthIn(max = 560.dp).align(Alignment.TopCenter)) {
                        // Header: workspace pill + bell + avatar.
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PressBox(
                                onClick = { workspaceSheet() },
                                reduced = reduced,
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(V6Color.Row)
                            ) {
                                Row(
                                    Modifier.padding(start = 5.dp, end = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(percent = 50))
                                            .background(V6Color.Sage),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(workspaceInitial, style = authText(font, 15, bold = true), color = Color.Black)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(workspaceName, style = authText(font, 15, bold = true), color = V6Color.Ink)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box {
                                    V6RoundButton(
                                        onClick = { signalsSheet() },
                                        reduced = reduced,
                                        description = if (signals.any { it.readAt == null })
                                            "Signals, ${signals.count { it.readAt == null }} unread" else "Signals",
                                        size = 44.dp
                                    ) {
                                        V6Icon(BellIcon, V6Color.Ink, 20.dp)
                                    }
                                    val unread = signals.count { it.readAt == null }
                                    if (unread > 0) {
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 2.dp, y = (-2).dp)
                                                .height(16.dp)
                                                .widthIn(min = 16.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(SquidColor.Danger)
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                if (unread > 99) "99+" else unread.toString(),
                                                style = authText(font, 8, bold = true),
                                                color = Color.Black
                                            )
                                        }
                                    }
                                }
                                AvatarRing(
                                    initial = userInitial,
                                    busy = UploadManager.backupActive,
                                    done = showUploadDone,
                                    failed = showUploadFailed || UploadManager.backupFailed,
                                    queued = UploadManager.tasks.any { it.backup && it.state == UploadState.Queued },
                                    progress = UploadManager.backupProgress,
                                    font = font,
                                    onClick = { profileSheet() }
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Spacer(Modifier.height(26.dp))

                        when (tab) {
                            DashTab.Files -> {
                                if (UploadManager.backupActive) {
                                    BackupStatusCard(font = font, reduced = reduced) { mediaOpen = true }
                                    Spacer(Modifier.height(18.dp))
                                }
                                if (folderPath.isBlank()) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Column {
                                            Text("Storage used", style = authText(font, 13), color = V6Color.Mute)
                                            val (value, unit) = storageDisplay(storageBytes)
                                            Row(verticalAlignment = Alignment.Bottom) {
                                                Text(
                                                    value,
                                                    style = authText(font, 46, bold = true).copy(lineHeight = 50.sp),
                                                    color = V6Color.Ink
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(unit, style = authText(font, 24), color = V6Color.Mute)
                                            }
                                        }
                                        PressBox(
                                            onClick = { toggleVault() },
                                            reduced = reduced,
                                            modifier = Modifier
                                                .padding(bottom = 8.dp)
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(if (vaultUnlocked) V6Color.Sage else V6Color.Row)
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                V6Icon(
                                                    if (vaultUnlocked) LockKeyholeOpenIcon else LockKeyholeIcon,
                                                    if (vaultUnlocked) V6Color.CtaInk else V6Color.Ink,
                                                    17.dp
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    if (vaultUnlocked) "Unlocked" else "Locked",
                                                    style = authText(font, 13, bold = true),
                                                    color = if (vaultUnlocked) V6Color.CtaInk else V6Color.Ink
                                                )
                                            }
                                        }
                                    }
                                }

                                // Section row: folder title / back-up + tools.
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp, bottom = 16.dp)
                                        .heightIn(min = 40.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (folderPath.isNotBlank()) {
                                        val currentName = folderPath.split("/").filter { it.isNotBlank() }.lastOrNull() ?: folderPath
                                        PressBox(onClick = { goUp() }, reduced = reduced) {
                                            Text(
                                                "‹ $currentName",
                                                style = authText(font, 18, bold = true),
                                                color = V6Color.Ink
                                            )
                                        }
                                    } else {
                                        Text("My files", style = authText(font, 18, bold = true), color = V6Color.Ink)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (selected.isNotEmpty()) {
                                            PressBox(onClick = { bulkDelete() }, reduced = reduced) {
                                                Text(
                                                    "Delete ${selected.size}",
                                                    style = authText(font, 15, bold = true),
                                                    color = V6Color.Ink,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                                )
                                            }
                                        } else {
                                            PressBox(
                                                onClick = {
                                                    findMode = !findMode
                                                    if (!findMode) query = ""
                                                },
                                                reduced = reduced,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(percent = 50))
                                                    .semantics { contentDescription = "Search" }
                                            ) {
                                                V6Icon(if (findMode) XIcon else SearchIcon, V6Color.Mute, 22.dp)
                                            }
                                            PressBox(
                                                onClick = { sortSheet() },
                                                reduced = reduced,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(percent = 50))
                                                    .semantics { contentDescription = "Sort" }
                                            ) {
                                                V6Icon(ArrowUpDownIcon, V6Color.Mute, 22.dp)
                                            }
                                        }
                                    }
                                }

                                if (findMode) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 16.dp)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(V6Color.Row)
                                            .padding(horizontal = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        V6Icon(SearchIcon, V6Color.Mute, 20.dp)
                                        Spacer(Modifier.width(10.dp))
                                        BasicTextField(
                                            value = query,
                                            onValueChange = { query = it },
                                            textStyle = authText(font, 15).copy(color = V6Color.Ink),
                                            singleLine = true,
                                            cursorBrush = SolidColor(V6Color.Ink),
                                            modifier = Modifier.weight(1f),
                                            decorationBox = { inner ->
                                                if (query.isEmpty()) {
                                                    Text("Search files", style = authText(font, 15), color = V6Color.Mute)
                                                }
                                                inner()
                                            }
                                        )
                                    }
                                }

                                if (UploadManager.tasks.isNotEmpty() || DownloadManager.tasks.isNotEmpty()) {
                                    val activeTasks = UploadManager.tasks.filter {
                                        !it.backup && (it.state == UploadState.Queued ||
                                            it.state == UploadState.Running || it.state == UploadState.Failed)
                                    }
                                    Column(
                                        Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        activeTasks.take(4).forEach { task ->
                                            UploadCard(task, font)
                                        }
                                        DownloadManager.tasks.take(4).forEach { task ->
                                            DownloadCard(task, font) {
                                                DownloadManager.start(
                                                    api, session,
                                                    FileItem(
                                                        id = task.fileId,
                                                        name = task.name,
                                                        type = task.mime,
                                                        sizeBytes = task.sizeBytes,
                                                        createdAt = ""
                                                    )
                                                ) { ok, message ->
                                                    toast.show(if (ok) "Saved to Downloads" else (message ?: "Download failed"))
                                                }
                                            }
                                        }
                                        val hidden = (activeTasks.size - 4).coerceAtLeast(0) +
                                            (DownloadManager.tasks.size - 4).coerceAtLeast(0)
                                        if (hidden > 0) {
                                            Text(
                                                "+$hidden more transfers · they keep running in the background",
                                                style = authText(font, 11),
                                                color = V6Color.Mute
                                            )
                                        }
                                    }
                                }

                                if (loading && visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                                    Text("Loading vault index…", style = authText(font, 13), color = V6Color.Mute)
                                } else if (visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                                    DashEmpty(
                                        glyph = { PebbleFolderGlyph(44.dp) },
                                        text = if (q.isNotBlank()) "No matches"
                                        else "This folder is empty. Tap the + button to add files.",
                                        font = font,
                                        untinted = true
                                    )
                                } else {
                                    if (visibleFolders.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            visibleFolders.chunked(2).forEach { pair ->
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    pair.forEach { folder ->
                                                        FolderCard(
                                                            folder = folder,
                                                            selectionMode = selected.isNotEmpty(),
                                                            isSelected = folder.id in selected,
                                                            font = font,
                                                            reduced = reduced,
                                                            modifier = Modifier.weight(1f),
                                                            onOpen = {
                                                                if (selected.isNotEmpty()) toggleSelect(folder.id)
                                                                else openFolder(folder)
                                                            },
                                                            onMore = { openFolderSheet(folder) },
                                                            onToggle = { toggleSelect(folder.id) }
                                                        )
                                                    }
                                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    if (visibleFiles.isNotEmpty()) {
                                        Column(Modifier.fillMaxWidth().padding(top = if (visibleFolders.isEmpty()) 0.dp else 4.dp)) {
                                            visibleFiles.forEach { file ->
                                                FileRow(
                                                    file = file,
                                                    selectionMode = selected.isNotEmpty(),
                                                    isSelected = file.id in selected,
                                                    font = font,
                                                    reduced = reduced,
                                                    onOpen = {
                                                        if (selected.isNotEmpty()) toggleSelect(file.id)
                                                        else openItemSheet(file)
                                                    },
                                                    onMore = { openItemSheet(file) },
                                                    onToggle = { toggleSelect(file.id) }
                                                )
                                            }
                                            if (filesHasMore && q.isBlank() && selected.isEmpty()) {
                                                PressBox(
                                                    onClick = { loadMoreFiles() },
                                                    reduced = reduced,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 10.dp)
                                                        .height(46.dp)
                                                        .clip(RoundedCornerShape(99.dp))
                                                        .background(V6Color.Row)
                                                ) {
                                                    Text(
                                                        if (filesLoadingMore) "Loading…" else "Load more files",
                                                        style = authText(font, 13, bold = true),
                                                        color = V6Color.Mute
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                            }

                            DashTab.Shared -> {
                                Text("Shared", style = authText(font, 32, bold = true), color = V6Color.Ink)
                                Text(
                                    "Links you have created.",
                                    style = authText(font, 15),
                                    color = V6Color.Mute,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                                )
                                if (sharesLoading) {
                                    Text("Loading shared links…", style = authText(font, 13), color = V6Color.Mute)
                                } else if (shares.isEmpty()) {
                                    DashEmpty(icon = LinkIcon, text = "Nothing shared yet", font = font)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        shares.forEach { share ->
                                            val expired = share.expiresAt?.let { iso ->
                                                val at = parseIsoMs(iso)
                                                at != null && at < nowEpochMs()
                                            } ?: false
                                            val sub = when {
                                                expired -> "Link expired"
                                                !share.active -> "Link paused"
                                                else -> "Link active"
                                            }
                                            V6Row(
                                                icon = LinkIcon,
                                                title = share.name,
                                                sub = sub,
                                                font = font,
                                                reduced = reduced,
                                                onClick = { stopSharingSheet(share) }
                                            )
                                        }
                                    }
                                }
                            }

                            DashTab.Requests -> {
                                Text("File requests", style = authText(font, 32, bold = true), color = V6Color.Ink)
                                Text(
                                    "Let anyone send you files through a link.",
                                    style = authText(font, 15),
                                    color = V6Color.Mute,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                                )
                                if (requestsLoading) {
                                    Text("Loading file requests…", style = authText(font, 13), color = V6Color.Mute)
                                } else if (requests.isEmpty()) {
                                    DashEmpty(icon = InboxIcon, text = "No file requests yet", font = font)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        requests.forEach { req ->
                                            V6Row(
                                                icon = InboxIcon,
                                                title = req.title,
                                                sub = if (req.isActive) "Active · /r/${req.slug}" else "Paused · /r/${req.slug}",
                                                font = font,
                                                reduced = reduced,
                                                onClick = {
                                                    if (req.slug.isNotBlank()) {
                                                        copyLink("$publicAppUrl/r/${req.slug}", "Request link copied")
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                V6PrimaryCta(
                                    text = "New request",
                                    font = font,
                                    reduced = reduced,
                                    onClick = { newRequestSheet() }
                                )
                            }

                            DashTab.Trash -> {
                                Text("Trash", style = authText(font, 32, bold = true), color = V6Color.Ink)
                                Text(
                                    "Restore files or delete them for good.",
                                    style = authText(font, 15),
                                    color = V6Color.Mute,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                                )
                                if (trashLoading) {
                                    Text("Loading trash…", style = authText(font, 13), color = V6Color.Mute)
                                } else if (trash.isEmpty()) {
                                    DashEmpty(icon = Trash2Icon, text = "Trash is empty", font = font)
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        trash.forEach { file ->
                                            val days = trashDaysLeft(file.deletedAt)
                                            PebblePillRow(
                                                glyph = { PebbleFileIcon(file.name, 46.dp) },
                                                title = file.name,
                                                sub = listOfNotNull(
                                                    formatBytes(file.sizeBytes).takeIf { file.sizeBytes > 0 },
                                                    "${days}d left"
                                                ).joinToString(" · "),
                                                font = font,
                                                reduced = reduced,
                                                onClick = { restoreSheet(file) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating five-button dock (Files / Shared / Add / Requests / Trash).
            val dockOffset by animateDpAsState(
                targetValue = if (dockVisible) 0.dp else 120.dp,
                animationSpec = tween(320, easing = VarE),
                label = "dock-offset"
            )
            val dockAlpha by animateFloatAsState(
                targetValue = if (dockVisible) 1f else 0f,
                animationSpec = tween(220, easing = VarE),
                label = "dock-alpha"
            )
            val dockIndex = when (tab) {
                DashTab.Files -> 0
                DashTab.Shared -> 1
                DashTab.Requests -> 3
                DashTab.Trash -> 4
            }
            val pillX by animateDpAsState(
                targetValue = 46.dp * dockIndex,
                animationSpec = tween(360, easing = VarE),
                label = "dock-pill"
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = dockOffset)
                    .graphicsLayer { alpha = dockAlpha }
                    .padding(bottom = 14.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xFF1B1D1B))
                        .padding(5.dp)
                ) {
                    Box(
                        Modifier
                            .offset(x = pillX)
                            .size(46.dp, 44.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DockButton(HouseIcon, tab == DashTab.Files, "Files", activeIcon = HouseFillIcon) {
                            tab = DashTab.Files
                            selected = emptySet()
                            findMode = false
                            scope.launchIfActive { scrollState.animateScrollTo(0) }
                        }
                        DockButton(UsersIcon, tab == DashTab.Shared, "Shared", activeIcon = UsersFillIcon) {
                            tab = DashTab.Shared
                            selected = emptySet()
                            findMode = false
                        }
                        DockButton(PlusIcon, false, "Add") { addSheet() }
                        DockButton(InboxIcon, tab == DashTab.Requests, "File requests", activeIcon = InboxFillIcon) {
                            tab = DashTab.Requests
                            selected = emptySet()
                            findMode = false
                        }
                        DockButton(Trash2Icon, tab == DashTab.Trash, "Trash", activeIcon = Trash2FillIcon) {
                            tab = DashTab.Trash
                            selected = emptySet()
                            findMode = false
                        }
                    }
                }
            }
        }

        V6SheetHost(controller = sheet, maxHeight = rootMaxHeight, font = font, reduced = reduced)
        previewTarget?.let { file ->
            val queue = visibleFiles.filterNot { it.isFolder }.ifEmpty { listOf(file) }
            PreviewModal(
                api = api,
                session = session,
                items = queue,
                initialIndex = queue.indexOfFirst { it.id == file.id }.coerceAtLeast(0),
                publicAppUrl = publicAppUrl,
                font = font,
                reduced = reduced,
                onClose = { previewTarget = null },
                onToast = { toast.show(it) }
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
                    reloadTick++
                    toast.show("Share link ready")
                }
            )
        }

        V6ToastHost(state = toast, reduced = reduced, font = font)
    }
}

@Composable
private fun FolderCard(
    folder: FolderItem,
    selectionMode: Boolean,
    isSelected: Boolean,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    PressBox(
        onClick = onOpen,
        reduced = reduced,
        modifier = modifier.clip(shape).background(V6Color.Row)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    if (isSelected) Modifier.border(2.dp, V6Color.Sage, shape) else Modifier
                )
                .padding(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                PebbleFolderGlyph(44.dp)
                if (selectionMode) {
                    PressBox(
                        onClick = onToggle, reduced = reduced,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(percent = 50)),
                    ) {
                        if (isSelected) V6Icon(CircleCheckIcon, V6Color.Sage, 24.dp)
                    }
                } else {
                    PressBox(
                        onClick = onMore, reduced = reduced,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(percent = 50)),
                    ) {
                        V6Icon(MoreVerticalIcon, V6Color.Mute, 20.dp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                folder.name,
                style = authText(font, 16, bold = true),
                color = V6Color.Ink,
                maxLines = 1
            )
            Text(
                if (folder.path.contains("/")) folder.path else "Folder",
                style = authText(font, 13),
                color = V6Color.Mute,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FileRow(
    file: FileItem,
    selectionMode: Boolean,
    isSelected: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    onToggle: () -> Unit
) {
    PressBox(
        onClick = onOpen,
        reduced = reduced,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SnapshotThumb(file, 46.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = authText(font, 16, bold = true),
                    color = V6Color.Ink,
                    maxLines = 1
                )
                Text(
                    listOfNotNull(
                        formatBytes(file.sizeBytes).takeIf { file.sizeBytes > 0 },
                        relativeTime(file.createdAt).takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    style = authText(font, 13),
                    color = V6Color.Mute,
                    maxLines = 1
                )
            }
            if (selectionMode) {
                PressBox(
                    onClick = onToggle, reduced = reduced,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(percent = 50)),
                ) {
                    if (isSelected) V6Icon(CircleCheckIcon, V6Color.Sage, 24.dp)
                }
            } else {
                PressBox(
                    onClick = onMore, reduced = reduced,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(percent = 50)),
                ) {
                    V6Icon(MoreVerticalIcon, V6Color.Mute, 20.dp)
                }
            }
        }
    }
}

@Composable
private fun PebblePillRow(
    glyph: @Composable () -> Unit,
    title: String,
    sub: String,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(V6Color.Row)
                .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                glyph()
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = authText(font, 16, bold = true), color = V6Color.Ink, maxLines = 1)
                    Text(sub, style = authText(font, 13), color = V6Color.Mute, maxLines = 1)
                }
                V6Icon(ChevronRightIcon, V6Color.Mute, 18.dp)
            }
        }
    }
}

@Composable
private fun OptionRow(
    glyph: (@Composable () -> Unit)? = null,
    icon: ImageVector? = null,
    title: String,
    sub: String = "",
    font: FontFamily,
    reduced: Boolean,
    badgeColor: Color = V6Color.Ink,
    untinted: Boolean = false,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(V6Color.Row)
                .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (glyph != null) {
                    glyph()
                } else if (untinted) {
                    Image(imageVector = icon!!, contentDescription = null, modifier = Modifier.size(46.dp))
                } else {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(badgeColor),
                        contentAlignment = Alignment.Center
                    ) {
                        V6Icon(icon!!, Color.Black, 22.dp)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = authText(font, 16, bold = true),
                        color = V6Color.Ink,
                        maxLines = 1
                    )
                    if (sub.isNotBlank()) {
                        Text(
                            sub,
                            style = authText(font, 12),
                            color = V6Color.Mute,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashEmpty(
    icon: ImageVector? = null,
    glyph: (@Composable () -> Unit)? = null,
    text: String,
    font: FontFamily,
    untinted: Boolean = false
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (glyph != null) {
            glyph()
        } else if (untinted) {
            Image(imageVector = icon!!, contentDescription = null, modifier = Modifier.size(44.dp))
        } else {
            V6Icon(icon!!, V6Color.Mute, 40.dp)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text,
            style = authText(font, 15),
            color = V6Color.Mute,
            textAlign = TextAlign.Center
        )
    }
}

private fun storageDisplay(bytes: Long): Pair<String, String> {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    if (index == 0) return "${bytes} B" to ""
    val tenths = (value * 10.0 + 0.5).toLong()
    return "${tenths / 10}.${tenths % 10}" to units[index]
}

private fun trashDaysLeft(deletedAt: String?): Int {
    val deletedMs = parseIsoMs(deletedAt) ?: return 30
    val expiresAt = deletedMs + 30L * 86_400_000L
    val remaining = expiresAt - nowEpochMs()
    if (remaining <= 0) return 0
    return ((remaining + 86_400_000L - 1) / 86_400_000L).toInt()
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}

@Composable
private fun SignalChip(text: String, font: FontFamily) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(
            text.replace('_', ' ').uppercase(),
            style = authText(font, 7, bold = true),
            color = V6Color.Mute,
            maxLines = 1
        )
    }
}

/** Compact relative time ("4d ago") like the web list rows. */
internal fun relativeTime(iso: String?): String {
    val epochMs = parseIsoMs(iso) ?: return ""
    val diffSec = (nowEpochSec() - epochMs / 1000).coerceAtLeast(0)
    return when {
        diffSec < 60 -> "now"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        diffSec < 86400 * 30 -> "${diffSec / 86400}d ago"
        else -> "${diffSec / (86400 * 30)}mo ago"
    }
}

/** Minimal ISO-8601 parser for PostgREST timestamps ("2026-12-27T09:12:00Z"). */
internal fun parseIsoMs(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    val date = iso.take(10).split("-").mapNotNull { it.toIntOrNull() }
    if (date.size != 3) return null
    val timeParts = iso.getOrNull(11)?.let { iso.substring(11) } ?: "00:00:00"
    val time = timeParts.take(8).split(":").mapNotNull { it.toIntOrNull() }
    val (h, m, s) = listOf(time.getOrElse(0) { 0 }, time.getOrElse(1) { 0 }, time.getOrElse(2) { 0 })
    // Days since epoch via proleptic Gregorian civil-date algorithm (Hinnant).
    val y = date[0]; val mo = date[1]; val d = date[2]
    var yy = y
    yy -= if (mo <= 2) 1 else 0
    val era = if (yy >= 0) yy else yy - 399
    val yoe = era / 400 // not exact for negatives; dates here are 20xx, fine
    val mp = (mo + 9) % 12
    val doy = (153 * mp + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    val days = era * 146097L + doe - 719468L
    return (((days * 24 + h) * 60 + m) * 60 + s) * 1000
}


@Composable
private fun UploadCard(task: UploadTask, font: FontFamily) {
    val failed = task.state == UploadState.Failed
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(V6Color.Row)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PebbleFileIcon(task.name, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.name,
                style = authText(font, 13, bold = true),
                color = V6Color.Ink,
                maxLines = 1
            )
            Text(
                when (task.state) {
                    UploadState.Queued -> "Queued · chunked upload"
                    UploadState.Running -> "Background upload · chunked"
                    UploadState.Done -> "Uploaded"
                    UploadState.Failed -> task.error ?: "Upload failed"
                    UploadState.Cancelled -> task.error ?: "Stopped"
                },
                style = authText(font, 11),
                color = if (failed) V6Color.Coral else V6Color.Mute,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (task.state == UploadState.Running || task.state == UploadState.Queued) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(task.progress.coerceIn(0, 100) / 100f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            when (task.state) {
                UploadState.Done -> "Done"
                UploadState.Failed -> "Failed"
                UploadState.Cancelled -> "Stopped"
                else -> "${task.progress}%"
            },
            style = authText(font, 12, bold = true),
            color = if (failed) V6Color.Coral else V6Color.Mute
        )
    }
}

@Composable
private fun DownloadCard(task: DownloadTask, font: FontFamily, onRetry: () -> Unit) {
    val failed = task.state == DownloadState.Failed
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(V6Color.Row)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PebbleFileIcon(task.name, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(task.name, style = authText(font, 13, bold = true), color = V6Color.Ink, maxLines = 1)
            Text(
                when (task.state) {
                    DownloadState.Running -> "Downloading · ${formatBytes(task.sizeBytes)}"
                    DownloadState.Done -> "Saved to Downloads"
                    DownloadState.Failed -> task.error ?: "Download failed"
                },
                style = authText(font, 11),
                color = if (failed) V6Color.Coral else V6Color.Mute,
                maxLines = 2,
                modifier = Modifier.padding(top = 2.dp)
            )
            if (task.state == DownloadState.Running) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 7.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(task.progress.coerceIn(0, 100) / 100f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                    )
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        if (failed) {
            PressBox(
                onClick = onRetry, reduced = false,
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(V6Color.Coral.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp)
            ) { Text("Retry", style = authText(font, 10, bold = true), color = V6Color.Coral) }
        } else {
            Text(
                when (task.state) {
                    DownloadState.Done -> "Done"
                    else -> "${task.progress}%"
                },
                style = authText(font, 12, bold = true),
                color = V6Color.Mute
            )
        }
    }
}

@Composable
private fun AvatarRing(
    initial: String,
    busy: Boolean,
    done: Boolean,
    failed: Boolean,
    queued: Boolean,
    progress: Int,
    font: FontFamily,
    onClick: () -> Unit
) {
    val p by animateFloatAsState(
        targetValue = progress.coerceIn(0, 100) / 100f,
        animationSpec = tween(500, easing = VarE),
        label = "avatar-progress"
    )
    val pulse by rememberInfiniteTransition(label = "avatar-pulse").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = VarE), RepeatMode.Reverse),
        label = "avatar-pulse-alpha"
    )
    val badgeScale by animateFloatAsState(
        targetValue = if (done || failed) 1f else 0f,
        animationSpec = tween(320, easing = VarE),
        label = "avatar-badge"
    )
    val ring = when {
        failed -> V6Color.Coral
        done -> V6Color.Sage
        else -> V6Color.Sage
    }
    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
        if (busy || done || failed || queued) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 2.6.dp.toPx()
                val radius = size.minDimension / 2f - stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = radius,
                    style = Stroke(stroke)
                )
                when {
                    failed -> drawArc(
                        color = ring.copy(alpha = pulse),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = arcSize
                    )
                    busy -> drawArc(
                        color = ring.copy(alpha = pulse),
                        startAngle = -90f,
                        sweepAngle = 360f * p,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = arcSize
                    )
                    done -> drawArc(
                        color = ring,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = arcSize
                    )
                    else -> repeat(4) { i ->
                        drawArc(
                            color = ring.copy(alpha = 0.35f),
                            startAngle = -90f + i * 90f,
                            sweepAngle = 46f,
                            useCenter = false,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = arcSize
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .padding(3.dp)
                .fillMaxSize()
                .clip(RoundedCornerShape(percent = 50))
                .background(V6Color.Ink)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Text(initial, style = authText(font, 17, bold = true), color = Color.Black)
        }
        if (badgeScale > 0.01f) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(17.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(if (failed) V6Color.Coral else V6Color.Sage),
                contentAlignment = Alignment.Center
            ) {
                if (failed) {
                    Text("!", style = authText(font, 10, bold = true), color = Color.Black)
                } else {
                    V6Icon(CircleCheckIcon, Color.Black, 10.dp)
                }
            }
        }
    }
}

@Composable
private fun BackupStatusCard(
    font: FontFamily,
    reduced: Boolean,
    onOpen: () -> Unit
) {
    val tasks = UploadManager.tasks.filter { it.backup }
    val running = tasks.firstOrNull { it.state == UploadState.Running }
        ?: tasks.firstOrNull { it.state == UploadState.Queued }
    val remaining = tasks.count { it.state == UploadState.Queued || it.state == UploadState.Running }
    val done = tasks.count { it.state == UploadState.Done }
    val total = (done + remaining).coerceAtLeast(1)
    val pct = UploadManager.backupProgress.coerceIn(0, 100)

    PressBox(
        onClick = onOpen,
        reduced = reduced,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF171917))
            .border(1.dp, V6Color.Sage.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(V6Color.Sage.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    V6Icon(UploadIcon, V6Color.Sage, 20.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Backing up your library",
                        style = authText(font, 15, bold = true),
                        color = V6Color.Ink
                    )
                    Text(
                        running?.name ?: "Preparing next item…",
                        style = authText(font, 12),
                        color = V6Color.Mute,
                        maxLines = 1
                    )
                }
                Text(
                    "$pct%",
                    style = authText(font, 15, bold = true),
                    color = V6Color.Sage
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.07f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(pct / 100f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(V6Color.Sage)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${(done + 1).coerceAtMost(total)} of $total",
                    style = authText(font, 11),
                    color = V6Color.Mute
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Encrypted · tap to view",
                    style = authText(font, 11),
                    color = V6Color.Mute
                )
            }
        }
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    active: Boolean,
    label: String,
    activeIcon: ImageVector = icon,
    onClick: () -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (active) V6Color.CtaInk else V6Color.Mute,
        animationSpec = tween(220, easing = VarE),
        label = "dock-tint"
    )
    val scale by animateFloatAsState(
        targetValue = if (active) 1.06f else 1f,
        animationSpec = tween(260, easing = VarE),
        label = "dock-scale"
    )
    PressBox(
        onClick = onClick,
        reduced = false,
        modifier = Modifier
            .size(46.dp, 44.dp)
            .clip(RoundedCornerShape(99.dp))
            .semantics { contentDescription = label }
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            contentAlignment = Alignment.Center
        ) {
            Crossfade(
                targetState = active,
                animationSpec = tween(180, easing = VarE),
                label = "dock-filled"
            ) { isActive ->
                V6Icon(if (isActive) activeIcon else icon, tint, 21.dp)
            }
        }
    }
}
