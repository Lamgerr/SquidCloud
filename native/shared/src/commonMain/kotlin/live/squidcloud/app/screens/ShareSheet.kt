package live.squidcloud.app.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.QrCodeImage
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.CheckSmallIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.EyeIcon
import live.squidcloud.app.components.icons.LinkIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.MailIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.SlidersIcon
import live.squidcloud.app.components.icons.UsersIcon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.ShareOptions
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.isoFromEpochMs
import live.squidcloud.app.data.nowEpochMs
import live.squidcloud.app.data.performHaptic
import live.squidcloud.app.data.randomBytes
import live.squidcloud.app.data.shareText
import live.squidcloud.app.data.sha256Hex
import live.squidcloud.app.data.wrapShareKey
import live.squidcloud.app.theme.SquidColor

internal data class ShareTarget(
    val id: String,
    val name: String,
    val isFolder: Boolean = false,
    val type: String = "",
    val sizeBytes: Long = 0
)

private val EXPIRY_PRESETS = listOf(
    "Never" to null,
    "1 hour" to (1.0 / 24.0),
    "24 hours" to 1.0,
    "7 days" to 7.0,
    "30 days" to 30.0
)

private val COUNTRY_CODES = listOf(
    "US", "GB", "CA", "AU", "DE", "FR", "JP", "BR", "IN", "SG",
    "NL", "SE", "NO", "DK", "FI", "CH", "AT", "BE", "IE", "NZ"
)

/**
 * Native share composer. The sheet is deliberately a phone surface, not a
 * responsive copy of the web dialog: access mode is a two-card decision,
 * expiry is a horizontal rail, protection is a short list, and everything
 * unusual lives behind "More controls". The result state is a share card with
 * a local QR code, not a toast.
 */
