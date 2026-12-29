package live.squidcloud.app.screens

import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.HardDriveIcon
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.data.AppAccess
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.openUrl
import live.squidcloud.app.data.prefersReducedMotion
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidType

/** Native counterpart of `mobile references/sqc-blocked.html` (VPN, datacenter
 *  and region blocks). The gate is decided server-side by `app-access`; this
 *  screen only reports the decision and offers a retry. */
@Composable
fun AccessBlockedScreen(
    access: AppAccess,
    checking: Boolean,
    publicAppUrl: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val font = remember { authFontFamily() }
    val reduced = remember { prefersReducedMotion() }
    var copied by remember { mutableStateOf(false) }

    val tag = when (access.type) {
        "vpn" -> "VPN detected"
        "datacenter" -> "Network blocked"
        else -> "Region blocked"
    }
    val headline = when (access.type) {
        "vpn" -> "Turn off\nyour VPN"
        "datacenter" -> "This network\nisn’t allowed"
        else -> "Not available\nin your region"
    }
    val body = when (access.type) {
        "vpn" -> "SquidCloud can’t be opened over a VPN. Disconnect it, then check again."
        "datacenter" -> "Your connection comes from a datacenter or proxy. Switch to mobile data or home Wi-Fi."
        else -> "SquidCloud can’t be used from your current location."
    }
    val detected = access.detected.ifBlank { access.country ?: "Restricted network" }
    val reference = access.reference.ifBlank { "SQC-ACCESS" }

    Column(
        modifier
            .fillMaxSize()
            .background(Color(0xFF101110))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PixelMark(size = 40.dp)
        Spacer(Modifier.height(40.dp))
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(SquidColor.Brand.copy(alpha = 0.16f))
                .border(1.dp, SquidColor.Brand.copy(alpha = 0.38f), RoundedCornerShape(percent = 50)),
            contentAlignment = Alignment.Center
        ) {
            V6Icon(
                if (access.type == "datacenter") HardDriveIcon else ShieldCheckIcon,
                SquidColor.Brand,
                42.dp
            )
        }
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(SquidColor.Brand.copy(alpha = 0.12f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(SquidColor.Brand))
            Spacer(Modifier.width(8.dp))
            Text(
                tag,
                style = authText(font, 12, bold = true),
                color = SquidColor.Brand
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            headline,
            style = authText(font, 36, bold = true).copy(lineHeight = 41.sp),
            color = SquidColor.Ink,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            body,
            style = authText(font, 15).copy(lineHeight = 22.sp),
            color = V6Color.Mute,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1B1A))
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Detected", style = authText(font, 13), color = V6Color.Mute)
                Spacer(Modifier.weight(1f))
                Text(detected, style = authText(font, 13, bold = true), color = SquidColor.Ink)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF2B2D2B)))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reference", style = authText(font, 13), color = V6Color.Mute)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .clickable {
                            copyToClipboard(reference)
                            copied = true
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(reference, style = authText(font, 12, bold = true), color = SquidColor.Brand)
                    Spacer(Modifier.width(6.dp))
                    V6Icon(CopyIcon, SquidColor.Brand, 13.dp)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (checking) Color(0xFF252725) else SquidColor.Brand)
                .clickable(enabled = !checking) { onRetry() },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (checking) {
                    SpokeSpinner(color = SquidColor.Ink, reduced = reduced, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    if (checking) "Checking…" else if (copied) "Reference copied · Check again" else "Check again",
                    style = authText(font, 15, bold = true),
                    color = if (checking) V6Color.Mute else V6Color.CtaInk
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(99.dp))
                .border(1.dp, Color(0xFF555855), RoundedCornerShape(99.dp))
                .clickable {
                    copyToClipboard(reference)
                    openUrl("mailto:hellosquidcloud@gmail.com?subject=Access%20blocked%20$reference")
                },
            contentAlignment = Alignment.Center
        ) {
            Text("Report a problem", style = authText(font, 14, bold = true), color = SquidColor.Ink)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "SquidCloud enforces VPN, datacenter and region checks before any key is unlocked.",
            style = authText(font, 11),
            color = V6Color.Mute.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Text(
            publicAppUrl.removePrefix("https://").trimEnd('/'),
            style = authText(font, 10).copy(fontFamily = FontFamily.Monospace),
            color = V6Color.Mute.copy(alpha = 0.45f)
        )
    }
}
