package live.squidcloud.app.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.EyeIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.MailIcon
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.UsersIcon
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.PublicShareAccess
import live.squidcloud.app.data.PublicShareDownload
import live.squidcloud.app.data.PublicShareFile
import live.squidcloud.app.data.PublicShareFolderFile
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.deleteLocalFile
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.isWrappedShareKey
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.shareText
import live.squidcloud.app.data.unwrapShareKey
import live.squidcloud.app.data.writeCacheFile
import live.squidcloud.app.screens.preview.ModelStage
import live.squidcloud.app.screens.preview.OfficeStage
import live.squidcloud.app.screens.preview.PdfStage
import live.squidcloud.app.screens.preview.PreviewKind
import live.squidcloud.app.screens.preview.TextStage
import live.squidcloud.app.screens.preview.VideoStage
import live.squidcloud.app.screens.preview.ZoomableImage
import live.squidcloud.app.screens.preview.previewKind
import live.squidcloud.app.theme.SquidColor
import kotlinx.coroutines.launch

/**
 * Public share landing page. The guard runs before any metadata is released;
 * password links ask for the code, expired/revoked links explain why, folder
 * links list their files, and authorised downloads use the share index so the
 * recipient never needs a SquidCloud account.
 */
@Composable
fun PublicShareScreen(
    api: SquidApi,
    shareId: String,
    publicAppUrl: String,
    shareSecret: String? = null,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var access by remember { mutableStateOf<PublicShareAccess?>(null) }
    var file by remember { mutableStateOf<PublicShareFile?>(null) }
    var folderFiles by remember { mutableStateOf<List<PublicShareFolderFile>>(emptyList()) }
    var password by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var emailGate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var checkedOnce by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var previewBytes by remember { mutableStateOf<ByteArray?>(null) }
    var previewType by remember { mutableStateOf("") }

    fun resolveShareKey(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (raw.startsWith("v4k:")) return raw
        val unwrapped = shareSecret?.let { unwrapShareKey(raw, it) }
        if (unwrapped != null) return unwrapped
        // Legacy shares carry a raw key; a wrapped envelope without the URL
        // fragment cannot be opened, and returning it would mask the cause.
        return raw.takeUnless { isWrappedShareKey(it) }
    }

    fun reasonText(reason: String?): String = when (reason) {
        "not_found" -> "This link does not exist or was deleted."
        "revoked" -> "The owner stopped sharing this link."
        "expired" -> "This link has expired."
        "burned" -> "This one-time link has already been opened."
        "max_views_reached" -> "This link reached its view limit."
        "max_downloads_reached" -> "This link reached its download limit."
        "country_blocked" -> "This link is not available in your country."
        "device_mismatch" -> "This link is locked to a different device."
        "wrong_password" -> "That password is not correct."
        "rate_limited" -> "Too many attempts. Wait a few minutes and try again."
        else -> "This link is not available right now."
    }

    fun load(code: String? = password.takeIf { it.isNotBlank() }) {
        scope.launchIfActive {
            loading = true
            error = null
            previewBytes = null
            try {
                val country = runCatching { api.checkAppAccess().country }.getOrNull()
                val decision = api.checkShareAccess(shareId, code, country)
                access = decision
                checkedOnce = true
                if (!decision.allowed) {
                    error = reasonText(decision.reason)
                    return@launchIfActive
                }
                val info = api.getSharedFileInfo(shareId, code, country)
                if (info.shareRequireEmail && email.isBlank()) {
                    emailGate = true
                    file = info
                    return@launchIfActive
                }
                file = info
                if (info.isFolderShare) {
                    folderFiles = api.getFolderShareContents(shareId, code, country)
                }
                api.logShareView(shareId, country)
                notice = when {
                    decision.viewOnly -> "View only · downloads are disabled by the owner"
                    decision.burnAfterReading -> "This link burns after the first download"
                    else -> null
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not open this link."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(shareId) { load(null) }

    fun downloadFile(
        targetId: String,
        targetName: String,
        targetType: String,
        targetKey: String?
    ) {
        if (downloading != null) return
        if (access?.viewOnly == true || file?.shareViewOnly == true) {
            notice = "The owner made this link view only."
            return
        }
        if (targetKey == null && !file?.sharedEncryptionKey.isNullOrBlank()) {
            notice = "This link is missing its private decryption fragment. Open the full link the owner sent."
            return
        }
        downloading = targetId
        progress = 0f
        notice = null
        scope.launchIfActive {
            try {
                val country = runCatching { api.checkAppAccess().country }.getOrNull()
                val gate = api.logShareDownload(shareId, password.takeIf { it.isNotBlank() }, country)
                if (gate.viewOnly) {
                    notice = "The owner made this link view only."
                    return@launchIfActive
                }
                val index = api.getShareDownloadIndex(
                    shareId = shareId,
                    fileId = targetId,
                    password = password.takeIf { it.isNotBlank() },
                    country = country
                )
                val withKey = index.copy(
                    encryptionKey = targetKey?.takeIf { it.isNotBlank() } ?: index.encryptionKey
                )
                val bytes = api.downloadPublicShare(
                    shareId = shareId,
                    item = withKey,
                    password = password.takeIf { it.isNotBlank() },
                    country = country,
                    onProgress = { progress = it }
                )
                val saved = saveToDownloads(
                    targetName.ifBlank { withKey.fileName },
                    targetType.ifBlank { withKey.fileType }.ifBlank { "application/octet-stream" },
                    bytes
                )
                notice = if (saved != null) "Saved to Downloads" else "Downloaded"
                if (gate.burnAfterReading) {
                    notice = "This link was burned after the download."
                }
            } catch (e: Exception) {
                notice = e.message ?: "Download failed."
            } finally {
                downloading = null
                progress = 0f
            }
        }
    }

    fun loadPreview(targetId: String, targetKey: String?) {
        if (downloading != null) return
        if (targetKey == null && !file?.sharedEncryptionKey.isNullOrBlank()) {
            notice = "This link is missing its private decryption fragment. Open the full link the owner sent."
            return
        }
        downloading = targetId
        progress = 0f
        scope.launchIfActive {
            try {
                val country = runCatching { api.checkAppAccess().country }.getOrNull()
                val index = api.getShareDownloadIndex(
                    shareId = shareId,
                    fileId = targetId,
                    password = password.takeIf { it.isNotBlank() },
                    country = country
                )
                val withKey = index.copy(
                    encryptionKey = targetKey?.takeIf { it.isNotBlank() } ?: index.encryptionKey
                )
                val bytes = api.downloadPublicShare(
                    shareId = shareId,
                    item = withKey,
                    password = password.takeIf { it.isNotBlank() },
                    country = country,
                    onProgress = { progress = it }
                )
                previewBytes = bytes
                previewType = withKey.fileType
                notice = null
            } catch (e: Exception) {
                notice = e.message ?: "Preview failed."
            } finally {
                downloading = null
                progress = 0f
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(V6Color.Bg)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(V6Color.Sage.copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )
        Column(Modifier.fillMaxSize()) {
            ShareTopBar(
                font = font,
                reduced = reduced,
                onClose = onClose,
                secured = access?.allowed == true
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                when {
                    loading -> ShareLoading(font)
                    emailGate -> ShareEmailGate(
                        email = email,
                        onEmail = { email = it },
                        font = font,
                        reduced = reduced,
                        onContinue = {
                            emailGate = false
                            notice = "Opening for $email"
                        }
                    )
                    error != null && file == null -> ShareUnavailable(
                        title = if (access?.reason == "wrong_password") "Password required" else "Link unavailable",
                        message = error!!,
                        font = font,
                        reduced = reduced,
                        onRetry = { load(null) }
                    )
                    file != null -> ShareContent(
                        file = file!!,
                        folderFiles = folderFiles,
                        access = access,
                        publicAppUrl = publicAppUrl,
                        shareId = shareId,
                        font = font,
                        reduced = reduced,
                        notice = notice,
                        downloading = downloading,
                        progress = progress,
                        previewBytes = previewBytes,
                        previewType = previewType,
                        onDownload = { id, name, type, key -> downloadFile(id, name, type, resolveShareKey(key)) },
                        onPreview = { id, key -> loadPreview(id, resolveShareKey(key)) },
                        onClosePreview = { previewBytes = null }
                    )
                    else -> ShareUnavailable(
                        title = "Link unavailable",
                        message = "This link is not available right now.",
                        font = font,
                        reduced = reduced,
                        onRetry = { load(null) }
                    )
                }

                if (access?.reason == "wrong_password" && !loading) {
                    Spacer(Modifier.height(14.dp))
                    PasswordPrompt(
                        password = password,
                        onPassword = { password = it; error = null },
                        font = font,
                        reduced = reduced,
                        onUnlock = { load(password) }
                    )
                }

                if (checkedOnce && access?.allowed == false && access?.reason != "wrong_password" && !loading) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Ask the person who sent the link for a new one if you think this is a mistake.",
                        style = authText(font, 11),
                        color = SquidColor.Mute,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(28.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelMark(size = 15.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "Shared securely with SquidCloud",
                        style = authText(font, 10),
                        color = SquidColor.Faint
                    )
                }
                Spacer(Modifier.height(26.dp))
            }
        }
    }
}

@Composable
private fun ShareTopBar(
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit,
    secured: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PressBox(
            onClick = onClose, reduced = reduced,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
        ) { V6Icon(ChevronLeftIcon, SquidColor.Bone, 18.dp) }
        Spacer(Modifier.width(10.dp))
        PixelMark(size = 24.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text("SquidCloud", style = authText(font, 14, bold = true), color = SquidColor.Ink)
            Text("Secure shared link", style = authText(font, 10), color = SquidColor.Mute)
        }
        if (secured) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(SquidColor.Ok.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(LockKeyholeIcon, SquidColor.Ok, 10.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("VERIFIED", style = authText(font, 8, bold = true), color = SquidColor.Ok)
                }
            }
        }
    }
}

@Composable
private fun ShareContent(
    file: PublicShareFile,
    folderFiles: List<PublicShareFolderFile>,
    access: PublicShareAccess?,
    publicAppUrl: String,
    shareId: String,
    font: FontFamily,
    reduced: Boolean,
    notice: String?,
    downloading: String?,
    progress: Float,
    previewBytes: ByteArray?,
    previewType: String,
    onDownload: (String, String, String, String?) -> Unit,
    onPreview: (String, String?) -> Unit,
    onClosePreview: () -> Unit
) {
    val name = if (file.isFolderShare) file.folderName ?: "Shared folder" else file.fileName
    val viewOnly = file.shareViewOnly || access?.viewOnly == true
    val previewFile = FileItem(
        id = "share-preview",
        name = name,
        type = file.fileType,
        sizeBytes = file.fileSize
    )
    val kind = previewKind(previewFile)
    val canPreview = !file.isFolderShare && !viewOnly &&
        kind != PreviewKind.Archive && kind != PreviewKind.Generic

    Spacer(Modifier.height(16.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(V6Color.Row, V6Color.Sheet)
                )
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(24.dp))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(66.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center
            ) { PebbleFileIcon(name, 58.dp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (file.isFolderShare) "SHARED FOLDER" else "SHARED FILE",
                    style = authText(font, 9, bold = true),
                    color = SquidColor.Faint
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    name,
                    style = authText(font, 24, bold = true),
                    color = SquidColor.Ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    listOfNotNull(
                        if (file.isFolderShare) "${folderFiles.size} file${if (folderFiles.size == 1) "" else "s"}" else formatBytes(file.fileSize),
                        file.fileType.takeIf { it.isNotBlank() && !file.isFolderShare }
                    ).joinToString(" · "),
                    style = authText(font, 11),
                    color = SquidColor.Mute
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (file.isEncrypted) StatusChip("END-TO-END", LockKeyholeIcon)
            if (viewOnly) StatusChip("VIEW ONLY", EyeIcon)
            if (access?.burnAfterReading == true) StatusChip("ONE DOWNLOAD", EyeIcon)
            if (file.shareExpiresAt != null) StatusChip("EXPIRES ${file.shareExpiresAt.take(10)}", null)
        }

        if (notice != null) {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(V6Color.Sage.copy(alpha = 0.10f))
                    .border(0.5.dp, V6Color.Sage.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(notice, style = authText(font, 11), color = SquidColor.Bone)
            }
        }

        if (!file.isFolderShare) {
            Spacer(Modifier.height(18.dp))
            if (viewOnly) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(14.dp)
                ) {
                    Text(
                        "The owner disabled downloads. You can only view this link.",
                        style = authText(font, 11),
                        color = SquidColor.Mute,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                DownloadButton(
                    label = if (downloading == file.fileId) "Downloading…" else "Download",
                    progress = if (downloading == file.fileId) progress else null,
                    font = font,
                    reduced = reduced,
                    onClick = { onDownload(file.fileId, name, file.fileType, file.sharedEncryptionKey) }
                )
                if (canPreview) {
                    Spacer(Modifier.height(9.dp))
                    PressBox(
                        onClick = { onPreview(file.fileId, file.sharedEncryptionKey) },
                        reduced = reduced,
                        enabled = downloading == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(15.dp))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V6Icon(EyeIcon, SquidColor.Bone, 16.dp)
                            Spacer(Modifier.width(7.dp))
                            Text("Preview", style = authText(font, 13, bold = true), color = SquidColor.Bone)
                        }
                    }
                }
            }
        }

        if (file.isFolderShare) {
            Spacer(Modifier.height(18.dp))
            Text("FILES IN THIS FOLDER", style = authText(font, 9, bold = true), color = SquidColor.Faint)
            Spacer(Modifier.height(8.dp))
            if (folderFiles.isEmpty()) {
                Text("This folder is empty.", style = authText(font, 12), color = SquidColor.Mute)
            } else {
                folderFiles.forEach { item ->
                    FolderFileRow(
                        item = item,
                        font = font,
                        reduced = reduced,
                        viewOnly = viewOnly,
                        downloading = downloading == item.fileId,
                        progress = if (downloading == item.fileId) progress else 0f,
                        onDownload = { onDownload(item.fileId, item.fileName, item.fileType, item.sharedEncryptionKey) }
                    )
                }
            }
        }
    }

    if (previewBytes != null) {
        Spacer(Modifier.height(16.dp))
        PreviewCard(
            bytes = previewBytes,
            type = previewType,
            name = name,
            font = font,
            reduced = reduced,
            onClose = onClosePreview
        )
    }

    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PressBox(
            onClick = { copyToClipboard("$publicAppUrl/s/$shareId") }, reduced = reduced,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                V6Icon(CopyIcon, SquidColor.Mute, 14.dp)
                Spacer(Modifier.width(6.dp))
                Text("Copy link", style = authText(font, 12, bold = true), color = SquidColor.Mute)
            }
        }
        PressBox(
            onClick = { shareText("$publicAppUrl/s/$shareId", name) }, reduced = reduced,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                V6Icon(Share2Icon, SquidColor.Mute, 14.dp)
                Spacer(Modifier.width(6.dp))
                Text("Share", style = authText(font, 12, bold = true), color = SquidColor.Mute)
            }
        }
    }
}

