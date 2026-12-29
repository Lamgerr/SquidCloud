package live.squidcloud.app.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ActivityIcon
import live.squidcloud.app.components.icons.BookOpenIcon
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.CodeIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.HardDriveIcon
import live.squidcloud.app.components.icons.KeyRoundIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.data.ApiKey
import live.squidcloud.app.data.ApiUsageStats
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.EndpointHealth
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.prefersReducedMotion

private enum class DevPage { Home, Keys, Status, Docs }

private data class DocEndpoint(
    val method: String,
    val path: String,
    val description: String,
    val group: String = "Files"
)

/** Endpoint list from src/components/DeveloperAPIMobile.tsx (cloudbliss-api v4). */
private val DOC_ENDPOINTS = listOf(
    DocEndpoint("GET", "/files", "List every file and folder you own. Paginate with limit/offset.", "Files"),
    DocEndpoint("GET", "/files/:id/metadata", "Metadata, chunk layout and encryption version for one file.", "Files"),
    DocEndpoint("GET", "/download/:id", "Download the decrypted file. Add ?signed=true for raw B2 URLs and the key.", "Files"),
    DocEndpoint("DELETE", "/files/:id", "Move a file to trash (soft delete).", "Files"),
    DocEndpoint("GET", "/search", "Search by name, MIME type or metadata.", "Files"),
    DocEndpoint("POST", "/upload", "Start an upload. Returns signed B2 URLs and the raw key — save the key once.", "Uploads"),
    DocEndpoint("POST", "/upload/complete", "Verify chunks, seal them as RES54 v2 and register the file.", "Uploads"),
    DocEndpoint("POST", "/files/upload/init", "Legacy chunked-upload initializer.", "Uploads"),
    DocEndpoint("POST", "/files/upload/complete", "Legacy upload finalizer.", "Uploads"),
    DocEndpoint("POST", "/stream/init", "Create a 120-second streaming session token.", "Streaming"),
    DocEndpoint("GET", "/stream", "Range-proxy an encrypted file with server-side decrypt.", "Streaming"),
    DocEndpoint("GET", "/user", "Profile, credit balance and storage usage (alias /whoami).", "Account"),
    DocEndpoint("GET", "/keys", "List the API keys on this account.", "Account"),
    DocEndpoint("GET", "/storage", "Storage used and quota.", "Account"),
    DocEndpoint("GET", "/health", "Public health probe; no key required.", "System")
)

/**
 * Developer API rebuilt from mobile references/sqc-developerapi.html
 * (home / keys / status / docs, Playground removed) and wired to the same
 * backend as src/components/DeveloperAPIMobile.tsx + ApiKeyManagement.tsx:
 * api-key-management for minting, PostgREST api_keys for listing/deleting,
 * api_request_logs/api_credits for usage, and live cloudbliss-api probes.
 */
