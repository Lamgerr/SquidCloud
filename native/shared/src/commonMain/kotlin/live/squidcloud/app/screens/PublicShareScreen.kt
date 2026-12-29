package live.squidcloud.app.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.ChevronRightIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.EyeIcon
import live.squidcloud.app.components.icons.InfoIcon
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
        ShareBackdrop()
        Column(Modifier.fillMaxSize()) {
            ShareTopBar(
                font = font,
                reduced = reduced,
                onClose = onClose,
                verified = access?.allowed == true
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val initialLoading = loading && access == null && file == null
                when {
                    initialLoading -> ShareLoading(font)
                    emailGate && file != null -> ShareEmailGate(
                        email = email,
                        onEmail = { email = it },
                        font = font,
                        reduced = reduced,
                        onContinue = {
                            emailGate = false
                            notice = "Opening for $email"
                        }
                    )
                    access?.reason == "wrong_password" -> SharePasswordGate(
                        password = password,
                        onPassword = { password = it; error = null },
                        font = font,
                        reduced = reduced,
                        busy = loading,
                        error = error,
                        onUnlock = { load(password) }
                    )
                    error != null && file == null -> ShareUnavailable(
                        title = "Link unavailable",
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
            }
        }
    }
}

@Composable
private fun ShareBackdrop() {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to SquidColor.Brand.copy(alpha = 0.055f),
                        0.38f to Color.Transparent
                    )
                )
        )
        Canvas(Modifier.fillMaxSize()) {
            val step = 32.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(
                    color = Color.White.copy(alpha = 0.016f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(
                    color = Color.White.copy(alpha = 0.016f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(SquidColor.Brand.copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )
    }
}

@Composable
private fun ShareTopBar(
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit,
    verified: Boolean
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PressBox(
            onClick = onClose,
            reduced = reduced,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.045f))
                .border(0.5.dp, SquidColor.Line, CircleShape)
        ) { V6Icon(ChevronLeftIcon, SquidColor.Bone, 18.dp) }
        Spacer(Modifier.width(12.dp))
        PixelMark(size = 22.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "SQUIDCLOUD",
                style = authText(font, 10, bold = true).copy(letterSpacing = 1.4.sp),
                color = SquidColor.Bone
            )
            Text("Secure shared link", style = authText(font, 9), color = SquidColor.Mute)
        }
        ShareStatusPill(verified = verified, font = font)
    }
}