@Composable
private fun DownloadButton(
    label: String,
    progress: Float?,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced, enabled = progress == null,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SquidColor.Bone)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (progress != null) SpokeSpinner(color = Color.Black, reduced = true, size = 18.dp)
                else V6Icon(DownloadIcon, Color.Black, 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (progress != null) "$label ${(progress * 100).toInt()}%" else label,
                    style = authText(font, 14, bold = true),
                    color = Color.Black
                )
            }
            if (progress != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.25f))
                )
            }
        }
    }
}

@Composable
private fun FolderFileRow(
    item: PublicShareFolderFile,
    font: FontFamily,
    reduced: Boolean,
    viewOnly: Boolean,
    downloading: Boolean,
    progress: Float,
    onDownload: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.025f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PebbleFileIcon(item.fileName, 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.fileName, style = authText(font, 12, bold = true), color = SquidColor.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (downloading) "${(progress * 100).toInt()}% · ${formatBytes(item.fileSize)}" else formatBytes(item.fileSize),
                style = authText(font, 10),
                color = if (downloading) V6Color.Sage else SquidColor.Mute
            )
        }
        if (item.isEncrypted) {
            V6Icon(LockKeyholeIcon, SquidColor.Faint, 12.dp)
            Spacer(Modifier.width(9.dp))
        }
        if (!viewOnly) {
            PressBox(
                onClick = onDownload, reduced = reduced, enabled = !downloading,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
            ) {
                if (downloading) SpokeSpinner(color = SquidColor.Bone, reduced = true, size = 14.dp)
                else V6Icon(DownloadIcon, SquidColor.Bone, 14.dp)
            }
        }
    }
}