@Composable
fun DeveloperApiScreen(
    api: SquidApi,
    session: AuthSession,
    supabaseUrl: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpenAccount: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val reduced = remember { live.squidcloud.app.data.prefersReducedMotion() }
    val font = remember { authFontFamily() }
    val baseUrl = remember(supabaseUrl) {
        supabaseUrl.trimEnd('/').ifBlank { "https://aouqcwbdoyrccjcrhzzi.supabase.co" } +
            "/functions/v1/cloudbliss-api"
    }

    val toast = remember { V6ToastState() }
    val sheet = remember { V6SheetController(scope, toast, reduced) }

    var page by remember { mutableStateOf(DevPage.Home) }
    var opened by remember { mutableStateOf(false) }
    val openAnim = remember { Animatable(0f) }
    val openAlpha = remember { Animatable(0f) }

    var keys by remember { mutableStateOf<List<ApiKey>>(emptyList()) }
    var usage by remember { mutableStateOf(ApiUsageStats()) }
    var keysLoading by remember { mutableStateOf(true) }
    var usageLoading by remember { mutableStateOf(true) }

    var health by remember { mutableStateOf<List<EndpointHealth>>(emptyList()) }
    var healthLoading by remember { mutableStateOf(false) }

    var keyName by remember { mutableStateOf("") }
    var mintedSecret by remember { mutableStateOf("") }
    var keyLimit by remember { mutableIntStateOf(24) }
    var docQuery by remember { mutableStateOf("") }

    fun openPage(next: DevPage) {
        page = next
        // Reset any open detail slide back to its start before animating in.
        scope.launchIfActive {
            if (!opened) {
                openAnim.snapTo(0f)
                openAlpha.snapTo(0f)
            }
            opened = true
            launch { openAnim.animateTo(1f, tween(if (reduced) 1 else 700, easing = VarE)) }
            launch { openAlpha.animateTo(1f, tween(if (reduced) 1 else 700, easing = CssEase)) }
        }
        if (next == DevPage.Keys) {
            keyLimit = 24
            scope.launchIfActive {
                keysLoading = true
                runSuspendCatching { api.listApiKeys(session) }
                    .onSuccess { keys = it }
                    .onFailure { toast.show(it.message ?: "Failed to load API keys") }
                keysLoading = false
            }
        }
        if (next == DevPage.Status) {
            scope.launchIfActive {
                healthLoading = true
                health = runSuspendCatching { api.checkApiHealth() }.getOrDefault(emptyList())
                healthLoading = false
            }
        }
    }

    fun closePage() {
        opened = false
        scope.launchIfActive {
            launch { openAnim.animateTo(0f, tween(if (reduced) 1 else 700, easing = VarE)) }
            launch { openAlpha.animateTo(0f, tween(if (reduced) 1 else 700, easing = CssEase)) }
            if (!opened) page = DevPage.Home
        }
    }

    fun copy(value: String, message: String) {
        copyToClipboard(value)
        toast.show(message)
    }

    fun newKeySheet() {
        keyName = ""
        sheet.open(
            V6SheetSpec(
                title = "New API key",
                okText = "Create",
                check = { if (keyName.isBlank()) "Name the key" else null },
                apply = {
                    val secret = api.createApiKey(session, keyName.trim())
                    mintedSecret = secret
                    keys = runSuspendCatching { api.listApiKeys(session) }.getOrElse {
                        keys + ApiKey(id = "new-${secret.takeLast(6)}", name = keyName.trim(), keyPrefix = secret.take(12))
                    }
                    // Follow-up sheet: the secret is shown exactly once.
                    sheet.open(
                        V6SheetSpec(
                            title = "Copy it now",
                            okText = "Done",
                            apply = { toast.show("Key created") },
                            content = {
                                Column {
                                    Text(
                                        "This key is shown only once. Store it in a password manager.",
                                        style = authText(font, 13),
                                        color = V6Color.Mute
                                    )
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 18.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color.Black)
                                            .clickable { copy(mintedSecret, "Key copied") }
                                            .padding(horizontal = 18.dp, vertical = 14.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            V6Icon(LockKeyholeIcon, V6Color.Sage, 16.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                mintedSecret,
                                                style = authText(font, 13).copy(fontSize = 13.sp),
                                                color = V6Color.Ink
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    )
                },
                content = {
                    V6Field("Key name", keyName, { keyName = it }, font)
                }
            )
        )
    }

    fun revokeSheet(key: ApiKey) {
        sheet.open(
            V6SheetSpec(
                title = "Revoke key?",
                okText = "Revoke",
                danger = true,
                apply = {
                    api.deleteApiKey(session, key.id)
                    keys = keys.filterNot { it.id == key.id }
                    toast.show("Key revoked")
                },
                content = {
                    Text(
                        "Apps using it stop working.",
                        style = authText(font, 13),
                        color = V6Color.Mute
                    )
                }
            )
        )
    }

    LaunchedEffect(session) {
        runSuspendCatching { api.listApiKeys(session) }
            .onSuccess { keys = it }
            .onFailure { toast.show(it.message ?: "Failed to load API keys") }
        keysLoading = false
        runSuspendCatching { api.getApiUsageStats(session) }
            .onSuccess { usage = it }
        usageLoading = false
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(V6Color.Bg)) {
        val split = maxWidth >= 840.dp || (maxHeight < 500.dp && maxWidth > maxHeight * 1.4f)
        val rootMaxHeight = maxHeight

        @Composable
        fun pageContent(
            modifier: Modifier,
            content: @Composable ColumnScope.() -> Unit
        ) {
            Column(
                modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = rootMaxHeight)
                        .padding(PaddingValues(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 48.dp))
                        .imePadding()
                ) {
                    content()
                }
            }
        }

        @Composable
        fun homeBody() {
            pageContent(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    V6RoundButton(onClick = onBack, reduced = reduced, description = "Back", size = 44.dp) {
                        V6Icon(ChevronLeftIcon, V6Color.Ink, 20.dp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(V6Color.Sage.copy(alpha = 0.12f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(V6Color.Sage))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (health.any { !it.online } && health.isNotEmpty()) "DEGRADED" else "LIVE",
                                style = authText(font, 10, bold = true).copy(letterSpacing = 1.2.sp),
                                color = V6Color.Sage
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(V6Color.Ink)
                                .clickable { onOpenAccount() },
                            contentAlignment = Alignment.Center
                        ) {
                            val initial = remember(session.email, session.fullName) {
                                (session.fullName.ifBlank { null } ?: session.email)
                                    .firstOrNull()?.uppercase() ?: "A"
                            }
                            Text(initial, style = authText(font, 18, bold = true), color = Color.Black)
                        }
                    }
                }
                Text(
                    "DEVELOPER PLATFORM",
                    style = authText(font, 10, bold = true).copy(letterSpacing = 2.0.sp),
                    color = V6Color.Mute,
                    modifier = Modifier.padding(top = 26.dp)
                )
                Text(
                    "Ship on SquidCloud",
                    style = authText(font, 34, bold = true).copy(lineHeight = 38.sp),
                    color = V6Color.Ink,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(
                    "Encrypted storage, API keys and live usage in one place.",
                    style = authText(font, 14),
                    color = V6Color.Mute,
                    modifier = Modifier.padding(top = 7.dp)
                )

                DevHeroCard(
                    baseUrl = baseUrl,
                    requests = if (usageLoading) "…" else formatCount(usage.requestsMonth),
                    keys = if (keysLoading) "…" else keys.size.toString(),
                    credits = if (usageLoading) "…" else (usage.creditsRemaining?.let { formatCount(it) } ?: "∞"),
                    font = font,
                    reduced = reduced,
                    onCopy = { copy(baseUrl, "Base URL copied") }
                )

                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "TODAY",
                        style = authText(font, 10, bold = true).copy(letterSpacing = 1.8.sp),
                        color = V6Color.Mute
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (usageLoading) "…" else "${formatCount(usage.requestsToday)} requests",
                        style = authText(font, 12, bold = true).copy(fontFamily = FontFamily.Monospace),
                        color = V6Color.Ink
                    )
                }

                // 7-day requests chart (api_request_logs).
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(V6Color.Row)
                        .padding(18.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text("Traffic", style = authText(font, 14, bold = true), color = V6Color.Ink)
                            Text("Last 7 days", style = authText(font, 11), color = V6Color.Mute)
                        }
                        Text(
                            formatCount(usage.last7Days.sum()),
                            style = authText(font, 24, bold = true).copy(fontFamily = FontFamily.Monospace),
                            color = V6Color.Sage
                        )
                    }
                    val max = (usage.last7Days.maxOrNull() ?: 0).coerceAtLeast(1)
                    Row(
                        Modifier.fillMaxWidth().height(104.dp).padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        usage.last7Days.forEach { value ->
                            val pct = (value * 100 / max).coerceIn(6, 100)
                            Box(
                                Modifier.weight(1f).height(88.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(88.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color.White.copy(alpha = 0.04f))
                                )
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height((88 * pct / 100).dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (pct >= 100) V6Color.Sage else V6Color.Sage.copy(alpha = 0.7f))
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { day ->
                            Text(day, style = authText(font, 10), color = V6Color.Mute)
                        }
                    }
                }
                if (!keysLoading && keys.isNotEmpty()) {
                    V6SectionLabel("Recent keys", font)
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        keys.take(3).forEach { key ->
                            V6Row(
                                icon = KeyRoundIcon,
                                title = key.name,
                                sub = listOfNotNull(
                                    key.keyPrefix.ifBlank { "sqc_live_" } + "••••••••",
                                    key.lastUsedAt?.take(10)?.let { "used $it" } ?: "never used"
                                ).joinToString(" · "),
                                font = font,
                                reduced = reduced,
                                onClick = { openPage(DevPage.Keys) }
                            )
                        }
                    }
                }
                V6SectionLabel("Manage", font)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    V6Row(
                        icon = KeyRoundIcon,
                        title = "API keys",
                        sub = "Keys for your scripts",
                        font = font,
                        reduced = reduced,
                        onClick = { openPage(DevPage.Keys) }
                    )
                    V6Row(
                        icon = ActivityIcon,
                        title = "Status",
                        sub = "Service health",
                        font = font,
                        reduced = reduced,
                        onClick = { openPage(DevPage.Status) }
                    )
                    V6Row(
                        icon = BookOpenIcon,
                        title = "Docs",
                        sub = "Guides and examples",
                        font = font,
                        reduced = reduced,
                        onClick = { openPage(DevPage.Docs) }
                    )
                }
                Spacer(Modifier.height(24.dp))
                V6PrimaryCta(text = "Create API key", font = font, reduced = reduced, onClick = { newKeySheet() })
            }
        }

        @Composable
        fun detailBody() {
            pageContent(Modifier.fillMaxSize()) {
                V6RoundButton(onClick = { closePage() }, reduced = reduced, description = "Back", size = 50.dp) {
                    V6Icon(ChevronLeftIcon, V6Color.Ink, 22.dp)
                }
                when (page) {
                    DevPage.Keys -> {
                        Text(
                            "Keys",
                            style = authText(font, 34, bold = true).copy(lineHeight = 38.sp),
                            color = V6Color.Ink,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                        Text(
                            "Keys are shown once. Revoke any you don’t use.",
                            style = authText(font, 15),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                        )
                        if (keysLoading) {
                            Text("Loading keys…", style = authText(font, 13), color = V6Color.Mute)
                        } else if (keys.isEmpty()) {
                            Text("No keys yet.", style = authText(font, 15), color = V6Color.Mute)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                keys.take(keyLimit).forEach { key ->
                                    val prefix = key.keyPrefix.ifBlank { "sqc_live_" }
                                    V6Row(
                                        icon = KeyRoundIcon,
                                        title = key.name,
                                        sub = listOfNotNull(
                                            "$prefix••••••••",
                                            key.lastUsedAt?.take(10)?.let { "used $it" } ?: "never used"
                                        ).joinToString(" · "),
                                        font = font,
                                        reduced = reduced,
                                        onClick = {},
                                        trailing = {
                                            Text(
                                                "Revoke",
                                                style = authText(font, 12, bold = true),
                                                color = V6Color.Coral,
                                                modifier = Modifier
                                                    .clickable { revokeSheet(key) }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            )
                                        }
                                    )
                                }
                                if (keys.size > keyLimit) {
                                    PressBox(
                                        onClick = { keyLimit += 24 },
                                        reduced = reduced,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(V6Color.Row)
                                    ) {
                                        Text(
                                            "Show more · ${keys.size - keyLimit} remaining",
                                            style = authText(font, 12, bold = true),
                                            color = V6Color.Mute
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        V6PrimaryCta(text = "Create API key", font = font, reduced = reduced, onClick = { newKeySheet() })
                    }

                    DevPage.Status -> {
                        Text(
                            "Status",
                            style = authText(font, 34, bold = true).copy(lineHeight = 38.sp),
                            color = V6Color.Ink,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                        Text(
                            "Every system, right now.",
                            style = authText(font, 15),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                        )
                        val rows = if (health.isNotEmpty()) health else listOf(
                            EndpointHealth("API gateway", "/files"),
                            EndpointHealth("Storage", "/storage"),
                            EndpointHealth("Edge functions", "/health"),
                            EndpointHealth("Authentication", "/user")
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { item ->
                                val icon = when {
                                    item.path == "/files" -> ActivityIcon
                                    item.path == "/storage" -> HardDriveIcon
                                    item.path == "/user" -> ShieldCheckIcon
                                    else -> CodeIcon
                                }
                                val checking = healthLoading || health.isEmpty()
                                val online = item.online
                                V6Row(
                                    icon = icon,
                                    title = item.label,
                                    sub = when {
                                        checking -> "Checking…"
                                        online && item.latencyMs != null -> "${item.latencyMs} ms p50"
                                        online -> "Online"
                                        else -> "Probe failed"
                                    },
                                    font = font,
                                    reduced = reduced,
                                    badgeColor = when {
                                        checking -> V6Color.LineBtn
                                        online -> V6Color.Sage
                                        else -> V6Color.Coral
                                    },
                                    iconTint = Color.Black,
                                    trailing = {
                                        Text(
                                            when {
                                                checking -> "Checking"
                                                online -> "Operational"
                                                else -> "Offline"
                                            },
                                            style = authText(font, 14, bold = true),
                                            color = when {
                                                checking -> V6Color.Mute
                                                online -> V6Color.Sage
                                                else -> V6Color.Coral
                                            }
                                        )
                                    },
                                    onClick = {}
                                )
                            }
                        }
                        Text(
                            "Updated just now. Past incidents are posted to the status page on the web.",
                            style = authText(font, 15),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 18.dp)
                        )
                    }

                    DevPage.Docs -> {
                        Text(
                            "Docs",
                            style = authText(font, 34, bold = true).copy(lineHeight = 38.sp),
                            color = V6Color.Ink,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                        Text(
                            "Guides and examples.",
                            style = authText(font, 15),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color.Black)
                                .clickable { copy(baseUrl, "Base URL copied") }
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            V6Icon(LockKeyholeIcon, V6Color.Sage, 16.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(baseUrl, style = authText(font, 13), color = V6Color.Ink)
                        }
                        V6SectionLabel("Authentication", font)
                        Text(
                            "Send your key on every request. Keys are shown once — store them like passwords and revoke any you don’t use.",
                            style = authText(font, 15),
                            color = V6Color.Mute,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        CopyCode(
                            "curl $baseUrl/files \\\n  -H \"X-SquidCloud-Key: sqc_live_…\"",
                            font = font,
                            reduced = reduced
                        ) { copy("curl $baseUrl/files -H \"X-SquidCloud-Key: sqc_live_…\"", "Copied") }
                        V6SectionLabel("Quick start", font)
                        CopyCode(
                            "curl -X POST $baseUrl/upload \\\n  -F file=@report.pdf \\\n  -H \"X-SquidCloud-Key: sqc_live_…\"",
                            font = font,
                            reduced = reduced
                        ) { copy("curl -X POST $baseUrl/upload -F file=@report.pdf", "Copied") }
                        V6SectionLabel("Endpoints", font)
                        V6Field("Filter endpoints", docQuery, { docQuery = it }, font)
                        val visibleEndpoints = DOC_ENDPOINTS.filter { endpoint ->
                            docQuery.isBlank() || endpoint.path.contains(docQuery, true) ||
                                endpoint.description.contains(docQuery, true)
                        }
                        if (visibleEndpoints.isEmpty()) {
                            Text(
                                "No endpoint matches \"$docQuery\".",
                                style = authText(font, 13),
                                color = V6Color.Mute,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                        visibleEndpoints.groupBy { it.group }.forEach { (group, endpoints) ->
                            Text(
                                group.uppercase(),
                                style = authText(font, 10, bold = true).copy(letterSpacing = 1.8.sp),
                                color = V6Color.Mute,
                                modifier = Modifier.padding(top = 18.dp, bottom = 2.dp)
                            )
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                endpoints.forEach { endpoint -> DocEndpointRow(endpoint, font) }
                            }
                        }
                    }

                    DevPage.Home -> Unit
                }
            }
        }

        if (split) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).background(V6Color.Bg)) { homeBody() }
                Box(Modifier.weight(1f).background(V6Color.Bg)) {
                    if (opened || page != DevPage.Home) detailBody()
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = -0.28f * size.width * openAnim.value
                            alpha = 1f - 0.8f * openAlpha.value
                        }
                        .background(V6Color.Bg)
                ) {
                    homeBody()
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = (1f - openAnim.value) * size.width
                        }
                        .background(V6Color.Bg)
                ) {
                    if (opened || page != DevPage.Home) detailBody()
                }
            }
        }

        V6SheetHost(controller = sheet, maxHeight = rootMaxHeight, font = font, reduced = reduced)
        V6ToastHost(state = toast, reduced = reduced, font = font)
    }
}

@Composable
private fun DevHeroCard(
    baseUrl: String,
    requests: String,
    keys: String,
    credits: String,
    font: FontFamily,
    reduced: Boolean,
    onCopy: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF141614))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(28.dp))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "BASE URL",
                style = authText(font, 10, bold = true).copy(letterSpacing = 1.8.sp),
                color = V6Color.Mute,
                modifier = Modifier.weight(1f)
            )
            PressBox(
                onClick = onCopy,
                reduced = reduced,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(CopyIcon, V6Color.Sage, 13.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", style = authText(font, 11, bold = true), color = V6Color.Sage)
                }
            }
        }
        Text(
            baseUrl,
            style = authText(font, 12).copy(fontFamily = FontFamily.Monospace),
            color = V6Color.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.07f))
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DevMetric("Requests", requests, "This month", font, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(38.dp).background(Color.White.copy(alpha = 0.07f)))
            DevMetric("Keys", keys, "Active", font, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(38.dp).background(Color.White.copy(alpha = 0.07f)))
            DevMetric("Credits", credits, "Balance", font, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DevMetric(
    label: String,
    value: String,
    sub: String,
    font: FontFamily,
    modifier: Modifier = Modifier
) {
    Column(modifier.padding(horizontal = 12.dp)) {
        Text(
            value,
            style = authText(font, 24, bold = true).copy(fontFamily = FontFamily.Monospace, lineHeight = 28.sp),
            color = V6Color.Ink
        )
        Text(label, style = authText(font, 11, bold = true), color = V6Color.Sage)
        Text(sub, style = authText(font, 10), color = V6Color.Mute)
    }
}

@Composable
private fun DevStatCard(
    label: String,
    value: String,
    sub: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    font: FontFamily,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(V6Color.Row)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label.uppercase(),
                style = authText(font, 10, bold = true).copy(letterSpacing = 1.4.sp),
                color = V6Color.Mute
            )
            Spacer(Modifier.weight(1f))
            V6Icon(icon, V6Color.Mute, 15.dp)
        }
        Text(
            value,
            style = authText(font, 32, bold = true).copy(fontFamily = FontFamily.Monospace, lineHeight = 34.sp),
            color = V6Color.Ink,
            modifier = Modifier.padding(top = 10.dp)
        )
        Text(sub, style = authText(font, 11), color = V6Color.Mute)
    }
}

