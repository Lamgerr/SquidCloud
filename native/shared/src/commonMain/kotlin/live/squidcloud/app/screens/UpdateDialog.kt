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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.CheckSmallIcon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.AppRelease
import live.squidcloud.app.data.AppUpdater

/**
 * Blocking-but-dismissible release prompt. It opens once per app launch when
 * GitHub has a newer release than the installed build, shows the release
 * notes, and drives the same APK download/install path as Settings → Updates.
 */
@Composable
fun UpdateDialog(
    release: AppRelease,
    font: FontFamily,
    reduced: Boolean,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    fun install() {
        if (busy) return
        busy = true
        status = "Preparing update…"
        scope.launchIfActive {
            try {
                val result = AppUpdater.install(release) { update ->
                    progress = update.fraction
                    status = update.label
                }
                status = result
                done = result.startsWith("Installer opened", ignoreCase = true)
            } catch (e: Exception) {
                status = e.message ?: "Update failed. Please try again."
            } finally {
                busy = false
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(enabled = !busy) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .heightIn(max = 620.dp)
                .clickable(enabled = false) {}
                .clip(RoundedCornerShape(24.dp))
                .background(V6Color.Sheet)
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(V6Color.Sage.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) { V6Icon(DownloadIcon, V6Color.Sage, 21.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Update available", style = authText(font, 20, bold = true), color = V6Color.Ink)
                    Text("SquidCloud ${release.version}", style = authText(font, 11), color = V6Color.Mute)
                }
                PressBox(
                    onClick = { if (!busy) onDismiss() }, reduced = reduced,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White.copy(alpha = 0.06f))
                ) { V6Icon(XIcon, V6Color.Mute, 15.dp) }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "A new production build is ready. Install it to get the latest fixes and security updates.",
                style = authText(font, 12),
                color = V6Color.Mute
            )
            if (release.notes.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(12.dp)
                ) {
                    Text(release.notes.take(4000), style = authText(font, 11), color = V6Color.CodeText)
                }
            }
            if (busy || status != null) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(if (busy) progress.coerceIn(0.02f, 1f) else if (done) 1f else 0f)
                            .height(4.dp)
                            .background(if (done) V6Color.Sage else V6Color.Sage.copy(alpha = 0.7f))
                    )
                }
                Spacer(Modifier.height(7.dp))
                Text(status ?: "", style = authText(font, 10), color = if (done) V6Color.Sage else V6Color.Mute)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (!done) {
                    PressBox(
                        onClick = { if (!busy) onDismiss() }, reduced = reduced,
                        modifier = Modifier
                            .height(50.dp)
                            .width(104.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                    ) { Text("Later", style = authText(font, 13, bold = true), color = V6Color.Mute) }
                    PressBox(
                        onClick = {
                            if (!AppUpdater.canInstallPackages()) AppUpdater.openInstallSettings()
                            else install()
                        },
                        reduced = reduced, enabled = !busy,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (busy) V6Color.Sage.copy(alpha = 0.45f) else V6Color.Sage)
                    ) {
                        Text(
                            when {
                                busy -> "Installing…"
                                !AppUpdater.canInstallPackages() -> "Allow installs"
                                else -> "Update now"
                            },
                            style = authText(font, 13, bold = true),
                            color = V6Color.CtaInk,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    PressBox(
                        onClick = onDismiss, reduced = reduced,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V6Icon(CheckSmallIcon, V6Color.CtaInk, 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Done", style = authText(font, 13, bold = true), color = V6Color.CtaInk)
                        }
                    }
                }
            }
        }
    }
}