@Composable
internal fun ShareSheet(
    api: SquidApi,
    session: AuthSession,
    target: ShareTarget,
    publicAppUrl: String,
    font: FontFamily,
    reduced: Boolean,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("public") }
    var emails by remember { mutableStateOf<List<String>>(emptyList()) }
    var emailInput by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf<Double?>(null) }
    var requirePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var downloadLimit by remember { mutableStateOf("") }
    var viewOnly by remember { mutableStateOf(false) }
    var requireEmail by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var maxViews by remember { mutableStateOf("") }
    var burn by remember { mutableStateOf(false) }
    var deviceLock by remember { mutableStateOf(false) }
    var watermark by remember { mutableStateOf(false) }
    var allowedCountries by remember { mutableStateOf<Set<String>>(emptySet()) }
    var blockedCountries by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resultUrl by remember { mutableStateOf<String?>(null) }

    fun addEmail() {
        val value = emailInput.trim()
        if (!value.contains("@") || !value.substringAfter("@").contains(".")) {
            error = "Enter a valid email address."
            return
        }
        if (value in emails) {
            error = "That email is already added."
            return
        }
        emails = emails + value
        emailInput = ""
        error = null
        performHaptic(HapticKind.Tap)
    }

    fun create() {
        if (busy) return
        if (mode == "user_specific" && emails.isEmpty()) {
            error = "Add at least one email, or switch to a public link."
            return
        }
        if (requirePassword && password.trim().length < 4) {
            error = "Use a password of at least 4 characters."
            return
        }
        error = null
        busy = true
        scope.launchIfActive {
            try {
                val expiresAt = expiry?.let {
                    isoFromEpochMs(nowEpochMs() + (it * 86_400_000.0).toLong())
                }
                // The URL fragment is the only place the share secret lives.
                // The file key is wrapped with it before the RPC so the BFF
                // never stores a usable key.
                val secretBytes = randomBytes(32)
                val shareSecret = secretBytes.joinToString("") {
                    (it.toInt() and 0xFF).toString(16).padStart(2, '0')
                }
                val shareSecretHash = sha256Hex(secretBytes)
                val wrappedKey = if (target.isFolder) null else
                    runCatching { api.resolveFileKeyForShare(session, target.id) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { wrapShareKey(it, shareSecret) }
                val options = ShareOptions(
                    shareType = mode,
                    allowedUsers = if (mode == "user_specific") emails else emptyList(),
                    expiresAt = expiresAt,
                    accessCode = password.trim().takeIf { requirePassword && it.isNotBlank() },
                    downloadLimit = downloadLimit.toIntOrNull()?.takeIf { it > 0 },
                    viewOnly = viewOnly,
                    requireEmail = requireEmail,
                    maxViews = maxViews.toIntOrNull()?.takeIf { it > 0 },
                    burnAfterReading = burn,
                    allowedCountries = allowedCountries.toList(),
                    blockedCountries = blockedCountries.toList(),
                    deviceFingerprint = if (deviceLock) "native-device-lock" else null,
                    watermarkEmail = watermark,
                    sharedEncryptionKey = wrappedKey,
                    shareSecretHash = shareSecretHash
                )
                val shareId = if (target.isFolder) {
                    api.createFolderShare(session, target.id, options).shareId
                } else {
                    api.createFileShare(session, target.id, options).shareId
                }
                val url = "$publicAppUrl/s/$shareId#$shareSecret"
                resultUrl = url
                copyToClipboard(url)
                performHaptic(HapticKind.Success)
                onCreated(url)
            } catch (e: Exception) {
                error = e.message ?: "Could not create the share link."
            } finally {
                busy = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable { if (!busy) onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.93f)
                .clickable(enabled = false) {}
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF191B18), Color(0xFF111310))
                    )
                )
                .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .imePadding()
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
            )
            if (resultUrl == null) {
                SheetHeader(
                    title = "Share ${if (target.isFolder) "folder" else "file"}",
                    subtitle = target.name,
                    isFolder = target.isFolder,
                    font = font,
                    reduced = reduced,
                    onClose = { if (!busy) onDismiss() }
                )
            } else {
                ResultHeader(font = font, reduced = reduced, onClose = onDismiss)
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                if (resultUrl == null) {
                    Spacer(Modifier.height(4.dp))
                    LinkPreviewCard(
                        mode = mode,
                        expiry = expiry,
                        requirePassword = requirePassword,
                        viewOnly = viewOnly,
                        target = target,
                        font = font
                    )
                    Spacer(Modifier.height(20.dp))
                    SectionHeading("Who can open it", "Choose one", font)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccessCard(
                            selected = mode == "public",
                            icon = LinkIcon,
                            title = "Anyone",
                            sub = "With the link",
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.weight(1f)
                        ) { mode = "public" }
                        AccessCard(
                            selected = mode == "user_specific",
                            icon = UsersIcon,
                            title = "People",
                            sub = "Invite by email",
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.weight(1f)
                        ) { mode = "user_specific" }
                    }
                    AnimatedVisibility(
                        visible = mode == "user_specific",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ShareField(
                                    value = emailInput,
                                    onValueChange = { emailInput = it; error = null },
                                    placeholder = "name@example.com",
                                    font = font,
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Done,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                PressBox(
                                    onClick = { addEmail() }, reduced = reduced,
                                    enabled = emailInput.isNotBlank(),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(if (emailInput.isNotBlank()) SquidColor.Bone else Color.White.copy(alpha = 0.06f))
                                ) {
                                    V6Icon(
                                        CheckSmallIcon,
                                        if (emailInput.isNotBlank()) Color.Black else SquidColor.Faint,
                                        18.dp
                                    )
                                }
                            }
                            if (emails.isNotEmpty()) {
                                Spacer(Modifier.height(9.dp))
                                EmailChips(emails, font) { emails = emails - it }
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    SectionHeading("Link expires", expiryLabel(expiry), font)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EXPIRY_PRESETS.forEach { preset ->
                            Pill(
                                text = preset.first,
                                selected = preset.second == expiry,
                                font = font,
                                reduced = reduced
                            ) { expiry = preset.second }
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    SectionHeading("Protection", "Optional", font)
                    ToggleRow(
                        icon = LockKeyholeIcon,
                        title = "Password",
                        sub = "Require a code before opening",
                        checked = requirePassword,
                        font = font,
                        reduced = reduced
                    ) { requirePassword = it }
                    AnimatedVisibility(requirePassword) {
                        ShareField(
                            value = password,
                            onValueChange = { password = it; error = null },
                            placeholder = "Link password",
                            font = font,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    ToggleRow(
                        icon = EyeIcon,
                        title = "View only",
                        sub = "Recipients can look, not download",
                        checked = viewOnly,
                        font = font,
                        reduced = reduced
                    ) { viewOnly = it }

                    Spacer(Modifier.height(18.dp))
                    MoreControls(
                        expanded = advanced,
                        font = font,
                        reduced = reduced,
                        onToggle = { advanced = !advanced }
                    )
                    AnimatedVisibility(
                        visible = advanced,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            Modifier
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.03f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(18.dp))
                                .padding(14.dp)
                        ) {
                            ToggleRow(
                                icon = MailIcon,
                                title = "Ask for email",
                                sub = "Know who opened the link",
                                checked = requireEmail,
                                font = font,
                                reduced = reduced
                            ) { requireEmail = it }
                            ToggleRow(
                                icon = EyeIcon,
                                title = "Burn after reading",
                                sub = "Delete the link after one download",
                                checked = burn,
                                font = font,
                                reduced = reduced
                            ) { burn = it }
                            ToggleRow(
                                icon = LockKeyholeIcon,
                                title = "Lock to this device",
                                sub = "Only this phone can open it",
                                checked = deviceLock,
                                font = font,
                                reduced = reduced
                            ) { deviceLock = it }
                            ToggleRow(
                                icon = MailIcon,
                                title = "Watermark with email",
                                sub = "Stamp the viewer's email",
                                checked = watermark,
                                font = font,
                                reduced = reduced
                            ) { watermark = it }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField(
                                    value = downloadLimit,
                                    onValueChange = { downloadLimit = it.filter(Char::isDigit) },
                                    label = "Download limit",
                                    font = font,
                                    modifier = Modifier.weight(1f)
                                )
                                NumberField(
                                    value = maxViews,
                                    onValueChange = { maxViews = it.filter(Char::isDigit) },
                                    label = "View limit",
                                    font = font,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("Allowed countries", style = authText(font, 10, bold = true), color = SquidColor.Faint)
                            Spacer(Modifier.height(6.dp))
                            CountryRail(COUNTRY_CODES, allowedCountries, font, reduced) { code ->
                                allowedCountries = if (code in allowedCountries) allowedCountries - code else allowedCountries + code
                                blockedCountries = blockedCountries - code
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Blocked countries", style = authText(font, 10, bold = true), color = SquidColor.Faint)
                            Spacer(Modifier.height(6.dp))
                            CountryRail(COUNTRY_CODES, blockedCountries, font, reduced) { code ->
                                blockedCountries = if (code in blockedCountries) blockedCountries - code else blockedCountries + code
                                allowedCountries = allowedCountries - code
                            }
                        }
                    }

                    error?.let {
                        Spacer(Modifier.height(14.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SquidColor.Danger.copy(alpha = 0.12f))
                                .border(0.5.dp, SquidColor.Danger.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Text(it, style = authText(font, 12), color = Color(0xFFFFC1B7))
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                } else {
                    Spacer(Modifier.height(8.dp))
                    ResultCard(
                        url = resultUrl!!,
                        name = target.name,
                        font = font,
                        reduced = reduced
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            SheetFooter(
                hasResult = resultUrl != null,
                busy = busy,
                font = font,
                reduced = reduced,
                onCancel = { if (!busy) onDismiss() },
                onCreate = { create() },
                onDone = onDismiss,
                onShare = {
                    resultUrl?.let { shareText(it, target.name) }
                }
            )
        }
    }
}

private fun expiryLabel(expiry: Double?): String =
    EXPIRY_PRESETS.firstOrNull { it.second == expiry }?.first ?: "Never"

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String,
    isFolder: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(SquidColor.Brand.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) { V6Icon(if (isFolder) UsersIcon else Share2Icon, SquidColor.Brand, 21.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = authText(font, 22, bold = true), color = SquidColor.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = authText(font, 12), color = SquidColor.Mute, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PressBox(
            onClick = onClose, reduced = reduced,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
        ) { V6Icon(XIcon, SquidColor.Mute, 17.dp) }
    }
}

@Composable
private fun ResultHeader(font: FontFamily, reduced: Boolean, onClose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(SquidColor.Ok.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { V6Icon(CheckSmallIcon, SquidColor.Ok, 18.dp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Link is live", style = authText(font, 20, bold = true), color = SquidColor.Ink)
            Text("Copied and ready to send", style = authText(font, 11), color = SquidColor.Mute)
        }
        PressBox(
            onClick = onClose, reduced = reduced,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
        ) { V6Icon(XIcon, SquidColor.Mute, 17.dp) }
    }
}

@Composable
private fun LinkPreviewCard(
    mode: String,
    expiry: Double?,
    requirePassword: Boolean,
    viewOnly: Boolean,
    target: ShareTarget,
    font: FontFamily
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF20241F), Color(0xFF181B17))
                )
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = 0.07f)),
                contentAlignment = Alignment.Center
            ) { V6Icon(LinkIcon, SquidColor.Bone, 19.dp) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (mode == "public") "Public link" else "Private invite",
                    style = authText(font, 14, bold = true),
                    color = SquidColor.Ink
                )
                Text(
                    "squidcloud.vercel.app/s/••••••",
                    style = authText(font, 10),
                    color = SquidColor.Faint
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(SquidColor.Ok.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text("READY", style = authText(font, 8, bold = true), color = SquidColor.Ok)
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            MiniChip(if (mode == "public") "Anyone with link" else "Invited people", font)
            MiniChip(if (expiry == null) "No expiry" else "Expires in ${expiryLabel(expiry).lowercase()}", font)
            if (requirePassword) MiniChip("Password", font)
            if (viewOnly) MiniChip("View only", font)
            if (target.sizeBytes > 0) MiniChip(formatBytes(target.sizeBytes), font)
        }
    }
}

@Composable
private fun MiniChip(text: String, font: FontFamily) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(text, style = authText(font, 9, bold = true), color = SquidColor.Mute, maxLines = 1)
    }
}

