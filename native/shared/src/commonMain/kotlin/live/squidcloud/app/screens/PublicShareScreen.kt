package live.squidcloud.app.screens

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.EyeIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.MailIcon
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.UsersIcon
import live.squidcloud.app.data.PublicShareAccess
import live.squidcloud.app.data.PublicShareFile
import live.squidcloud.app.data.PublicShareFolderFile
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.shareText

/**
 * Native public share landing page. Mirrors src/pages/SharePage.tsx:
 * check_share_access runs before any metadata is released, password links
 * ask for the code, expired/revoked links explain why, folder links list
 * their files, and file links show the protected metadata and download
 * affordances. It is reachable without a session via /s/:shareId.
 */
@Composable
fun PublicShareScreen(
    api: SquidApi,
    shareId: String,
    publicAppUrl: String,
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
        scope.launch {
            loading = true
            error = null
            try {
                val country = runCatching { api.checkAppAccess().country }.getOrNull()
                val decision = api.checkShareAccess(shareId, code, country)
                access = decision
                checkedOnce = true
                if (!decision.allowed) {
                    if (decision.reason == "wrong_password") {
                        error = reasonText(decision.reason)
                    } else {
                        error = reasonText(decision.reason)
                    }
                    return@launch
                }
                val info = api.getSharedFileInfo(shareId, code, country)
                if (info.shareRequireEmail && email.isBlank()) {
                    emailGate = true
                    file = info
                    return@launch
                }
                file = info
                if (info.isFolderShare) {
                    folderFiles = api.getFolderShareContents(shareId, code, country)
                }
                api.logShareView(shareId, country)
                notice = if (decision.viewOnly) "View only · downloads are disabled by the owner" else null
            } catch (e: Exception) {
                error = e.message ?: "Could not open this link."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(shareId) { load(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(V6Color.Bg)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PressBox(
                onClick = onClose, reduced = reduced,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.06f))
            ) { V6Icon(ChevronLeftIcon, V6Color.Mute, 17.dp) }
            Spacer(Modifier.width(10.dp))
            PixelMark(size = 24.dp)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text("SquidCloud", style = authText(font, 14, bold = true), color = V6Color.Ink)
                Text("Shared link", style = authText(font, 10), color = V6Color.Mute)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(V6Color.Sage.copy(alpha = 0.13f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("PRIVATE", style = authText(font, 9, bold = true), color = V6Color.Sage)
            }
        }

        Column(Modifier.padding(horizontal = 18.dp)) {
            when {
                loading -> ShareLoading(font)
                error != null -> ShareError(
                    title = if (access?.reason == "wrong_password") "Password required" else "Link unavailable",
                    message = error!!,
                    font = font,
                    reduced = reduced,
                    onRetry = { load(null) }
                )
                emailGate -> ShareEmailGate(
                    email = email,
                    onEmail = { email = it },
                    font = font,
                    reduced = reduced,
                    onContinue = { emailGate = false; notice = "Opening for $email" }
                )
                file != null -> ShareFileCard(
                    file = file!!,
                    folderFiles = folderFiles,
                    publicAppUrl = publicAppUrl,
                    shareId = shareId,
                    font = font,
                    reduced = reduced,
                    notice = notice,
                    onCopy = { copyToClipboard("$publicAppUrl/s/$shareId"); notice = "Link copied" },
                    onShare = { shareText("$publicAppUrl/s/$shareId", file?.fileName ?: "SquidCloud file") }
                )
                else -> ShareError(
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
                Spacer(Modifier.height(12.dp))
                Text(
                    "Ask the person who sent the link for a new one if you think this is a mistake.",
                    style = authText(font, 11),
                    color = V6Color.Mute,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(30.dp))
            Text(
                "Shared securely with SquidCloud",
                style = authText(font, 10),
                color = V6Color.Mute.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ShareLoading(font: FontFamily) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 70.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SpokeSpinner(color = V6Color.Sage, reduced = true, size = 30.dp)
        Spacer(Modifier.height(16.dp))
        Text("Checking this link…", style = authText(font, 13), color = V6Color.Mute)
    }
}

@Composable
private fun ShareError(
    title: String,
    message: String,
    font: FontFamily,
    reduced: Boolean,
    onRetry: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 38.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(V6Color.Row)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(V6Color.Coral.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) { V6Icon(LockKeyholeIcon, V6Color.Coral, 22.dp) }
        Spacer(Modifier.height(16.dp))
        Text(title, style = authText(font, 19, bold = true), color = V6Color.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = authText(font, 12), color = V6Color.Mute, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        PressBox(
            onClick = onRetry, reduced = reduced,
            modifier = Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .padding(horizontal = 22.dp)
        ) { Text("Try again", style = authText(font, 12, bold = true), color = V6Color.Mute) }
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
            .background(V6Color.Row)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Text("Enter link password", style = authText(font, 14, bold = true), color = V6Color.Ink)
        Text("The owner protected this file with a password.", style = authText(font, 11), color = V6Color.Mute)
        Spacer(Modifier.height(10.dp))
        BasicTextField(
            value = password,
            onValueChange = onPassword,
            singleLine = true,
            textStyle = authText(font, 14).copy(color = V6Color.Ink),
            cursorBrush = SolidColor(V6Color.Sage),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
                .padding(horizontal = 13.dp),
            decorationBox = { inner ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    if (password.isBlank()) Text("Password", style = authText(font, 12), color = V6Color.Mute)
                    inner()
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        PressBox(
            onClick = onUnlock, reduced = reduced,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(V6Color.Sage)
        ) { Text("Unlock link", style = authText(font, 13, bold = true), color = V6Color.CtaInk) }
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
            .background(V6Color.Row)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
            .padding(20.dp)
    ) {
        V6Icon(MailIcon, V6Color.Sage, 24.dp)
        Spacer(Modifier.height(12.dp))
        Text("Confirm your email", style = authText(font, 19, bold = true), color = V6Color.Ink)
        Text(
            "The owner wants to know who opened this link.",
            style = authText(font, 12),
            color = V6Color.Mute
        )
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = email,
            onValueChange = onEmail,
            singleLine = true,
            textStyle = authText(font, 14).copy(color = V6Color.Ink),
            cursorBrush = SolidColor(V6Color.Sage),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
                .padding(horizontal = 13.dp),
            decorationBox = { inner ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    if (email.isBlank()) Text("you@example.com", style = authText(font, 12), color = V6Color.Mute)
                    inner()
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        PressBox(
            onClick = onContinue, reduced = reduced,
            enabled = email.contains("@"),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (email.contains("@")) V6Color.Sage else V6Color.Sage.copy(alpha = 0.35f))
        ) { Text("Open shared file", style = authText(font, 13, bold = true), color = V6Color.CtaInk) }
    }
}

@Composable
private fun ShareFileCard(
    file: PublicShareFile,
    folderFiles: List<PublicShareFolderFile>,
    publicAppUrl: String,
    shareId: String,
    font: FontFamily,
    reduced: Boolean,
    notice: String?,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    val name = if (file.isFolderShare) file.folderName ?: "Shared folder" else file.fileName
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(V6Color.Row)
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PebbleFileIcon(name, 58.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = authText(font, 20, bold = true), color = V6Color.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        if (file.isFolderShare) "${folderFiles.size} file${if (folderFiles.size == 1) "" else "s"}" else formatBytes(file.fileSize),
                        file.fileType.takeIf { it.isNotBlank() && !file.isFolderShare }
                    ).joinToString(" · "),
                    style = authText(font, 11),
                    color = V6Color.Mute
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (file.isEncrypted) Badge("ENCRYPTED", LockKeyholeIcon)
            if (file.shareViewOnly) Badge("VIEW ONLY", EyeIcon)
            if (file.shareExpiresAt != null) Badge("EXPIRES ${file.shareExpiresAt.take(10)}", null)
        }
        if (notice != null) {
            Spacer(Modifier.height(12.dp))
            Text(notice, style = authText(font, 11), color = V6Color.Sage)
        }

        if (file.isFolderShare) {
            Spacer(Modifier.height(16.dp))
            Text("FILES IN THIS FOLDER", style = authText(font, 9, bold = true), color = V6Color.Mute)
            Spacer(Modifier.height(7.dp))
            if (folderFiles.isEmpty()) {
                Text("This folder is empty.", style = authText(font, 12), color = V6Color.Mute)
            } else {
                folderFiles.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PebbleFileIcon(item.fileName, 28.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.fileName, style = authText(font, 12, bold = true), color = V6Color.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatBytes(item.fileSize), style = authText(font, 10), color = V6Color.Mute)
                        }
                        if (item.isEncrypted) V6Icon(LockKeyholeIcon, V6Color.Mute, 13.dp)
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PressBox(
                onClick = onCopy, reduced = reduced,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.07f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(CopyIcon, V6Color.Mute, 15.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy link", style = authText(font, 12, bold = true), color = V6Color.Mute)
                }
            }
            PressBox(
                onClick = onShare, reduced = reduced,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.07f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(Share2Icon, V6Color.Mute, 15.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Share", style = authText(font, 12, bold = true), color = V6Color.Mute)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Open the link in SquidCloud on the web to preview this format.",
            style = authText(font, 10),
            color = V6Color.Mute,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun Badge(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    Row(
        Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            V6Icon(icon, V6Color.Mute, 10.dp)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = authText(FontFamily.Default, 8, bold = true), color = V6Color.Mute)
    }
}