@Composable
private fun ShareStatusPill(verified: Boolean, font: FontFamily) {
    val tone = if (verified) SquidColor.Ok else SquidColor.Brand
    Row(
        Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(0.5.dp, SquidColor.Line, RoundedCornerShape(99.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(tone)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            if (verified) "VERIFIED" else "SECURE",
            style = authText(font, 8, bold = true).copy(letterSpacing = 0.8.sp),
            color = if (verified) SquidColor.Ok else SquidColor.Mute
        )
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
    val name = if (file.isFolderShare) file.folderName ?: "Shared folder" else file.fileName.ifBlank { "Shared file" }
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
    val typeLabel = if (file.isFolderShare) "Folder" else fileTypeLabel(file.fileType, name)
    val meta = if (file.isFolderShare) {
        "${folderFiles.size} ${if (folderFiles.size == 1) "file" else "files"}"
    } else {
        "${formatBytes(file.fileSize)} · $typeLabel"
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
        ) {
            ShareHero(
                name = name,
                isFolder = file.isFolderShare,
                meta = meta,
                font = font
            )
            ShareSecurityStrip(
                file = file,
                access = access,
                viewOnly = viewOnly,
                font = font
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(V6Color.Row)
                    .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                ShareFileIdentity(
                    name = name,
                    isFolder = file.isFolderShare,
                    typeLabel = typeLabel,
                    fileSize = file.fileSize,
                    folderCount = folderFiles.size,
                    font = font
                )

                if (notice != null) {
                    Spacer(Modifier.height(14.dp))
                    ShareNotice(notice, font)
                }

                if (!file.isFolderShare) {
                    Spacer(Modifier.height(18.dp))
                    if (viewOnly) {
                        ShareViewOnlyNote(font)
                    } else {
                        ShareCta(
                            label = if (downloading == file.fileId) "Downloading" else "Download",
                            icon = DownloadIcon,
                            progress = if (downloading == file.fileId) progress else null,
                            busy = false,
                            enabled = downloading == null,
                            font = font,
                            reduced = reduced,
                            onClick = { onDownload(file.fileId, name, file.fileType, file.sharedEncryptionKey) }
                        )
                        if (canPreview) {
                            Spacer(Modifier.height(10.dp))
                            ShareSecondaryButton(
                                icon = EyeIcon,
                                label = "Preview",
                                enabled = downloading == null,
                                font = font,
                                reduced = reduced,
                                onClick = { onPreview(file.fileId, file.sharedEncryptionKey) }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            V6Icon(LockKeyholeIcon, SquidColor.Faint, 10.dp)
                            Spacer(Modifier.width(5.dp))
                            Text("Decrypted on this device", style = authText(font, 9), color = SquidColor.Faint)
                        }
                    }
                } else {
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "FILES",
                            style = authText(font, 8, bold = true).copy(letterSpacing = 1.1.sp),
                            color = SquidColor.Faint
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${folderFiles.size}",
                            style = authText(font, 9, bold = true),
                            color = SquidColor.Mute
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    if (folderFiles.isEmpty()) {
                        Text(
                            "This folder is empty.",
                            style = authText(font, 12),
                            color = SquidColor.Mute,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        folderFiles.forEachIndexed { index, item ->
                            FolderFileRow(
                                item = item,
                                font = font,
                                reduced = reduced,
                                viewOnly = viewOnly,
                                downloading = downloading == item.fileId,
                                progress = if (downloading == item.fileId) progress else 0f,
                                onDownload = { onDownload(item.fileId, item.fileName, item.fileType, item.sharedEncryptionKey) }
                            )
                            if (index != folderFiles.lastIndex) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(SquidColor.LineSoft)
                                )
                            }
                        }
                    }
                    if (viewOnly) {
                        Spacer(Modifier.height(12.dp))
                        ShareViewOnlyNote(font)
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

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShareGhostButton(
                    icon = CopyIcon,
                    label = "Copy link",
                    modifier = Modifier.weight(1f),
                    font = font,
                    reduced = reduced,
                    onClick = { copyToClipboard("$publicAppUrl/s/$shareId") }
                )
                ShareGhostButton(
                    icon = Share2Icon,
                    label = "Share",
                    modifier = Modifier.weight(1f),
                    font = font,
                    reduced = reduced,
                    onClick = { shareText("$publicAppUrl/s/$shareId", name) }
                )
            }

            Spacer(Modifier.height(22.dp))
            ShareFooter(font)
        }
    }
}

@Composable
private fun ShareHero(name: String, isFolder: Boolean, meta: String, font: FontFamily) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(SquidColor.Brand)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                if (isFolder) "SHARED FOLDER" else "SHARED WITH YOU",
                style = authText(font, 9, bold = true).copy(letterSpacing = 1.3.sp),
                color = SquidColor.Brand
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            name,
            style = authText(font, 30, bold = true).copy(lineHeight = 34.sp),
            color = SquidColor.Ink,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(7.dp))
        Text(meta, style = authText(font, 12), color = SquidColor.Mute)
    }
}