@Composable
private fun PreviewCard(
    bytes: ByteArray,
    type: String,
    name: String,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    val file = remember(name, type, bytes.size) {
        FileItem(id = "share-preview", name = name, type = type, sizeBytes = bytes.size.toLong())
    }
    val kind = remember(file) { previewKind(file) }
    val localPath = remember(bytes, kind, name) {
        if (kind == PreviewKind.Video || kind == PreviewKind.Audio || kind == PreviewKind.Pdf) {
            runCatching { writeCacheFile("share-preview-${name.hashCode()}-${bytes.size}", bytes) }.getOrNull()
        } else null
    }
    DisposableEffect(localPath) {
        onDispose { localPath?.let { deleteLocalFile(it) } }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(V6Color.Row)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PREVIEW", style = authText(font, 9, bold = true), color = SquidColor.Faint)
            Spacer(Modifier.weight(1f))
            PressBox(
                onClick = onClose, reduced = reduced,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
            ) { V6Icon(ChevronLeftIcon, SquidColor.Mute, 13.dp) }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(420.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
        ) {
            when {
                kind == PreviewKind.Image -> ZoomableImage(
                    bytes = bytes,
                    file = file,
                    reduced = reduced,
                    onZoomChanged = {}
                )
                kind == PreviewKind.Text -> TextStage(bytes, file, font, reduced)
                kind == PreviewKind.Office -> OfficeStage(bytes, file, font, reduced)
                kind == PreviewKind.Model3D -> ModelStage(bytes, file, font)
                (kind == PreviewKind.Video || kind == PreviewKind.Audio) && localPath != null ->
                    VideoStage(
                        file = file,
                        path = localPath,
                        audioOnly = kind == PreviewKind.Audio,
                        font = font,
                        reduced = reduced
                    )
                kind == PreviewKind.Pdf && localPath != null ->
                    PdfStage(localPath, file, font, reduced)
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "This format opens after download.",
                        style = authText(font, 12),
                        color = SquidColor.Mute
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    Row(
        Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            V6Icon(icon, SquidColor.Mute, 9.dp)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = authText(FontFamily.Default, 8, bold = true), color = SquidColor.Mute)
    }
}

@Composable
private fun ShareLoading(font: FontFamily) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SpokeSpinner(color = V6Color.Sage, reduced = true, size = 32.dp)
        Spacer(Modifier.height(16.dp))
        Text("Checking this link…", style = authText(font, 13), color = SquidColor.Mute)
    }
}

