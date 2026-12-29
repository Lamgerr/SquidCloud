package live.squidcloud.app.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
import live.squidcloud.app.data.shareText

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
 * Share preparation sheet, matching the web's EnhancedShareDialog rather than
 * creating a public link on the first tap. The sheet owns the options, shows
 * validation inline, and only calls the share RPC from the final action.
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
        scope.launch {
            try {
                val expiresAt = expiry?.let {
                    isoFromEpochMs(nowEpochMs() + (it * 86_400_000.0).toLong())
                }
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
                    watermarkEmail = watermark
                )
                val shareId = if (target.isFolder) {
                    api.createFolderShare(session, target.id, options).shareId
                } else {
                    api.createFileShare(session, target.id, options).shareId
                }
                val url = "$publicAppUrl/s/$shareId"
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
            .background(Color.Black.copy(alpha = 0.64f))
            .clickable { if (!busy) onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .clickable(enabled = false) {}
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(V6Color.Sheet)
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .imePadding()
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(V6Color.Sage.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) { V6Icon(if (target.isFolder) UsersIcon else Share2Icon, V6Color.Sage, 20.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (target.isFolder) "Share folder" else "Share file",
                        style = authText(font, 20, bold = true),
                        color = V6Color.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        target.name,
                        style = authText(font, 12),
                        color = V6Color.Mute,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PressBox(
                    onClick = { if (!busy) onDismiss() }, reduced = reduced,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White.copy(alpha = 0.06f))
                ) { V6Icon(XIcon, V6Color.Mute, 17.dp) }
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                if (resultUrl == null) {
                    SectionLabel("Who can open it", font)
                    Choice(
                        selected = mode == "public",
                        title = "Anyone with the link",
                        sub = "Public link · no account required",
                        icon = LinkIcon,
                        font = font,
                        reduced = reduced
                    ) { mode = "public" }
                    Choice(
                        selected = mode == "user_specific",
                        title = "Only specific people",
                        sub = "Invite by email address",
                        icon = UsersIcon,
                        font = font,
                        reduced = reduced
                    ) { mode = "user_specific" }
                    AnimatedVisibility(mode == "user_specific") {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ShareTextField(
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
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (emailInput.isNotBlank()) V6Color.Ink else Color.White.copy(alpha = 0.06f))
                                ) { V6Icon(CheckSmallIcon, if (emailInput.isNotBlank()) Color.Black else V6Color.Mute, 17.dp) }
                            }
                            if (emails.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                FlowChips(emails, font) { email ->
                                    emails = emails - email
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    SectionLabel("Link expires", font)
                    FlowChips(
                        EXPIRY_PRESETS.map { it.first },
                        font,
                        selected = EXPIRY_PRESETS.firstOrNull { it.second == expiry }?.first ?: "Never"
                    ) { label ->
                        expiry = EXPIRY_PRESETS.firstOrNull { it.first == label }?.second
                    }

                    Spacer(Modifier.height(22.dp))
                    SectionLabel("Protection", font)
                    ToggleRow(
                        icon = LockKeyholeIcon,
                        title = "Require a password",
                        sub = "Viewers enter it before the file unlocks",
                        checked = requirePassword,
                        font = font,
                        reduced = reduced
                    ) { requirePassword = it }
                    AnimatedVisibility(requirePassword) {
                        ShareTextField(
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
                        sub = "Preview is allowed; downloads are blocked",
                        checked = viewOnly,
                        font = font,
                        reduced = reduced
                    ) { viewOnly = it }
                    ToggleRow(
                        icon = MailIcon,
                        title = "Require email",
                        sub = "Ask the recipient to identify themselves",
                        checked = requireEmail,
                        font = font,
                        reduced = reduced
                    ) { requireEmail = it }
                    ShareTextField(
                        value = downloadLimit,
                        onValueChange = { downloadLimit = it.filter(Char::isDigit).take(5) },
                        placeholder = "Download limit (optional)",
                        font = font,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(18.dp))
                    PressBox(
                        onClick = { advanced = !advanced }, reduced = reduced,
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            V6Icon(SlidersIcon, V6Color.Mute, 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (advanced) "Hide advanced controls" else "Advanced controls",
                                style = authText(font, 13, bold = true),
                                color = V6Color.Mute
                            )
                            Spacer(Modifier.weight(1f))
                            Text(if (advanced) "−" else "+", style = authText(font, 18), color = V6Color.Mute)
                        }
                    }
                    AnimatedVisibility(advanced) {
                        Column {
                            ToggleRow(
                                icon = EyeIcon,
                                title = "Burn after reading",
                                sub = "Destroy the link after the first download",
                                checked = burn,
                                font = font,
                                reduced = reduced
                            ) { burn = it }
                            ToggleRow(
                                icon = LockKeyholeIcon,
                                title = "Lock to this device",
                                sub = "Only the first device that opens it can continue",
                                checked = deviceLock,
                                font = font,
                                reduced = reduced
                            ) { deviceLock = it }
                            ToggleRow(
                                icon = MailIcon,
                                title = "Watermark with email",
                                sub = "Embed the viewer's email in previews",
                                checked = watermark,
                                font = font,
                                reduced = reduced
                            ) { watermark = it }
                            ShareTextField(
                                value = maxViews,
                                onValueChange = { maxViews = it.filter(Char::isDigit).take(5) },
                                placeholder = "Maximum views (optional)",
                                font = font,
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("Allowed countries", style = authText(font, 12, bold = true), color = V6Color.Mute)
                            FlowChips(COUNTRY_CODES, font, selectedSet = allowedCountries) { code ->
                                allowedCountries = if (code in allowedCountries) allowedCountries - code else allowedCountries + code
                                blockedCountries = blockedCountries - code
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Blocked countries", style = authText(font, 12, bold = true), color = V6Color.Mute)
                            FlowChips(COUNTRY_CODES, font, selectedSet = blockedCountries) { code ->
                                blockedCountries = if (code in blockedCountries) blockedCountries - code else blockedCountries + code
                                allowedCountries = allowedCountries - code
                            }
                        }
                    }

                    if (target.sizeBytes > 0) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "${formatBytes(target.sizeBytes)} · encrypted in transit and at rest",
                            style = authText(font, 11),
                            color = V6Color.Mute
                        )
                    }
                } else {
                    ResultCard(resultUrl!!, target.name, font, reduced)
                }

                error?.let {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(V6Color.Coral.copy(alpha = 0.12f))
                            .border(0.5.dp, V6Color.Coral.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(it, style = authText(font, 12), color = Color(0xFFFFC1B7))
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (resultUrl == null) {
                    PressBox(
                        onClick = { if (!busy) onDismiss() }, reduced = reduced,
                        modifier = Modifier
                            .height(52.dp)
                            .width(104.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                    ) {
                        Text("Cancel", style = authText(font, 14, bold = true), color = V6Color.Mute)
                    }
                    PressBox(
                        onClick = { create() }, reduced = reduced, enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (busy) V6Color.Sage.copy(alpha = 0.45f) else V6Color.Sage)
                    ) {
                        Text(
                            if (busy) "Creating link…" else "Create share link",
                            style = authText(font, 14, bold = true),
                            color = V6Color.CtaInk
                        )
                    }
                } else {
                    PressBox(
                        onClick = { resultUrl?.let { shareText(it, target.name) } }, reduced = reduced,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                    ) {
                        Text("Send link", style = authText(font, 14, bold = true), color = V6Color.CtaInk)
                    }
                    PressBox(
                        onClick = { if (!busy) onDismiss() }, reduced = reduced,
                        modifier = Modifier
                            .height(52.dp)
                            .width(104.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                    ) {
                        Text("Done", style = authText(font, 14, bold = true), color = V6Color.Mute)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, font: FontFamily) {
    Text(
        text.uppercase(),
        style = authText(font, 10, bold = true),
        color = V6Color.Mute,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
    )
}

@Composable
private fun Choice(
    selected: Boolean,
    title: String,
    sub: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    font: FontFamily,
    reduced: Boolean,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) V6Color.Sage.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.04f))
            .border(
                0.5.dp,
                if (selected) V6Color.Sage.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center
            ) { V6Icon(icon, if (selected) V6Color.Sage else V6Color.Mute, 18.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = authText(font, 14, bold = true), color = V6Color.Ink)
                Text(sub, style = authText(font, 11), color = V6Color.Mute)
            }
            Box(
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .border(1.5.dp, if (selected) V6Color.Sage else V6Color.LineBtn, RoundedCornerShape(percent = 50))
                    .background(if (selected) V6Color.Sage else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                if (selected) V6Icon(CheckSmallIcon, V6Color.CtaInk, 12.dp)
            }
        }
    }
}

@Composable
private fun ToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .padding(horizontal = 4.dp, vertical = 9.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            V6Icon(icon, V6Color.Mute, 18.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = authText(font, 13, bold = true), color = V6Color.Ink)
                Text(sub, style = authText(font, 10), color = V6Color.Mute)
            }
            Box(
                Modifier
                    .width(40.dp)
                    .height(23.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (checked) V6Color.Sage else Color.White.copy(alpha = 0.10f))
            ) {
                Box(
                    Modifier
                        .padding(3.dp)
                        .size(17.dp)
                        .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (checked) V6Color.CtaInk else V6Color.Mute)
                )
            }
        }
    }
}