@Composable
private fun ShareSecurityStrip(
    file: PublicShareFile,
    access: PublicShareAccess?,
    viewOnly: Boolean,
    font: FontFamily
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShareMetric(
            icon = LockKeyholeIcon,
            label = "ENCRYPTION",
            value = if (file.isEncrypted) "End-to-end" else "In transit",
            font = font,
            modifier = Modifier.weight(1f)
        )
        ShareMetricDivider()
        ShareMetric(
            icon = EyeIcon,
            label = "ACCESS",
            value = when {
                viewOnly -> "View only"
                access?.burnAfterReading == true -> "One-time"
                else -> "Download"
            },
            font = font,
            modifier = Modifier.weight(1f)
        )
        ShareMetricDivider()
        ShareMetric(
            icon = InfoIcon,
            label = "EXPIRES",
            value = shareExpiryLabel(file.shareExpiresAt),
            font = font,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ShareMetric(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    font: FontFamily,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        V6Icon(icon, SquidColor.Brand.copy(alpha = 0.9f), 12.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = authText(font, 8, bold = true).copy(letterSpacing = 0.8.sp),
            color = SquidColor.Faint,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = authText(font, 10, bold = true),
            color = SquidColor.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShareMetricDivider() {
    Box(
        Modifier
            .padding(horizontal = 8.dp)
            .width(0.5.dp)
            .height(30.dp)
            .background(SquidColor.LineSoft)
    )
}

@Composable
private fun ShareFileIdentity(
    name: String,
    isFolder: Boolean,
    typeLabel: String,
    fileSize: Long,
    folderCount: Int,
    font: FontFamily
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.045f))
                .border(0.5.dp, SquidColor.Line, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) { PebbleFileIcon(name, 54.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (isFolder) "FOLDER" else "FILE",
                style = authText(font, 8, bold = true).copy(letterSpacing = 1.1.sp),
                color = SquidColor.Faint
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (isFolder) "$folderCount ${if (folderCount == 1) "file" else "files"}" else typeLabel,
                style = authText(font, 16, bold = true),
                color = SquidColor.Ink
            )
            Spacer(Modifier.height(3.dp))
            Text(
                if (isFolder) "Tap a file below to download" else formatBytes(fileSize),
                style = authText(font, 10),
                color = SquidColor.Mute
            )
        }
    }
}

@Composable
private fun ShareNotice(text: String, font: FontFamily) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SquidColor.Brand.copy(alpha = 0.08f))
            .border(0.5.dp, SquidColor.Brand.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(SquidColor.Brand)
        )
        Spacer(Modifier.width(9.dp))
        Text(text, style = authText(font, 11), color = SquidColor.Bone)
    }
}

@Composable
private fun ShareViewOnlyNote(font: FontFamily) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .border(0.5.dp, SquidColor.Line, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        V6Icon(EyeIcon, SquidColor.Mute, 16.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("View only", style = authText(font, 12, bold = true), color = SquidColor.Bone)
            Text(
                "The owner disabled downloads for this link.",
                style = authText(font, 10),
                color = SquidColor.Mute
            )
        }
    }
}

@Composable
private fun ShareCta(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    progress: Float?,
    busy: Boolean,
    enabled: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    val active = enabled && !busy
    PressBox(
        onClick = onClick,
        reduced = reduced,
        enabled = active,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) SquidColor.Bone else SquidColor.Bone.copy(alpha = 0.35f))
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (busy || progress != null) {
                    SpokeSpinner(color = Color.Black, reduced = true, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                } else if (icon != null) {
                    V6Icon(icon, Color.Black, 18.dp)
                    Spacer(Modifier.width(8.dp))
                }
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
private fun ShareSecondaryButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick,
        reduced = reduced,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.025f))
            .border(0.5.dp, SquidColor.Line, RoundedCornerShape(14.dp))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            V6Icon(icon, SquidColor.Bone, 15.dp)
            Spacer(Modifier.width(7.dp))
            Text(label, style = authText(font, 12, bold = true), color = SquidColor.Bone)
        }
    }
}

