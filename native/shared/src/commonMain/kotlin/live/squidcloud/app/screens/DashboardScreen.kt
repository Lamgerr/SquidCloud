package live.squidcloud.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.HairlineRow
import live.squidcloud.app.components.MonoLabel
import live.squidcloud.app.components.ScreenHead
import live.squidcloud.app.components.SquidButton
import live.squidcloud.app.components.SquidChip
import live.squidcloud.app.components.SquidField
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.FolderItem
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.SharedFileInfo
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.nowEpochSec
import live.squidcloud.app.data.pendingSharedFiles
import live.squidcloud.app.theme.LocalSquidPalette
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidType

/**
 * Native My Files (web: src/pages/Dashboard.tsx → FilesPage). v1 scope is
 * deliberately listing-only: folders, search filter, and file rows with
 * size + relative time, over the same PostgREST queries the web uses.
 * Upload/download/preview join once the TS-core bridge carries the vault
 * crypto (encrypt/decrypt) — see TsCoreBridge. Tapping a file reports the
 * locked state honestly instead of pretending to open it.
 */
@Composable
fun DashboardScreen(
    api: SquidApi,
    session: AuthSession,
    modifier: Modifier = Modifier
) {
    val palette = LocalSquidPalette.current
    var files by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var folders by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var currentFolder by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var sharedQueue by remember { mutableStateOf<List<SharedFileInfo>>(emptyList()) }

    LaunchedEffect(Unit) {
        sharedQueue = runCatching { pendingSharedFiles() }.getOrDefault(emptyList())
    }

    // Master-key setup prompt (web: AuthContext shows VaultSetupDialog when
    // sign-in finds no master_keys row; here it lives on the Files surface).
    val vaultScope = rememberCoroutineScope()
    var vaultExists by remember { mutableStateOf<Boolean?>(null) }
    var vaultPromptOpen by remember { mutableStateOf(false) }
    var vaultPw by remember { mutableStateOf("") }
    var vaultBusy by remember { mutableStateOf(false) }
    var vaultTick by remember { mutableStateOf(0) }

    LaunchedEffect(session, vaultTick) {
        vaultExists = runCatching { api.getVaultMeta(session) }.getOrNull() != null
    }

    LaunchedEffect(session, currentFolder, reloadTick) {
        loading = true
        error = null
        try {
            folders = api.listFolders(session, null)
            files = api.listFiles(session, currentFolder)
        } catch (e: Exception) {
            error = e.message ?: "Could not load your files."
        } finally {
            loading = false
        }
    }

    val visible = remember(files, query) {
        if (query.isBlank()) files else files.filter { it.name.contains(query, ignoreCase = true) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        ScreenHead(
            title = if (currentFolder == null) "My Files" else currentFolder!!,
            caption = "Sealed on your device. Only you can read these.",
            count = if (loading) "…" else "${visible.size}"
        )
        Spacer(Modifier.height(18.dp))
        SquidField("Search", query, { query = it }, placeholder = "Filter this folder…")
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .border(1.dp, if (currentFolder == null) palette.ink else palette.line)
                    .background(if (currentFolder == null) palette.ink else Color.Transparent)
                    .clickable { currentFolder = null; notice = null }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    "ROOT",
                    style = SquidType.MonoData,
                    color = if (currentFolder == null) Color.Black else SquidColor.Mute
                )
            }
            folders.forEach { folder ->
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .border(1.dp, if (currentFolder == folder.name) palette.ink else palette.line)
                        .background(if (currentFolder == folder.name) palette.ink else Color.Transparent)
                        .clickable { currentFolder = folder.name; notice = null }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        folder.name.uppercase(),
                        style = SquidType.MonoData,
                        color = if (currentFolder == folder.name) Color.Black else SquidColor.Mute
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "Refresh",
                style = SquidType.MonoData, color = SquidColor.Mute,
                modifier = Modifier.clickable { reloadTick++ }.padding(8.dp)
            )
        }
        Spacer(Modifier.height(18.dp))

        if (notice != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, palette.line)
                    .background(Color.White.copy(alpha = 0.03f))
                    .padding(13.dp)
            ) {
                Text(notice!!, style = SquidType.BodySmall, color = SquidColor.Mute)
            }
            Spacer(Modifier.height(14.dp))
        }

        if (vaultExists != null && !VaultSession.isUnlocked) {
            val exists = vaultExists == true
            Box(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, palette.line)
                    .background(Color.White.copy(alpha = 0.03f))
                    .padding(14.dp)
            ) {
                Column {
                    MonoLabel(if (exists) "Vault locked" else "Create your vault", color = SquidColor.Mute)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (exists) "Unlock with your master password to open sealed files."
                        else "Set a master password. Your vault key is sealed with it before anything moves.",
                        style = SquidType.BodySmall, color = SquidColor.Mute
                    )
                    Spacer(Modifier.height(10.dp))
                    if (vaultPromptOpen) {
                        SquidField(
                            "Master password", vaultPw, { vaultPw = it },
                            placeholder = "At least 8 characters", password = true
                        )
                        Spacer(Modifier.height(10.dp))
                        SquidButton(
                            if (exists) "Unlock vault" else "Create vault",
                            loading = vaultBusy,
                            onClick = {
                                vaultBusy = true
                                vaultScope.launch {
                                    val result = runCatching {
                                        if (exists) api.unlockVaultWithPassword(session, vaultPw)
                                        else {
                                            api.createVault(session, vaultPw)
                                            true
                                        }
                                    }
                                    vaultBusy = false
                                    result.onSuccess { ok ->
                                        if (ok) {
                                            vaultPromptOpen = false
                                            vaultPw = ""
                                            vaultTick++
                                            notice = "Vault unlocked on this device."
                                        } else {
                                            notice = "No vault exists yet."
                                        }
                                    }.onFailure { notice = it.message }
                                }
                            },
                            modifier = Modifier.width(170.dp)
                        )
                    } else {
                        SquidButton(
                            if (exists) "Unlock vault" else "Create vault",
                            ghost = true,
                            modifier = Modifier.width(170.dp),
                            onClick = { vaultPromptOpen = true }
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (sharedQueue.isNotEmpty()) {
            MonoLabel("Shared into SquidCloud", color = SquidColor.Mute)
            Spacer(Modifier.height(8.dp))
            sharedQueue.forEach { shared ->
                HairlineRow(
                    title = shared.name,
                    meta = listOfNotNull(
                        formatBytes(shared.sizeBytes).takeIf { shared.sizeBytes > 0 },
                        "QUEUED ON THIS DEVICE"
                    ).joinToString(" · "),
                    onClick = {
                        notice = "\"${shared.name}\" is queued on this device. Sealing + upload arrive " +
                            "with the TypeScript core — nothing has left this device yet."
                    },
                    trailing = { Text("›", style = SquidType.Body, color = palette.faint) }
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        when {
            loading -> Text("Loading vault index…", style = SquidType.MonoData, color = palette.faint)

            error != null -> {
                Text(error!!, style = SquidType.BodySmall, color = SquidColor.Danger)
                Spacer(Modifier.height(12.dp))
                SquidButton("Retry", onClick = { reloadTick++ }, modifier = Modifier.width(140.dp), ghost = true)
            }

            visible.isEmpty() -> {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .border(1.dp, palette.line)
                        .padding(vertical = 44.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MonoLabel("Nothing here yet", color = SquidColor.Mute)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (query.isBlank()) "Uploads land here once the encrypted upload path ships in the native app."
                            else "No files match \"$query\" in this folder.",
                            style = SquidType.BodySmall, color = palette.faint
                        )
                    }
                }
            }

            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(visible, key = { it.id }) { file ->
                    HairlineRow(
                        title = file.name,
                        meta = listOfNotNull(
                            formatBytes(file.sizeBytes),
                            relativeTime(file.createdAt),
                            if (file.encrypted) "SEALED" else null,
                            if (file.shared) "SHARED" else null
                        ).joinToString(" · "),
                        onClick = {
                            notice = "\"${file.name}\" is sealed with your vault key. " +
                                "Opening files in the native app arrives with the TypeScript crypto core — " +
                                "the web app can open it today."
                        },
                        trailing = {
                            Text("›", style = SquidType.Body, color = palette.faint)
                        }
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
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