@Composable
private fun SectionHeading(title: String, trailing: String, font: FontFamily) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = authText(font, 12, bold = true), color = SquidColor.Bone)
        Spacer(Modifier.weight(1f))
        Text(trailing.uppercase(), style = authText(font, 9, bold = true), color = SquidColor.Faint)
    }
}

@Composable
private fun AccessCard(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    sub: String,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = modifier
            .height(102.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) SquidColor.Brand.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.035f))
            .border(
                0.5.dp,
                if (selected) SquidColor.Brand.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(18.dp)
            )
            .padding(13.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                V6Icon(icon, if (selected) SquidColor.Brand else SquidColor.Mute, 19.dp)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(17.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, if (selected) SquidColor.Brand else Color.White.copy(alpha = 0.18f), CircleShape)
                        .background(if (selected) SquidColor.Brand else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) V6Icon(CheckSmallIcon, Color.Black, 10.dp)
                }
            }
            Column {
                Text(title, style = authText(font, 15, bold = true), color = SquidColor.Ink)
                Text(sub, style = authText(font, 10), color = SquidColor.Mute)
            }
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    sub: String,
    checked: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onChange: (Boolean) -> Unit
) {
    PressBox(
        onClick = { onChange(!checked) }, reduced = reduced,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(13.dp))
            .padding(horizontal = 2.dp, vertical = 9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            V6Icon(icon, if (checked) SquidColor.Brand else SquidColor.Faint, 17.dp)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = authText(font, 13, bold = true), color = SquidColor.Ink)
                Text(sub, style = authText(font, 10), color = SquidColor.Mute)
            }
            NativeSwitch(checked = checked, reduced = reduced)
        }
    }
}