@Composable
private fun ShareGhostButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick,
        reduced = reduced,
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.025f))
            .border(0.5.dp, SquidColor.Line, RoundedCornerShape(14.dp))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            V6Icon(icon, SquidColor.Mute, 13.dp)
            Spacer(Modifier.width(6.dp))
            Text(label, style = authText(font, 11, bold = true), color = SquidColor.Mute)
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
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PebbleFileIcon(item.fileName, 30.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.fileName,
                style = authText(font, 12, bold = true),
                color = SquidColor.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (downloading) "${(progress * 100).toInt()}% · ${formatBytes(item.fileSize)}" else formatBytes(item.fileSize),
                style = authText(font, 10),
                color = if (downloading) SquidColor.Brand else SquidColor.Mute
            )
        }
        if (item.isEncrypted) {
            Spacer(Modifier.width(8.dp))
            V6Icon(LockKeyholeIcon, SquidColor.Faint, 11.dp)
        }
        if (!viewOnly) {
            Spacer(Modifier.width(10.dp))
            PressBox(
                onClick = onDownload,
                reduced = reduced,
                enabled = !downloading,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(0.5.dp, SquidColor.Line, CircleShape)
            ) {
                if (downloading) SpokeSpinner(color = SquidColor.Bone, reduced = true, size = 14.dp)
                else V6Icon(DownloadIcon, SquidColor.Bone, 14.dp)
            }
        }
    }
}

@Composable
private fun ShareLoading(font: FontFamily) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(top = 24.dp)
        ) {
            SkeletonBlock(90.dp, 0.34f)
            Spacer(Modifier.height(14.dp))
            SkeletonBlock(34.dp, 0.88f)
            Spacer(Modifier.height(8.dp))
            SkeletonBlock(34.dp, 0.52f)
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkeletonSquare(64.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(12.dp, 0.35f)
                    Spacer(Modifier.height(8.dp))
                    SkeletonBlock(18.dp, 0.60f)
                }
            }
            Spacer(Modifier.height(24.dp))
            SkeletonBlock(56.dp, 1f)
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpokeSpinner(color = SquidColor.Brand, reduced = true, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("Opening secure link", style = authText(font, 11), color = SquidColor.Mute)
            }
        }
    }
}

@Composable
private fun SkeletonBlock(height: androidx.compose.ui.unit.Dp, widthFraction: Float) {
    Box(
        Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.045f))
    )
}

