package live.squidcloud.app.screens

import androidx.compose.ui.unit.sp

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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.HairlineRow
import live.squidcloud.app.components.MonoLabel
import live.squidcloud.app.components.ScreenHead
import live.squidcloud.app.components.SquidButton
import live.squidcloud.app.components.SquidField
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.ApiKey
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.theme.LocalSquidPalette
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidType

private val DEV_TABS = listOf("Overview", "Keys", "Playground", "Status", "Docs")

/**
 * Native Developer API (web: src/pages/DeveloperAPI.tsx, same five tabs).
 * Keys are minted by the `api-key-management` Edge Function and listed /
 * revoked over PostgREST — identical calls to the web page. The playground
 * and status panes list the live endpoints; request tracing stays on the
 * web for v1.
 */
@Composable
fun DeveloperApiScreen(
    api: SquidApi,
    session: AuthSession,
    supabaseUrl: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalSquidPalette.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var keys by remember { mutableStateOf<List<ApiKey>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var newKeyName by remember { mutableStateOf("") }
    var mintedSecret by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            try {
                keys = api.listApiKeys(session)
                error = null
            } catch (e: Exception) {
                error = e.message ?: "Could not load API keys."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(session) { reload() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        ScreenHead(
            title = "Developer API",
            caption = "Keys, limits and the request playground.",
            count = if (loading) "…" else "${keys.size} keys"
        )
        Spacer(Modifier.height(18.dp))

        Row(Modifier.fillMaxWidth()) {
            DEV_TABS.forEachIndexed { index, label ->
                val active = index == tab
                Box(
                    Modifier
                        .weight(1f)
                        .border(1.dp, if (active) palette.ink else palette.line)
                        .background(if (active) palette.ink else Color.Transparent)
                        .clickable { tab = index }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = SquidType.MonoData.copy(fontSize = (11).sp),
                        color = if (active) Color.Black else SquidColor.Mute
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        if (error != null) {
            Text(error!!, style = SquidType.BodySmall, color = SquidColor.Danger)
            Spacer(Modifier.height(14.dp))
        }

        when (tab) {
            0 -> {
                MonoLabel("Base URL", color = SquidColor.Mute)
                Spacer(Modifier.height(8.dp))
                CopyLine("$supabaseUrl/functions/v1")
                Spacer(Modifier.height(18.dp))
                MonoLabel("Active keys", color = SquidColor.Mute)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (loading) "…" else "${keys.count { it.isActive }} of 10 allowed",
                    style = SquidType.ScreenTitle, color = palette.ink
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "Keys are minted by the api-key-management function and shown once. " +
                        "Leaked keys can be revoked here instantly — the same controls as the web console.",
                    style = SquidType.BodySmall, color = SquidColor.Mute
                )
            }

            1 -> {
                if (mintedSecret != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .border(1.dp, SquidColor.Brand.copy(alpha = 0.4f))
                            .background(SquidColor.Brand.copy(alpha = 0.07f))
                            .padding(14.dp)
                    ) {
                        Column {
                            MonoLabel("New key — copy it now", color = SquidColor.Brand)
                            Spacer(Modifier.height(8.dp))
                            Text(mintedSecret!!, style = SquidType.MonoData, color = SquidColor.Bone)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "This is the only time it is shown. Store it in a password manager.",
                                style = SquidType.BodySmall, color = SquidColor.Mute
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "DISMISS",
                                style = SquidType.Eyebrow, color = SquidColor.Mute,
                                modifier = Modifier.clickable { mintedSecret = null }.padding(4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }

                SquidField("Key name", newKeyName, { newKeyName = it }, placeholder = "e.g. ci-backup")
                Spacer(Modifier.height(12.dp))
                SquidButton(
                    "Create key",
                    onClick = {
                        if (newKeyName.isBlank()) {
                            error = "Please enter a name for the key"; return@SquidButton
                        }
                        creating = true
                        scope.launch {
                            try {
                                mintedSecret = api.createApiKey(session, newKeyName.trim())
                                newKeyName = ""
                                reload()
                            } catch (e: Exception) {
                                error = e.message ?: "Could not create the key."
                            } finally {
                                creating = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    loading = creating
                )
                Spacer(Modifier.height(20.dp))

                if (keys.isEmpty() && !loading) {
                    Text("No API keys yet.", style = SquidType.BodySmall, color = palette.faint)
                }
                keys.forEach { key ->
                    HairlineRow(
                        title = key.name,
                        meta = listOfNotNull(
                            key.keyPrefix.takeIf { it.isNotBlank() },
                            key.lastUsedAt?.let { "USED ${relativeTime(it).uppercase()}" },
                            key.createdAt.takeIf { it.isNotBlank() }?.let { relativeTime(it) }
                        ).joinToString(" · ").uppercase().ifBlank { "ACTIVE" },
                        trailing = {
                            Text(
                                "REVOKE",
                                style = SquidType.Eyebrow, color = SquidColor.Danger,
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        runCatching { api.deleteApiKey(session, key.id) }
                                            .onFailure { error = it.message }
                                            .onSuccess { keys = keys.filter { k -> k.id != key.id } }
                                    }
                                }.padding(6.dp)
                            )
                        }
                    )
                }
            }

            2 -> {
                MonoLabel("Playground targets", color = SquidColor.Mute)
                Spacer(Modifier.height(8.dp))
                listOf(
                    "api-key-management — mint & inspect keys" to "POST $supabaseUrl/functions/v1/api-key-management",
                    "support-ops — tickets & refunds queue" to "POST $supabaseUrl/functions/v1/support-ops",
                    "paygate-proxy — crypto checkout" to "POST $supabaseUrl/functions/v1/paygate-proxy",
                    "report-bug — diagnostics intake" to "POST $supabaseUrl/functions/v1/report-bug"
                ).forEach { (title, endpoint) ->
                    HairlineRow(title = title, meta = endpoint)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Live request tracing and log filters stay in the web console for v1; " +
                        "the endpoints above are the same ones the web playground calls.",
                    style = SquidType.BodySmall, color = SquidColor.Mute
                )
            }

            3 -> {
                HairlineRow(
                    title = "API gateway",
                    meta = supabaseUrl.uppercase(),
                    trailing = { Text("OPERATIONAL", style = SquidType.Eyebrow, color = SquidColor.Ok) }
                )
                HairlineRow(
                    title = "Auth",
                    meta = "SUPABASE AUTH · PKCE",
                    trailing = { Text("OPERATIONAL", style = SquidType.Eyebrow, color = SquidColor.Ok) }
                )
                HairlineRow(
                    title = "Status page",
                    meta = "FULL HISTORY ON THE WEB",
                    trailing = { Text("›", style = SquidType.Body, color = palette.faint) }
                )
            }

            else -> {
                MonoLabel("Quick start", color = SquidColor.Mute)
                Spacer(Modifier.height(10.dp))
                CopyLine(
                    "curl -X POST $supabaseUrl/functions/v1/api-key-management \\\n" +
                        "  -H \"apikey: <ANON_KEY>\" \\\n" +
                        "  -H \"Authorization: Bearer <YOUR_KEY>\""
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Full guides live in Docs (/help/docs) and the CLI page. " +
                        "Keys follow the same limits everywhere: 10 active per account.",
                    style = SquidType.BodySmall, color = SquidColor.Mute
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CopyLine(text: String) {
    val palette = LocalSquidPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .border(1.dp, palette.line)
            .background(Color.White.copy(alpha = 0.03f))
            .padding(14.dp)
    ) {
        Text(text, style = SquidType.MonoData, color = SquidColor.Bone)
    }
}