@Composable
private fun NativeSwitch(checked: Boolean, reduced: Boolean) {
    val travel by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = tween(if (reduced) 1 else 180),
        label = "share-switch"
    )
    Box(
        Modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(if (checked) SquidColor.Brand else Color.White.copy(alpha = 0.10f))
    ) {
        Box(
            Modifier
                .padding(3.dp)
                .offset(x = travel)
                .size(18.dp)
                .clip(CircleShape)
                .background(if (checked) Color.Black else SquidColor.Mute)
        )
    }
}

@Composable
private fun MoreControls(
    expanded: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onToggle: () -> Unit
) {
    PressBox(
        onClick = onToggle, reduced = reduced,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(0.5.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            V6Icon(SlidersIcon, SquidColor.Mute, 17.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("More controls", style = authText(font, 13, bold = true), color = SquidColor.Ink)
                Text("Limits, regions, watermark, burn", style = authText(font, 10), color = SquidColor.Mute)
            }
            Text(if (expanded) "HIDE" else "SHOW", style = authText(font, 9, bold = true), color = SquidColor.Faint)
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, font: FontFamily, reduced: Boolean, onClick: () -> Unit) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) SquidColor.Bone else Color.White.copy(alpha = 0.045f))
            .border(0.5.dp, if (selected) SquidColor.Bone else Color.White.copy(alpha = 0.08f), RoundedCornerShape(99.dp))
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text,
            style = authText(font, 11, bold = selected),
            color = if (selected) Color.Black else SquidColor.Mute,
            maxLines = 1
        )
    }
}