@Composable
private fun DocEndpointRow(endpoint: DocEndpoint, font: androidx.compose.ui.text.font.FontFamily) {
    val (bg, ink) = when (endpoint.method) {
        "GET" -> V6Color.Sage to V6Color.CtaInk
        "POST" -> V6Color.Ink to Color.Black
        "DELETE" -> V6Color.Coral to Color(0xFF150B09)
        "PUT" -> V6Color.Sage to V6Color.CtaInk
        else -> V6Color.Mute to Color.Black
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(V6Color.Row)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(bg)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    endpoint.method,
                    style = authText(font, 10, bold = true),
                    color = ink
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(endpoint.path, style = authText(font, 14, bold = true), color = V6Color.Ink)
                Text(endpoint.description, style = authText(font, 12), color = V6Color.Mute)
            }
        }
    }
}


@Composable
private fun BaseUrlCard(url: String, font: FontFamily, reduced: Boolean, onCopy: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color.Black)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(V6Color.Sage.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            V6Icon(LockKeyholeIcon, V6Color.Sage, 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "BASE URL",
                style = authText(font, 10, bold = true).copy(letterSpacing = 1.6.sp),
                color = V6Color.Mute
            )
            Text(
                url,
                style = authText(font, 12).copy(fontFamily = FontFamily.Monospace),
                color = V6Color.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        PressBox(
            onClick = onCopy,
            reduced = reduced,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White.copy(alpha = 0.06f))
        ) {
            V6Icon(CopyIcon, V6Color.Ink, 16.dp)
        }
    }
}

@Composable
private fun CopyCode(text: String, font: FontFamily, reduced: Boolean, onCopy: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            PressBox(
                onClick = onCopy,
                reduced = reduced,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    V6Icon(CopyIcon, V6Color.Sage, 13.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", style = authText(font, 11, bold = true), color = V6Color.Sage)
                }
            }
        }
        V6CodeBlock(text, modifier = Modifier.padding(top = 8.dp))
    }
}