@Composable
private fun ShareUnavailable(
    title: String,
    message: String,
    font: FontFamily,
    reduced: Boolean,
    onRetry: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 54.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(24.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(SquidColor.Danger.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) { V6Icon(LockKeyholeIcon, SquidColor.Danger, 24.dp) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = authText(font, 21, bold = true), color = SquidColor.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(7.dp))
        Text(message, style = authText(font, 12), color = SquidColor.Mute, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        PressBox(
            onClick = onRetry, reduced = reduced,
            modifier = Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .padding(horizontal = 22.dp)
        ) { Text("Try again", style = authText(font, 12, bold = true), color = SquidColor.Bone) }
    }
}

@Composable
private fun PasswordPrompt(
    password: String,
    onPassword: (String) -> Unit,
    font: FontFamily,
    reduced: Boolean,
    onUnlock: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Text("Enter link password", style = authText(font, 14, bold = true), color = SquidColor.Ink)
        Text("The owner protected this file with a password.", style = authText(font, 11), color = SquidColor.Mute)
        Spacer(Modifier.height(10.dp))
        ShareField(
            value = password,
            onValueChange = onPassword,
            placeholder = "Password",
            font = font,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        PressBox(
            onClick = onUnlock, reduced = reduced,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SquidColor.Bone)
        ) { Text("Unlock link", style = authText(font, 13, bold = true), color = Color.Black) }
    }
}