@Composable
private fun EmailChips(emails: List<String>, font: FontFamily, onRemove: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        emails.forEach { email ->
            PressBox(
                onClick = { onRemove(email) }, reduced = false,
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(SquidColor.Brand.copy(alpha = 0.12f))
                    .border(0.5.dp, SquidColor.Brand.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(email, style = authText(font, 10), color = SquidColor.Bone, maxLines = 1)
                    Spacer(Modifier.width(5.dp))
                    V6Icon(XIcon, SquidColor.Faint, 10.dp)
                }
            }
        }
    }
}

@Composable
private fun CountryRail(
    codes: List<String>,
    selected: Set<String>,
    font: FontFamily,
    reduced: Boolean,
    onPick: (String) -> Unit
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        codes.forEach { code ->
            val active = code in selected
            PressBox(
                onClick = { onPick(code) }, reduced = reduced,
                modifier = Modifier
                    .height(30.dp)
                    .width(44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) SquidColor.Brand.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                    .border(
                        0.5.dp,
                        if (active) SquidColor.Brand.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.07f),
                        RoundedCornerShape(9.dp)
                    )
            ) {
                Text(
                    code,
                    style = authText(font, 10, bold = active),
                    color = if (active) SquidColor.Brand else SquidColor.Mute,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    font: FontFamily,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Text(label, style = authText(font, 10, bold = true), color = SquidColor.Faint)
        Spacer(Modifier.height(5.dp))
        ShareField(
            value = value,
            onValueChange = onValueChange,
            placeholder = "0",
            font = font,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
            modifier = Modifier.fillMaxWidth()
        )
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
        textStyle = authText(font, 13).copy(color = SquidColor.Ink),
        cursorBrush = SolidColor(SquidColor.Brand),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        modifier = modifier
            .height(47.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(13.dp))
            .padding(horizontal = 13.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isBlank()) Text(placeholder, style = authText(font, 12), color = SquidColor.Faint)
                inner()
            }
        }
    )
}

@Composable
private fun ResultCard(url: String, name: String, font: FontFamily, reduced: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .border(0.5.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(22.dp))
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        QrCodeImage(
            content = url,
            size = 168.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .padding(8.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(name, style = authText(font, 16, bold = true), color = SquidColor.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text("Scan, copy, or send this link", style = authText(font, 11), color = SquidColor.Mute)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Text(
                url,
                style = authText(font, 10),
                color = SquidColor.Bone,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResultAction("Copy", CopyIcon, font, reduced) { copyToClipboard(url) }
            ResultAction("Send", Share2Icon, font, reduced) { shareText(url, name) }
        }
    }
}

@Composable
private fun ResultAction(
    label: String,
    icon: ImageVector,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            V6Icon(icon, SquidColor.Bone, 14.dp)
            Spacer(Modifier.width(6.dp))
            Text(label, style = authText(font, 12, bold = true), color = SquidColor.Bone)
        }
    }
}

@Composable
private fun SheetFooter(
    hasResult: Boolean,
    busy: Boolean,
    font: FontFamily,
    reduced: Boolean,
    onCancel: () -> Unit,
    onCreate: () -> Unit,
    onDone: () -> Unit,
    onShare: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!hasResult) {
            PressBox(
                onClick = onCancel, reduced = reduced,
                modifier = Modifier
                    .height(54.dp)
                    .width(92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.05f))
            ) {
                Text("Cancel", style = authText(font, 13, bold = true), color = SquidColor.Mute)
            }
            PressBox(
                onClick = onCreate, reduced = reduced, enabled = !busy,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (busy) SquidColor.Bone.copy(alpha = 0.4f) else SquidColor.Bone)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (busy) SpokeSpinner(color = Color.Black, reduced = true, size = 18.dp)
                    else V6Icon(LinkIcon, Color.Black, 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (busy) "Creating…" else "Create link",
                        style = authText(font, 14, bold = true),
                        color = Color.Black
                    )
                }
            }
        } else {
            PressBox(
                onClick = onShare, reduced = reduced,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SquidColor.Bone)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(Share2Icon, Color.Black, 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Send link", style = authText(font, 14, bold = true), color = Color.Black)
                }
            }
            PressBox(
                onClick = onDone, reduced = reduced,
                modifier = Modifier
                    .height(54.dp)
                    .width(92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.05f))
            ) {
                Text("Done", style = authText(font, 13, bold = true), color = SquidColor.Mute)
            }
        }
    }
}
