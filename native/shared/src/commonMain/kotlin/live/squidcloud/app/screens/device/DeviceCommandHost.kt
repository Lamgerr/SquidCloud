package live.squidcloud.app.screens.device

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.data.AppPrefs
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.BridgeSession
import live.squidcloud.app.data.DeviceCommand
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.listStorage
import live.squidcloud.app.data.listStorageRoots
import live.squidcloud.app.data.readStorageFile
import live.squidcloud.app.data.requestMediaAccess
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.sha256Hex
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Color
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText
import live.squidcloud.app.screens.launchIfActive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private data class BridgeApproval(val command: DeviceCommand, val bridge: BridgeSession)

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun constantTimeEquals(a: String, b: String): Boolean {
    if (a.length != b.length) return false
    var diff = 0
    for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
    return diff == 0
}

/**
 * Executes web-queued work on the phone. File downloads run directly;
 * storage listing and pulls require the 6-digit code the web app shows, so
 * a stolen browser session cannot enumerate the device on its own.
 */
@Composable
fun DeviceCommandHost(api: SquidApi, session: AuthSession) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<BridgeApproval?>(null) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val approved = remember { mutableSetOf<String>() }

    suspend fun complete(command: DeviceCommand, result: JsonObject? = null, message: String? = null) {
        api.completeDeviceCommand(session, command.id, result, message)
    }

    suspend fun mediaGranted(): Boolean = withTimeoutOrNull(45_000) {
        val deferred = CompletableDeferred<Boolean>()
        requestMediaAccess { deferred.complete(it) }
        deferred.await()
    } ?: false

    suspend fun execute(command: DeviceCommand) {
        if (!api.claimDeviceCommand(session, command.id)) return
        try {
            when (command.kind) {
                "ping" -> complete(command, buildJsonObject { put("ok", true) })
                "download_file" -> {
                    val fileId = command.payload.text("fileId") ?: error("Missing file id")
                    val name = command.payload.text("name") ?: "SquidCloud file"
                    val mime = command.payload.text("mime") ?: "application/octet-stream"
                    val bytes = api.cloudDownloadFile(session, fileId)
                    val saved = saveToDownloads(name, mime, bytes)
                    complete(
                        command,
                        buildJsonObject {
                            put("saved", saved != null)
                            put("name", name)
                            put("size", bytes.size)
                        },
                        if (saved == null) "Could not write to Downloads" else null
                    )
                }
                "list_storage" -> {
                    if (!mediaGranted()) error("Photo access was denied on the phone")
                    when (command.payload.text("op") ?: "roots") {
                        "roots" -> {
                            val roots = listStorageRoots()
                            complete(
                                command,
                                buildJsonObject {
                                    put("roots", buildJsonArray {
                                        roots.forEach { root ->
                                            add(buildJsonObject {
                                                put("id", root.id)
                                                put("label", root.label)
                                                root.count?.let { put("count", it) }
                                            })
                                        }
                                    })
                                }
                            )
                        }
                        else -> {
                            val rootId = command.payload.text("rootId") ?: error("Missing root")
                            val entries = listStorage(rootId, 250)
                            complete(
                                command,
                                buildJsonObject {
                                    put("rootId", rootId)
                                    put("entries", buildJsonArray {
                                        entries.forEach { entry ->
                                            add(buildJsonObject {
                                                put("name", entry.name)
                                                put("path", entry.path)
                                                put("size", entry.sizeBytes)
                                                put("mime", entry.mime)
                                                entry.modifiedAt?.let { put("modified", it) }
                                                entry.folder?.let { put("folder", it) }
                                            })
                                        }
                                    })
                                }
                            )
                        }
                    }
                }
                "fetch_storage_file" -> {
                    if (!mediaGranted()) error("Photo access was denied on the phone")
                    val path = command.payload.text("path") ?: error("Missing storage path")
                    val name = command.payload.text("name") ?: "device-file"
                    val mime = command.payload.text("mime") ?: "application/octet-stream"
                    val bytes = readStorageFile(path, 80L * 1024 * 1024)
                        ?: error("File is larger than 80 MB or no longer available")
                    val uploaded = api.cloudUploadFile(
                        session = session,
                        name = name,
                        mime = mime,
                        bytes = bytes,
                        parentFolder = command.payload.text("folder")
                    )
                    complete(
                        command,
                        buildJsonObject {
                            put("fileId", uploaded.id)
                            put("name", uploaded.name)
                            put("size", uploaded.sizeBytes)
                        }
                    )
                }
                else -> complete(command, null, "Unsupported command: ${command.kind}")
            }
        } catch (e: Exception) {
            complete(command, null, e.message ?: "Command failed")
        }
    }

    LaunchedEffect(session.accessToken) {
        while (isActive) {
            if (pending == null) {
                val deviceId = AppPrefs.getString("native_device_row_id")
                if (!deviceId.isNullOrBlank()) {
                    val commands = runCatching { api.pollDeviceCommands(session, deviceId) }
                        .getOrDefault(emptyList())
                    for (command in commands) {
                        if (command.kind == "list_storage" || command.kind == "fetch_storage_file") {
                            val bridgeId = command.payload.text("bridgeId").orEmpty()
                            val bridge = runCatching { api.getBridgeSession(session, bridgeId) }.getOrNull()
                            val bridgeExpired = bridge != null &&
                                bridge.expiresAt.take(19) < live.squidcloud.app.data.nowIsoUtc().take(19)
                            if (bridge == null || bridgeExpired || bridge.status == "expired" || bridge.status == "denied") {
                                complete(command, null, "The device link expired. Start again from the web app.")
                                continue
                            }
                            if (bridge.status != "approved" && bridge.id !in approved) {
                                pending = BridgeApproval(command, bridge)
                                break
                            }
                        } else {
                            execute(command)
                        }
                    }
                }
            }
            delay(6_000)
        }
    }

    val approval = pending ?: return
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable { },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .widthIn(max = 430.dp)
                .padding(22.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF151614))
                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(26.dp))
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(V6Color.Sage.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    V6Icon(ShieldCheckIcon, V6Color.Sage, 20.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Approve device link", style = authText(FontFamily.Default, 17, bold = true), color = Color.White)
                    Text("Web app → this phone", style = authText(FontFamily.Default, 11), color = Color.White.copy(alpha = 0.5f))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Account settings on the web wants to browse Photos, Videos, Audio and Downloads on this phone. " +
                    "Enter the 6-digit code shown there to allow it.",
                style = authText(FontFamily.Default, 13).copy(lineHeight = 19.sp),
                color = Color.White.copy(alpha = 0.72f)
            )
            Spacer(Modifier.height(18.dp))
            BasicTextField(
                value = code,
                onValueChange = { raw ->
                    code = raw.filter { it.isDigit() }.take(6)
                    error = null
                },
                singleLine = true,
                cursorBrush = SolidColor(V6Color.Sage),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                textStyle = authText(FontFamily.Monospace, 26, bold = true).copy(
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    letterSpacing = 9.sp
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(
                        0.5.dp,
                        if (error != null) Color(0xFFD97B6C) else Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(vertical = 14.dp)
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = authText(FontFamily.Default, 11), color = Color(0xFFD97B6C))
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(99.dp))
                        .clickable(enabled = !busy) {
                            pending = null
                            code = ""
                            error = null
                            scope.launchIfActive {
                                runCatching {
                                    api.completeDeviceCommand(session, approval.command.id, null, "Denied on the phone")
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Deny", style = authText(FontFamily.Default, 13, bold = true), color = Color.White)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(V6Color.Sage)
                        .clickable(enabled = !busy) {
                            if (code.length != 6) {
                                error = "Enter the 6-digit code"
                                return@clickable
                            }
                            busy = true
                            scope.launchIfActive {
                                try {
                                    val expected = sha256Hex(code + approval.bridge.codeSalt)
                                    if (!constantTimeEquals(expected, approval.bridge.codeHash)) {
                                        error = "That code doesn't match the web app"
                                        return@launchIfActive
                                    }
                                    if (!api.approveBridgeSession(session, approval.bridge.id)) {
                                        error = "The phone could not prove its identity. Revoke and re-add it."
                                        return@launchIfActive
                                    }
                                    approved.add(approval.bridge.id)
                                    pending = null
                                    code = ""
                                    execute(approval.command)
                                } catch (e: Exception) {
                                    error = e.message ?: "Could not approve"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        SpokeSpinner(color = V6Color.CtaInk, reduced = false, size = 18.dp)
                    } else {
                        Text("Approve", style = authText(FontFamily.Default, 13, bold = true), color = V6Color.CtaInk)
                    }
                }
            }
        }
    }
}