@Composable
private fun SkeletonSquare(size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.045f))
    )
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
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(top = 54.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(SquidColor.Danger.copy(alpha = 0.10f))
                    .border(0.5.dp, SquidColor.Danger.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) { V6Icon(LockKeyholeIcon, SquidColor.Danger, 26.dp) }
            Spacer(Modifier.height(18.dp))
            Text(
                "LINK UNAVAILABLE",
                style = authText(font, 9, bold = true).copy(letterSpacing = 1.3.sp),
                color = SquidColor.Danger
            )
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = authText(font, 26, bold = true),
                color = SquidColor.Ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = authText(font, 12),
                color = SquidColor.Mute,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            PressBox(
                onClick = onRetry,
                reduced = reduced,
                modifier = Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.5.dp, SquidColor.Line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp)
            ) { Text("Try again", style = authText(font, 12, bold = true), color = SquidColor.Bone) }
            Spacer(Modifier.height(16.dp))
            Text(
                "Ask the sender for a new link if you think this is a mistake.",
                style = authText(font, 10),
                color = SquidColor.Faint,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SharePasswordGate(
    password: String,
    onPassword: (String) -> Unit,
    font: FontFamily,
    reduced: Boolean,
    busy: Boolean,
    error: String?,
    onUnlock: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(top = 38.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(SquidColor.Brand.copy(alpha = 0.10f))
                    .border(0.5.dp, SquidColor.Brand.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center
            ) { V6Icon(LockKeyholeIcon, SquidColor.Brand, 26.dp) }
            Spacer(Modifier.height(18.dp))
            Text(
                "PROTECTED LINK",
                style = authText(font, 9, bold = true).copy(letterSpacing = 1.3.sp),
                color = SquidColor.Brand
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Enter the password",
                style = authText(font, 26, bold = true),
                color = SquidColor.Ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "The sender protected this link. Ask them for the password to continue.",
                style = authText(font, 12),
                color = SquidColor.Mute,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            ShareField(
                value = password,
                onValueChange = onPassword,
                placeholder = "Password",
                font = font,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
                visualTransformation = PasswordVisualTransformation(),
                onDone = onUnlock,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            ShareCta(
                label = if (busy) "Unlocking…" else "Unlock link",
                icon = LockKeyholeIcon,
                progress = null,
                busy = busy,
                enabled = password.isNotBlank(),
                font = font,
                reduced = reduced,
                onClick = onUnlock
            )
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    error,
                    style = authText(font, 11),
                    color = SquidColor.Danger,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "The password is shared separately from the link.",
                style = authText(font, 10),
                color = SquidColor.Faint,
                textAlign = TextAlign.Center
            )
        }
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
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(top = 38.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(SquidColor.Brand.copy(alpha = 0.10f))
                    .border(0.5.dp, SquidColor.Brand.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center
            ) { V6Icon(MailIcon, SquidColor.Brand, 25.dp) }
            Spacer(Modifier.height(18.dp))
            Text(
                "BEFORE YOU OPEN",
                style = authText(font, 9, bold = true).copy(letterSpacing = 1.3.sp),
                color = SquidColor.Brand
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Confirm your email",
                style = authText(font, 26, bold = true),
                color = SquidColor.Ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "The sender asked who is opening this link.",
                style = authText(font, 12),
                color = SquidColor.Mute,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            ShareField(
                value = email,
                onValueChange = onEmail,
                placeholder = "you@example.com",
                font = font,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
                onDone = { if (email.contains("@")) onContinue() },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            ShareCta(
                label = "Open shared file",
                icon = ChevronRightIcon,
                progress = null,
                busy = false,
                enabled = email.contains("@"),
                font = font,
                reduced = reduced,
                onClick = onContinue
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Your email is only shared with the sender.",
                style = authText(font, 10),
                color = SquidColor.Faint,
                textAlign = TextAlign.Center
            )
        }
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
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onDone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = authText(font, 14).copy(color = SquidColor.Ink),
        cursorBrush = SolidColor(SquidColor.Brand),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        visualTransformation = visualTransformation,
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isBlank()) Text(placeholder, style = authText(font, 12), color = SquidColor.Faint)
                inner()
            }
        }
    )
}

@Composable
private fun ShareFooter(font: FontFamily) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelMark(size = 13.dp)
            Spacer(Modifier.width(6.dp))
            Text("Shared securely with SquidCloud", style = authText(font, 9), color = SquidColor.Faint)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            "Encrypted links · No account required",
            style = authText(font, 9),
            color = SquidColor.Faint,
            textAlign = TextAlign.Center
        )
    }
}

private fun shareExpiryLabel(value: String?): String {
    if (value.isNullOrBlank()) return "No limit"
    val date = value.substringBefore('T').take(10)
    return date.ifBlank { "Set" }
}

private fun fileTypeLabel(type: String, name: String): String {
    val fromMime = type.substringAfterLast('/').substringBefore(';').uppercase()
    if (fromMime.isNotBlank() && fromMime != "OCTET-STREAM") return fromMime
    val ext = name.substringAfterLast('.', "").uppercase()
    return ext.ifBlank { "FILE" }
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
            .background(V6Color.Sheet)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "PREVIEW",
                    style = authText(font, 8, bold = true).copy(letterSpacing = 1.1.sp),
                    color = SquidColor.Faint
                )
                Text(name, style = authText(font, 10), color = SquidColor.Mute, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PressBox(
                onClick = onClose,
                reduced = reduced,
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
                .height(400.dp)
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