@Composable
private fun ShareEmailGate(
    email: String,
    onEmail: (String) -> Unit,
    font: FontFamily,
    reduced: Boolean,
    onContinue: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 34.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
            .padding(20.dp)
    ) {
        V6Icon(MailIcon, V6Color.Sage, 24.dp)
        Spacer(Modifier.height(12.dp))
        Text("Confirm your email", style = authText(font, 19, bold = true), color = SquidColor.Ink)
        Text(
            "The owner wants to know who opened this link.",
            style = authText(font, 12),
            color = SquidColor.Mute
        )
        Spacer(Modifier.height(12.dp))
        ShareField(
            value = email,
            onValueChange = onEmail,
            placeholder = "you@example.com",
            font = font,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        PressBox(
            onClick = onContinue, reduced = reduced,
            enabled = email.contains("@"),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (email.contains("@")) SquidColor.Bone else SquidColor.Bone.copy(alpha = 0.35f))
        ) { Text("Open shared file", style = authText(font, 13, bold = true), color = Color.Black) }
    }
}

@Composable
private fun ShareField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    font: FontFamily,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    modifier: Modifier = Modifier
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = authText(font, 14).copy(color = SquidColor.Ink),
        cursorBrush = SolidColor(V6Color.Sage),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.Black.copy(alpha = 0.24f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
            .padding(horizontal = 13.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isBlank()) Text(placeholder, style = authText(font, 12), color = SquidColor.Faint)
                inner()
            }
        }
    )
}