@Composable
private fun FlowChips(
    values: List<String>,
    font: FontFamily,
    selected: String? = null,
    selectedSet: Set<String> = emptySet(),
    onPick: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        values.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { value ->
                    val active = value == selected || value in selectedSet
                    PressBox(
                        onClick = { onPick(value) }, reduced = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) V6Color.Sage.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.045f))
                            .border(
                                0.5.dp,
                                if (active) V6Color.Sage.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(10.dp)
                            )
                    ) {
                        Text(
                            value,
                            style = authText(font, 11, bold = active),
                            color = if (active) V6Color.Sage else V6Color.Mute,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShareTextField(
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
        textStyle = authText(font, 13).copy(color = V6Color.Ink),
        cursorBrush = SolidColor(V6Color.Sage),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        modifier = modifier
            .padding(top = 6.dp)
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
            .padding(horizontal = 13.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (value.isBlank()) {
                    Text(placeholder, style = authText(font, 12), color = V6Color.Mute)
                }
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
            .clip(RoundedCornerShape(18.dp))
            .background(V6Color.Sage.copy(alpha = 0.10f))
            .border(0.5.dp, V6Color.Sage.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            V6Icon(CheckSmallIcon, V6Color.Sage, 18.dp)
            Spacer(Modifier.width(8.dp))
            Text("Share link ready", style = authText(font, 15, bold = true), color = V6Color.Ink)
        }
        Spacer(Modifier.height(6.dp))
        Text("The link was copied to your clipboard.", style = authText(font, 11), color = V6Color.Mute)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(12.dp)
        ) {
            Text(url, style = authText(font, 11), color = V6Color.CodeText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PressBox(
                onClick = { copyToClipboard(url) }, reduced = reduced,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.White.copy(alpha = 0.07f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(CopyIcon, V6Color.Mute, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", style = authText(font, 12, bold = true), color = V6Color.Mute)
                }
            }
            PressBox(
                onClick = { shareText(url, name) }, reduced = reduced,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.White.copy(alpha = 0.07f))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(Share2Icon, V6Color.Mute, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Share", style = authText(font, 12, bold = true), color = V6Color.Mute)
                }
            }
        }
    }
}
