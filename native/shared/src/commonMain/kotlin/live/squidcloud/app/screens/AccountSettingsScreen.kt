package live.squidcloud.app.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import live.squidcloud.app.components.QrCodeImage
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.components.icons.Trash2Icon
import live.squidcloud.app.components.icons.BellIcon
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.BellRingIcon
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.ChevronRightIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.CodeIcon
import live.squidcloud.app.components.icons.CreditCardIcon
import live.squidcloud.app.components.icons.ExternalLinkIcon
import live.squidcloud.app.components.icons.FingerprintIcon
import live.squidcloud.app.components.icons.HardDriveIcon
import live.squidcloud.app.components.icons.KeyRoundIcon
import live.squidcloud.app.components.icons.LifeBuoyIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.LockKeyholeOpenIcon
import live.squidcloud.app.components.icons.MailIcon
import live.squidcloud.app.components.icons.MailXIcon
import live.squidcloud.app.components.icons.RotateCcwIcon
import live.squidcloud.app.components.icons.ScanFaceIcon
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.components.icons.SmartphoneIcon
import live.squidcloud.app.components.icons.UserRoundIcon
import live.squidcloud.app.data.ApiKey
import live.squidcloud.app.data.AppLock
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.BioSettings
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.MfaFactor
import live.squidcloud.app.data.NotifPrefs
import live.squidcloud.app.data.Profile
import live.squidcloud.app.data.SessionStore
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.authenticateBiometric
import live.squidcloud.app.data.PlatformBackHandler
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.isBiometricAvailable
import live.squidcloud.app.data.AppRelease
import live.squidcloud.app.data.AppUpdater
import live.squidcloud.app.data.AppVersion
import live.squidcloud.app.data.UpdateProgress
import live.squidcloud.app.data.compareVersions
import live.squidcloud.app.data.nowEpochMs
import live.squidcloud.app.data.openUrl
import live.squidcloud.app.nav.MainTab

/**
 * Account settings — rebuilt from mobile references/sqc-settings-v6.html
 * (two-pane home/detail system with bottom sheets and a white pill
 * toast), wired to the same backend calls as src/pages/AccountSettings.tsx:
 * profiles, user_passkeys, MFA factors/enroll, user_security_settings,
 * user_notification_prefs + subscription-manager/update-prefs, BYOK/vault
 * via SquidApi (PBKDF2/AES-GCM native crypto), API keys via the
 * api-key-management function, and vault reset via the BFF.
 */
private enum class SettingsPage { Profile, Security, Plan, Api, Vault, Storage, Notify, Updates, Reset }

private data class StorageBucket(
    val label: String,
    val color: Color,
    val bytes: Long,
    val count: Int
)

private fun storageBuckets(files: List<FileItem>): List<StorageBucket> {
    val groups = linkedMapOf(
        "Images" to Color(0xFF9CC5A1),
        "Videos" to Color(0xFFD98C6A),
        "Audio" to Color(0xFFC9A46A),
        "Documents" to Color(0xFF8FA6C9),
        "Other" to Color(0xFF8A8D84)
    )
    val out = groups.map { (label, color) ->
        var bytes = 0L
        var count = 0
        for (file in files) {
            val ext = file.name.substringAfterLast('.', "").lowercase()
            val kind = when (ext) {
                "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "svg", "tiff" -> "Images"
                "mp4", "mov", "webm", "mkv", "3gp", "avi", "m4v" -> "Videos"
                "mp3", "m4a", "aac", "wav", "ogg", "flac", "opus" -> "Audio"
                "pdf", "doc", "docx", "txt", "md", "markdown", "html", "htm", "csv", "xls",
                "xlsx", "ppt", "pptx", "rtf", "json", "xml", "yaml", "yml" -> "Documents"
                else -> "Other"
            }
            if (kind == label) {
                bytes += file.sizeBytes
                count++
            }
        }
        StorageBucket(label, color, bytes, count)
    }
    return out.filter { it.count > 0 }.sortedByDescending { it.bytes }
}

@Composable
private fun StorageMetric(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(SetColor.Row)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            label.uppercase(),
            style = authText(authFontFamily(), 9, bold = true).copy(letterSpacing = 1.1.sp),
            color = SetColor.Mute
        )
        Text(
            value,
            style = authText(authFontFamily(), 16, bold = true).copy(fontFamily = FontFamily.Monospace),
            color = SetColor.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp)
        )
        Text(sub, style = authText(authFontFamily(), 10), color = SetColor.Mute)
    }
}

private object SetColor {
    val Bg = Color(0xFF101110)
    val Row = Color(0xFF1A1B1A)
    val Sage = AuthColor.Sage
    val Coral = AuthColor.Coral
    val Mute = AuthColor.Mute
    val Ink = AuthColor.Ink
    val LineBtn = Color(0xFF454845)
    val Sheet = Color(0xFF171817)
    val CardBlack = Color(0xFF000000)
    val SageDarkText = Color(0xFF33463A)
    val CtaInk = AuthColor.CtaInk
}

private class SheetSpec(
    val title: String,
    val okText: String = "Continue",
    val danger: Boolean = false,
    val cancelText: String = "Cancel",
    val check: () -> String? = { null },
    val apply: suspend () -> Unit,
    val content: @Composable () -> Unit
)

@Composable
fun AccountSettingsScreen(
    api: SquidApi,
    session: AuthSession,
    profile: Profile?,
    onSelectTab: (MainTab) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    publicAppUrl: String = "https://squidcloud.vercel.app"
) {
    val scope = rememberCoroutineScope()
    val reduced = remember { live.squidcloud.app.data.prefersReducedMotion() }
    val font = remember { live.squidcloud.app.data.authFontFamily() }

    // ---- loaded account state (web: profile + security checks) ----
    var profileState by remember { mutableStateOf(profile) }
    var storageBytes by remember { mutableStateOf(0L) }
    var fileCount by remember { mutableStateOf(0) }
    var storageFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var storageLoading by remember { mutableStateOf(false) }
    var storageError by remember { mutableStateOf<String?>(null) }
    var storageTick by remember { mutableIntStateOf(0) }
    var storageClearProgress by remember { mutableStateOf("") }
    var storageClearConfirm by remember { mutableStateOf("") }
    var notifPrefs by remember { mutableStateOf(NotifPrefs()) }
    var secPk by remember { mutableStateOf(false) }
    var secMfa by remember { mutableStateOf(false) }
    var bioSettings by remember { mutableStateOf(BioSettings()) }
    var apiKeys by remember { mutableStateOf<List<ApiKey>>(emptyList()) }
    var vaultTick by remember { mutableStateOf(0) }

    // ---- navigation ----
    var detail by remember { mutableStateOf(SettingsPage.Security) }
    var detailOpened by remember { mutableStateOf(false) }
    var detailEnterKey by remember { mutableStateOf(0) }
    val openAnim = remember { Animatable(0f) }
    val openAlphaAnim = remember { Animatable(0f) }

    fun applyPage(page: SettingsPage) {
        detail = page
        detailOpened = true
        detailEnterKey++
        scope.launchIfActive {
            launch { openAnim.animateTo(1f, tween(if (reduced) 1 else 700, easing = VarE)) }
            launch { openAlphaAnim.animateTo(1f, tween(if (reduced) 1 else 700, easing = CssEase)) }
        }
    }

    fun openPage(page: SettingsPage) {
        if (AppLock.configured && (page == SettingsPage.Security || page == SettingsPage.Reset)) {
            scope.launchIfActive {
                if (AppLock.requireUnlock("Open ${if (page == SettingsPage.Reset) "reset vault" else "security settings"}")) {
                    applyPage(page)
                }
            }
        } else {
            applyPage(page)
        }
    }

    fun closePage() {
        detailOpened = false
        scope.launchIfActive {
            launch { openAnim.animateTo(0f, tween(if (reduced) 1 else 700, easing = VarE)) }
            launch { openAlphaAnim.animateTo(0f, tween(if (reduced) 1 else 700, easing = CssEase)) }
        }
    }

    PlatformBackHandler(enabled = true) {
        if (detailOpened) closePage() else onSelectTab(MainTab.DASHBOARD)
    }

    // ---- toast (white pill, settings v6) ----
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastTick by remember { mutableStateOf(0) }
    fun toast(message: String) {
        toastMessage = message
        toastTick++
    }

    // ---- sheets ----
    var sheetSpec by remember { mutableStateOf<SheetSpec?>(null) }
    var sheetVisible by remember { mutableStateOf(false) }
    var sheetBusy by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    val sheetAnim = remember { Animatable(0f) }
    val scrimAnim = remember { Animatable(0f) }
    var sheetId by remember { mutableStateOf(0) }

    fun openSheet(spec: SheetSpec) {
        sheetSpec = spec
        sheetVisible = true
        sheetId++
        scope.launchIfActive {
            launch { sheetAnim.animateTo(1f, tween(if (reduced) 1 else 650, easing = VarE)) }
            launch { scrimAnim.animateTo(1f, tween(if (reduced) 1 else 450, easing = CssEase)) }
        }
    }

    fun closeSheet() {
        val id = sheetId
        scope.launchIfActive {
            launch { sheetAnim.animateTo(0f, tween(if (reduced) 1 else 650, easing = VarE)) }
            launch { scrimAnim.animateTo(0f, tween(if (reduced) 1 else 450, easing = CssEase)) }
            delay(if (reduced) 1 else 700)
            if (sheetId == id) sheetVisible = false
        }
    }

    fun sheetOk() {
        val spec = sheetSpec ?: return
        if (sheetBusy) return
        val err = spec.check()
        if (err != null) {
            toast(err)
            return
        }
        val openedId = sheetId
        sheetBusy = true
        scope.launchIfActive {
            val startedAt = nowEpochMs()
            val result: Result<Unit> = try {
                Result.success(spec.apply())
            } catch (e: kotlinx.coroutines.CancellationException) {
                sheetBusy = false
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            val elapsed = nowEpochMs() - startedAt
            if (elapsed < 800) delay(800 - elapsed)
            sheetBusy = false
            result.onSuccess {
                // apply() may have opened a follow-up sheet (e.g. copy-key).
                if (sheetId == openedId) closeSheet()
            }.onFailure {
                toast(it.message ?: "Something went wrong. Please try again.")
            }
        }
    }

    // ---- profile form ----
    var fullInput by remember { mutableStateOf(profile?.fullName.orEmpty()) }
    var displayInput by remember { mutableStateOf(profile?.displayName.orEmpty()) }
    var initialFull by remember { mutableStateOf(profile?.fullName.orEmpty()) }
    var initialDisplay by remember { mutableStateOf(profile?.displayName.orEmpty()) }
    var profileTouched by remember { mutableStateOf(false) }
    var snapshotPreviews by remember { mutableStateOf(live.squidcloud.app.data.FileSnapshotStore.isEnabled()) }

    // ---- load account state ----
    LaunchedEffect(session) {
        runSuspendCatching { api.getProfile(session) }.onSuccess { loaded ->
            profileState = loaded
            if (!profileTouched) {
                fullInput = loaded.fullName
                displayInput = loaded.displayName
                initialFull = loaded.fullName
                initialDisplay = loaded.displayName
            }
        }
        runSuspendCatching { api.getStorageUsage(session) }.onSuccess { (bytes, count) ->
            storageBytes = bytes
            fileCount = count
        }
        notifPrefs = runSuspendCatching { api.getNotificationPrefs(session) }.getOrDefault(NotifPrefs())
        secPk = runSuspendCatching { api.hasRegisteredPasskey(session) }.getOrDefault(false)
        secMfa = runSuspendCatching { api.listMfaFactors(session) }.getOrNull()?.isNotEmpty() ?: false
        bioSettings = runSuspendCatching { api.getBiometricSettings(session) }.getOrDefault(BioSettings())
        apiKeys = runSuspendCatching { api.listApiKeys(session) }.getOrDefault(emptyList())
        runSuspendCatching { api.getFileSnapshotSetting(session) }.onSuccess { enabled ->
            snapshotPreviews = enabled
            if (enabled && VaultSession.isUnlocked) {
                live.squidcloud.app.data.FileSnapshotStore.load(api, session)
            }
        }
    }

    LaunchedEffect(detail, storageTick) {
        if (detail != SettingsPage.Storage) return@LaunchedEffect
        storageLoading = true
        storageError = null
        runSuspendCatching { api.listAllFiles(session, null) }
            .onSuccess { files ->
                storageFiles = files.filterNot { it.isFolder }.sortedByDescending { it.sizeBytes }
                storageBytes = storageFiles.sumOf { it.sizeBytes }
                fileCount = storageFiles.size
            }
            .onFailure { storageError = it.message ?: "Could not load storage analytics" }
        storageLoading = false
    }

    val vaultUnlocked = VaultSession.isUnlocked && vaultTick >= 0
    val firstName = (profileState?.displayName?.ifBlank { null }
        ?: profileState?.fullName?.ifBlank { null }
        ?: profileState?.username?.ifBlank { null }
        ?: session.email.substringBefore("@"))
        .split(" ").firstOrNull().orEmpty().ifBlank { "there" }
    val initial = firstName.firstOrNull()?.uppercase() ?: "A"

    // ---- helpers bound to this screen's state (declared as local fns via ctx) ----
    fun snapshotToggle() {
        scope.launchIfActive {
            val next = !snapshotPreviews
            runSuspendCatching {
                api.setFileSnapshotSetting(session, next)
                live.squidcloud.app.data.FileSnapshotStore.applyEnabled(next)
            }.onSuccess {
                snapshotPreviews = next
                toast(if (next) "Encrypted previews on" else "Encrypted previews off")
                if (next && VaultSession.isUnlocked) {
                    live.squidcloud.app.data.FileSnapshotStore.load(api, session)
                }
            }.onFailure {
                toast(it.message ?: "Could not update previews")
            }
        }
    }

    fun vaultPinAction() {
        if (VaultSession.isUnlocked) {
            VaultSession.lock()
            vaultTick++
            toast("Vault locked")
        } else {
            openPage(SettingsPage.Vault)
        }
    }

    fun storageClearSheet() {
        scope.launchIfActive {
            if (AppLock.configured && !AppLock.requireUnlock("Clear cloud storage")) return@launchIfActive
            storageClearConfirm = ""
            openSheet(
                SheetSpec(
                    title = "Clear cloud storage?",
                    okText = "Delete everything",
                    danger = true,
                    check = {
                        if (storageClearConfirm.trim().uppercase() != "CLEAR") "Type CLEAR to confirm"
                        else null
                    },
                    apply = {
                        val files = api.listAllFiles(session, null).filterNot { it.isFolder }
                        var deleted = 0
                        var failed = 0
                        storageClearProgress = "Deleting 0 / ${files.size}"
                        files.forEachIndexed { index, file ->
                            runSuspendCatching { api.permanentlyDeleteFile(session, file.id) }
                                .onSuccess { deleted++ }
                                .onFailure { failed++ }
                            storageClearProgress = "Deleting ${index + 1} / ${files.size}"
                        }
                        runCatching { api.listAllFolders(session, null) }
                            .getOrDefault(emptyList())
                            .sortedByDescending { it.path.length }
                            .forEach { runCatching { api.deleteFolder(session, it.id) } }
                        storageClearProgress = ""
                        storageFiles = emptyList()
                        storageBytes = 0
                        fileCount = 0
                        toast(
                            if (failed == 0) "Cloud storage cleared · $deleted files"
                            else "Removed $deleted files · $failed could not be deleted"
                        )
                    },
                    content = {
                        Column {
                            Text(
                                "This permanently deletes every file and folder in your cloud vault. Files already on this phone are not touched.",
                                style = authText(font, 13),
                                color = SetColor.Mute
                            )
                            Text(
                                "Shared links stop working. This cannot be undone.",
                                style = authText(font, 12),
                                color = SetColor.Coral,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            SettingsField("Type CLEAR to confirm", storageClearConfirm, { storageClearConfirm = it }, font)
                        }
                    }
                )
            )
        }
    }

    fun signOutSheet() {
        openSheet(
            SheetSpec(
                title = "Sign out?",
                okText = "Sign out",
                danger = true,
                apply = { onSignOut() },
                content = {
                    Text(
                        "You’ll need to sign in again on this device.",
                        style = authText(font, 13),
                        color = SetColor.Mute
                    )
                }
            )
        )
    }

    // SettingsCtx is assembled per composition in settingsCtx() below via
    // the enclosing scope captured by the local class instance.
    fun settingsCtx(): SettingsCtx = SettingsCtx(
        api = api,
        session = session,
        profileState = profileState,
        fullInput = fullInput,
        displayInput = displayInput,
        onFullChange = { fullInput = it; profileTouched = true },
        onDisplayChange = { displayInput = it; profileTouched = true },
        profileDirty = fullInput.trim() != initialFull.trim() || displayInput.trim() != initialDisplay.trim(),
        onSaveProfile = {
            scope.launchIfActive {
                val r = runSuspendCatching { api.updateProfileNames(session, fullInput, displayInput) }
                r.onSuccess {
                    initialFull = fullInput.trim()
                    initialDisplay = displayInput.trim()
                    profileState = profileState?.copy(
                        fullName = initialFull,
                        displayName = initialDisplay
                    )
                    toast("Saved")
                }.onFailure { toast(it.message ?: "Could not save changes.") }
            }
        },
        secPk = secPk,
        secMfa = secMfa,
        snapshotPreviews = snapshotPreviews,
        onSnapshotToggle = { snapshotToggle() },
        bioEnabled = bioSettings.enabled && bioSettings.requireOnStartup,
        notifPrefs = notifPrefs,
        apiKeys = apiKeys,
        storageFiles = storageFiles,
        storageBytes = storageBytes,
        storageLoading = storageLoading,
        storageError = storageError,
        storageClearProgress = storageClearProgress,
        onReloadStorage = { storageTick++ },
        onClearStorage = { storageClearSheet() },
        vaultUnlocked = VaultSession.isUnlocked,
        planLabel = profileState?.planLabel ?: "Free",
        subscriptionExpiresAt = profileState?.subscriptionExpiresAt,
        publicAppUrl = publicAppUrl,
        reduced = reduced,
        toast = { toast(it) },
        openSheet = { spec -> openSheet(spec) },
        closeSheet = { closeSheet() },
        onVaultChanged = { vaultTick++ },
        onPasskeyRegistered = { ok ->
            if (ok) {
                secPk = true
                toast("Passkey registered!")
            }
        },
        onPasskeyRemoved = { secPk = false },
        onMfaChanged = { on -> secMfa = on },
        onBioChanged = { on -> bioSettings = bioSettings.copy(enabled = on, requireOnStartup = on) },
        onNotifChanged = { prefs -> notifPrefs = prefs },
        onKeysChanged = { keys -> apiKeys = keys },
        onSignedOut = onSignOut,
        onSessionReplaced = { newSession -> SessionStore.save(newSession) }
    )


    BoxWithConstraints(modifier = modifier.fillMaxSize().background(SetColor.Bg)) {
        val split = maxWidth >= 840.dp || (maxHeight < 500.dp && maxWidth > maxHeight * 1.4f)
        val density = LocalDensity.current
        val rootMaxHeight = maxHeight
        val rootWidthPx = with(density) { maxWidth.toPx() }

        @Composable
        fun pageContent(
            pageModifier: Modifier,
            content: @Composable ColumnScope.() -> Unit
        ) {
            Column(
                modifier = pageModifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = rootMaxHeight)
                        .padding(PaddingValues(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 48.dp))
                        .imePadding()
                ) {
                    content()
                }
            }
        }

        if (split) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).background(SetColor.Bg)) {
                    pageContent(Modifier.fillMaxSize()) {
                        SettingsHome(
                            firstName = firstName,
                            email = session.email,
                            initial = initial,
                            storageBytes = storageBytes,
                            fileCount = fileCount,
                            vaultUnlocked = vaultUnlocked,
                            planLabel = profileState?.planLabel ?: "Free",
                            reduced = reduced,
                            font = font,
                            onBackToFiles = { onSelectTab(MainTab.DASHBOARD) },
                            onOpen = { openPage(it) },
                            onOpenDeveloper = { onSelectTab(MainTab.DEVELOPER) },
                            onVaultPin = { vaultPinAction() },
                            onSignOutRequest = { signOutSheet() }
                        )
                    }
                }
                Box(Modifier.weight(1f).background(SetColor.Bg)) {
                    pageContent(Modifier.fillMaxSize()) {
                        SettingsDetail(
                            page = detail,
                            split = true,
                            onBack = { closePage() },
                            reduced = reduced,
                            font = font,
                            ctx = settingsCtx()
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // graphicsLayer BEFORE background: the opaque
                        // background must move with the layer, otherwise it
                        // stays full-screen and paints over the home page.
                        .graphicsLayer {
                            translationX = -0.28f * size.width * openAnim.value
                            alpha = 1f - 0.8f * openAlphaAnim.value
                        }
                        .background(SetColor.Bg)
                ) {
                    pageContent(Modifier.fillMaxSize()) {
                        SettingsHome(
                            firstName = firstName,
                            email = session.email,
                            initial = initial,
                            storageBytes = storageBytes,
                            fileCount = fileCount,
                            vaultUnlocked = vaultUnlocked,
                            planLabel = profileState?.planLabel ?: "Free",
                            reduced = reduced,
                            font = font,
                            onBackToFiles = { onSelectTab(MainTab.DASHBOARD) },
                            onOpen = { openPage(it) },
                            onOpenDeveloper = { onSelectTab(MainTab.DEVELOPER) },
                            onVaultPin = { vaultPinAction() },
                            onSignOutRequest = { signOutSheet() }
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        // graphicsLayer BEFORE background: otherwise the
                        // detail pane's opaque background sits at x=0 and
                        // covers the entire home page (blank Account tab).
                        .graphicsLayer {
                            translationX = (1f - openAnim.value) * size.width
                        }
                        .background(SetColor.Bg)
                ) {
                    pageContent(Modifier.fillMaxSize()) {
                        SettingsDetail(
                            page = detail,
                            split = false,
                            onBack = { closePage() },
                            reduced = reduced,
                            font = font,
                            ctx = settingsCtx()
                        )
                    }
                }
            }
        }

        // Bottom sheet overlay (scrim + sheet), above both pages.
        if (sheetVisible) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.733f * scrimAnim.value))
                        .clickable { closeSheet() }
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .heightIn(max = rootMaxHeight)
                        .graphicsLayer {
                            alpha = if (sheetHeightPx <= 0f) 0f else 1f
                            translationY = (1f - sheetAnim.value) * sheetHeightPx
                        }
                        .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                        .background(SetColor.Sheet)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                        .imePadding()
                        .onGloballyPositioned { sheetHeightPx = it.size.height.toFloat() }
                ) {
                    val spec = sheetSpec
                    if (spec != null) {
                        Column {
                            Box(Modifier.fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .width(40.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(0xFF444444))
                                )
                            }
                            Text(
                                spec.title,
                                style = authText(font, 22, bold = true),
                                color = SetColor.Ink,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                            spec.content()
                            SheetCta(
                                text = spec.okText,
                                danger = spec.danger,
                                loading = sheetBusy,
                                font = font,
                                onClick = { sheetOk() }
                            )
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { closeSheet() }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    spec.cancelText,
                                    style = authText(font, 15, bold = true),
                                    color = SetColor.Mute,
                                    modifier = Modifier.padding(vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SettingsToast(message = toastMessage, tick = toastTick, reduced = reduced, font = font)
    }

// ---------------------------------------------------------------------------
// Home page
// ---------------------------------------------------------------------------

}

@Composable
private fun SettingsHome(
    firstName: String,
    email: String,
    initial: String,
    storageBytes: Long,
    fileCount: Int,
    vaultUnlocked: Boolean,
    planLabel: String,
    reduced: Boolean,
    font: androidx.compose.ui.text.font.FontFamily,
    onBackToFiles: () -> Unit,
    onOpen: (SettingsPage) -> Unit,
    onOpenDeveloper: () -> Unit,
    onVaultPin: () -> Unit,
    onSignOutRequest: () -> Unit
) {
    var idx = 0
    Column(Modifier.fillMaxWidth()) {
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundHeaderButton(onClick = onBackToFiles, reduced = reduced, description = "Back to files") {
                    SettingsIcon(ChevronLeftIcon, SetColor.Ink, 22.dp)
                }
                Box(
                    Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(SetColor.Ink)
                        .clickable { onOpen(SettingsPage.Profile) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(initial, style = authText(font, 19, bold = true), color = Color.Black)
                }
            }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Text(
                "Hello, $firstName",
                style = authText(font, 32, bold = true),
                color = SetColor.Ink,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Text(email, style = authText(font, 13), color = SetColor.Mute)
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NotchCard(
                    sage = true,
                    label = "Storage",
                    value = formatBytes(storageBytes),
                    sub = if (fileCount == 1) "1 file" else "$fileCount files",
                    pinIcon = HardDriveIcon,
                    font = font,
                    reduced = reduced,
                    modifier = Modifier.weight(1f),
                    onFace = { onOpen(SettingsPage.Storage) },
                    onPin = { onOpen(SettingsPage.Storage) }
                )
                NotchCard(
                    sage = false,
                    label = "Vault",
                    value = if (vaultUnlocked) "Unlocked" else "Locked",
                    sub = if (vaultUnlocked) "Files readable" else "Keys sealed",
                    pinIcon = if (vaultUnlocked) LockKeyholeOpenIcon else LockKeyholeIcon,
                    font = font,
                    reduced = reduced,
                    modifier = Modifier.weight(1f),
                    onFace = { onOpen(SettingsPage.Vault) },
                    onPin = onVaultPin
                )
            }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SectionHeader("Account")
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(UserRoundIcon, DotKind.Default, "Profile", "Name and email", reduced) { onOpen(SettingsPage.Profile) }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(ShieldCheckIcon, DotKind.Default, "Security", "Sign-in and two-factor", reduced) { onOpen(SettingsPage.Security) }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(CreditCardIcon, DotKind.Default, "Plans and subscriptions", planLabel, reduced) { onOpen(SettingsPage.Plan) }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(CodeIcon, DotKind.Default, "Developer API", "Keys, usage and docs", reduced, onClick = onOpenDeveloper)
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(BellIcon, DotKind.Default, "Notifications", "Renewal reminders", reduced) { onOpen(SettingsPage.Notify) }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            SettingsRow(DownloadIcon, DotKind.Default, "Updates", "Version ${AppVersion.name}, changelog & installs", reduced) { onOpen(SettingsPage.Updates) }
        }
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Spacer(Modifier.height(14.dp))
            SettingsRow(RotateCcwIcon, DotKind.Red, "Reset vault", "Erase keys and start over", reduced) { onOpen(SettingsPage.Reset) }
        }
        Spacer(Modifier.weight(1f))
        SettingsEnterItem(idx++, 0, reduced, firstMount = true) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                PressBox(onClick = onSignOutRequest, reduced = reduced, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
                        Text("Sign out", style = authText(font, 15, bold = true), color = SetColor.Coral)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlock(markdown: String, font: FontFamily) {
    var inCode = false
    val code = StringBuilder()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        fun clean(line: String): String {
            var out = line
            out = Regex("\\[([^]]+)]\\(([^)]+)\\)").replace(out) { "${it.groupValues[1]} (${it.groupValues[2]})" }
            out = Regex("\\*\\*([^*]+)\\*\\*").replace(out, "$1")
            out = Regex("`([^`]+)`").replace(out, "$1")
            out = Regex("^#{1,6}\\s*").replace(out, "")
            return out.trim()
        }
        for (raw in markdown.lines()) {
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("```")) {
                if (inCode) {
                    Text(
                        code.toString().trim(), style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                        color = SetColor.Ink,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = .06f)).padding(10.dp)
                    )
                    code.clear()
                }
                inCode = !inCode
                continue
            }
            if (inCode) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(line)
                continue
            }
            when {
                line.isBlank() -> Spacer(Modifier.height(3.dp))
                line.startsWith("#") -> Text(
                    clean(line), style = authText(font, 17, bold = true), color = SetColor.Ink,
                    modifier = Modifier.padding(top = 6.dp)
                )
                line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", style = authText(font, 13, bold = true), color = SetColor.Sage)
                        Text(clean(line.trimStart().drop(2)), style = authText(font, 13), color = SetColor.Mute)
                    }
                else -> Text(clean(line), style = authText(font, 13), color = SetColor.Mute)
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = authText(rememberFont(), 14),
        color = SetColor.Mute,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 26.dp, bottom = 2.dp)
    )
}

// Font is threaded through SettingsHome via authText calls in most spots;
// SectionHeader/small labels use the digitizer-safe default family.
@Composable
private fun rememberFont() = live.squidcloud.app.data.authFontFamily()

@Composable
private fun RoundHeaderButton(
    onClick: () -> Unit,
    reduced: Boolean,
    description: String,
    filled: Boolean = false,
    content: @Composable () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(percent = 50))
            .border(1.dp, SetColor.LineBtn, RoundedCornerShape(percent = 50))
            .background(if (filled) SetColor.Bg.copy(alpha = 0.8f) else Color.Transparent)
            .semantics { contentDescription = description }
    ) { content() }
}

private enum class DotKind { Default, Red, Green }

@Composable
private fun SettingsIcon(icon: ImageVector, tint: Color, size: Dp) {
    Image(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(size),
        colorFilter = ColorFilter.tint(tint)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    dot: DotKind,
    title: String,
    sub: String,
    reduced: Boolean,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = { SettingsIcon(ChevronRightIcon, SetColor.Mute, 18.dp) },
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced, enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(SetColor.Row)
                .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            when (dot) {
                                DotKind.Red -> SetColor.Coral
                                DotKind.Green -> SetColor.Sage
                                DotKind.Default -> SetColor.Ink
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    SettingsIcon(icon, Color.Black, 22.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = authText(rememberFont(), 16, bold = true), color = SetColor.Ink)
                    Text(sub, style = authText(rememberFont(), 13), color = SetColor.Mute)
                }
                trailing()
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    onRaw: Boolean,
    title: String,
    sub: String,
    reduced: Boolean,
    onToggle: () -> Unit
) {
    SettingsRow(
        icon = icon,
        dot = if (onRaw) DotKind.Green else DotKind.Default,
        title = title,
        sub = sub,
        reduced = reduced,
        trailing = { SettingsSwitch(on = onRaw, reduced = reduced) },
        onClick = onToggle
    )
}

@Composable
private fun SettingsSwitch(on: Boolean, reduced: Boolean) {
    val bg by animateColorAsState(
        targetValue = if (on) SetColor.Sage else Color(0xFF3A3C3A),
        animationSpec = if (reduced) tween(1) else tween(400, easing = CssEase),
        label = "switch-bg"
    )
    val knobX by animateDpAsState(
        targetValue = if (on) 18.dp else 0.dp,
        animationSpec = if (reduced) tween(1) else tween(450, easing = VarE),
        label = "switch-knob"
    )
    Box(
        Modifier
            .width(46.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
    ) {
        Box(
            Modifier
                .offset(x = 3.dp + knobX, y = 3.dp)
                .size(22.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White)
        )
    }
}

private fun notchShape(): Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = density.density
        val w = size.width
        val h = size.height
        fun dp(v: Float) = v * u
        val path = Path().apply {
            moveTo(0f, dp(28f))
            quadraticBezierTo(0f, 0f, dp(28f), 0f)
            lineTo(w - dp(76f), 0f)
            cubicTo(w - dp(62f), 0f, w - dp(58f), dp(8f), w - dp(58f), dp(22f))
            lineTo(w - dp(58f), dp(30f))
            cubicTo(w - dp(58f), dp(46f), w - dp(46f), dp(58f), w - dp(30f), dp(58f))
            lineTo(w - dp(22f), dp(58f))
            cubicTo(w - dp(8f), dp(58f), w, dp(66f), w, dp(80f))
            lineTo(w, h - dp(28f))
            quadraticBezierTo(w, h, w - dp(28f), h)
            lineTo(dp(28f), h)
            quadraticBezierTo(0f, h, 0f, h - dp(28f))
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
private fun NotchCard(
    sage: Boolean,
    label: String,
    value: String,
    sub: String,
    pinIcon: ImageVector,
    font: androidx.compose.ui.text.font.FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onFace: () -> Unit,
    onPin: () -> Unit
) {
    val shape = remember { notchShape() }
    Box(modifier.height(148.dp)) {
        PressBox(
            onClick = onFace, reduced = reduced,
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(if (sage) SetColor.Sage else SetColor.CardBlack)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 18.dp, top = 58.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    label,
                    style = authText(font, 13),
                    color = if (sage) SetColor.SageDarkText else SetColor.Mute
                )
                Text(
                    value,
                    style = authText(font, 23, bold = true),
                    color = if (sage) SetColor.CtaInk else SetColor.Ink,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
                Text(
                    sub,
                    style = authText(font, 13),
                    color = if (sage) SetColor.SageDarkText else SetColor.Mute
                )
            }
        }
        PressBox(
            onClick = onPin, reduced = reduced,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(50.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(SetColor.Ink)
                .semantics { contentDescription = label }
        ) {
            SettingsIcon(pinIcon, Color.Black, 22.dp)
        }
    }
}

// ---------------------------------------------------------------------------
// Shared field / sheet pieces
// ---------------------------------------------------------------------------

@Composable
private fun TotpDigits(
    value: String,
    onChange: (String) -> Unit,
    font: FontFamily,
    reduced: Boolean
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .clickable { focus.requestFocus() }
    ) {
        BasicTextField(
            value = value,
            onValueChange = { raw -> onChange(raw.filter { it.isDigit() }.take(6)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done
            ),
            textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .alpha(0.02f)
                .focusRequester(focus)
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            repeat(6) { index ->
                val char = value.getOrNull(index)?.toString().orEmpty()
                val active = index == value.length
                Box(
                    Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (active) SetColor.Sage.copy(alpha = 0.12f) else SetColor.Row)
                        .border(
                            1.dp,
                            if (active) SetColor.Sage else Color.Transparent,
                            RoundedCornerShape(15.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        char,
                        style = authText(font, 24, bold = true).copy(fontFamily = FontFamily.Monospace),
                        color = SetColor.Ink
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    font: androidx.compose.ui.text.font.FontFamily,
    password: Boolean = false,
    numeric: Boolean = false,
    onSubmit: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SetColor.Row)
            .border(1.dp, if (focused) SetColor.Sage else Color.Transparent, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(label, style = authText(font, 13), color = SetColor.Mute)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = authText(font, 17).copy(color = SetColor.Ink),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    password -> KeyboardType.Password
                    numeric -> KeyboardType.NumberPassword
                    else -> KeyboardType.Text
                },
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(SetColor.Ink),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onFocusChanged { focused = it.isFocused }
        )
    }
}

@Composable
private fun SheetCta(
    text: String,
    danger: Boolean,
    loading: Boolean,
    font: androidx.compose.ui.text.font.FontFamily,
    onClick: () -> Unit
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(350, easing = VarE),
        label = "sheet-cta-scale"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .height(58.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(99.dp))
            .background(if (danger) SetColor.Coral else SetColor.Sage)
            .clickable(interactionSource = interaction, indication = null, enabled = !loading) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            SpokeSpinner(color = Color.Black, reduced = false, size = 26.dp)
        } else {
            Text(text, style = authText(font, 15, bold = true), color = SetColor.CtaInk)
        }
    }
}

@Composable
private fun SettingsToast(
    message: String?,
    tick: Int,
    reduced: Boolean,
    font: androidx.compose.ui.text.font.FontFamily,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(0f) }
    var toastHeightDp by remember { mutableStateOf(52.dp) }
    val density = LocalDensity.current
    LaunchedEffect(tick) {
        if (message == null) return@LaunchedEffect
        if (reduced) {
            progress.snapTo(1f)
            delay(2200)
            progress.snapTo(0f)
        } else {
            progress.animateTo(1f, tween(600, easing = VarE))
            delay(2200)
            progress.animateTo(0f, tween(600, easing = VarE))
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .padding(top = 14.dp, start = 16.dp, end = 16.dp)
            .graphicsLayer {
                val p = progress.value
                alpha = p
                translationY = -1.8f * with(density) { toastHeightDp.toPx() } * (1f - p)
            }
            .onGloballyPositioned { with(density) { toastHeightDp = it.size.height.toDp() } },
        contentAlignment = Alignment.TopCenter
    ) {
        if (message != null) {
            Box(
                Modifier
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(SetColor.Ink)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Text(
                    message,
                    style = authText(font, 15, bold = true),
                    color = Color.Black,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingsEnterItem(
    index: Int,
    triggerKey: Int,
    reduced: Boolean,
    firstMount: Boolean = false,
    content: @Composable () -> Unit
) {
    // First mount starts visible (Auth EnterItem pattern): visibility must
    // never depend on an animation completing. Later mounts animate in.
    if (firstMount || reduced) {
        // Home items: render plainly — visibility must never depend on
        // an animation completing (blank-screen bug).
        content()
        return
    }
    val progress = remember(triggerKey) { Animatable(0f) }
    LaunchedEffect(triggerKey) {
        if (!reduced && !firstMount) {
            delay(100 + index * 50L)
            progress.animateTo(1f, tween(700, easing = VarE))
        }
    }
    // Safety net: never leave content invisible if the keyed effect was
    // cancelled by recomposition churn before it could animate.
    LaunchedEffect(Unit) {
        delay(2000 + index * 50L)
        if (progress.value < 1f) progress.animateTo(1f, tween(1))
    }
    val p = progress.value
    val density = LocalDensity.current
    val risePx = with(density) { 24.dp.toPx() }
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = p
                translationY = (1f - p) * risePx
            }
    ) { content() }
}

private fun formatRenewalDate(iso: String?): String? {
    if (iso.isNullOrBlank() || iso.length < 10) return null
    val parts = iso.take(10).split("-")
    if (parts.size != 3) return null
    val month = parts[1].toIntOrNull() ?: return null
    val months = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    return "Renews ${parts[2].trimStart('0').ifBlank { "0" }} ${months.getOrElse(month - 1) { "" }} ${parts[0]}"
}

// ---------------------------------------------------------------------------
// Detail page (sliding pane; also the right pane in split layout)
// ---------------------------------------------------------------------------

@Composable
private fun SettingsDetail(
    page: SettingsPage,
    split: Boolean,
    onBack: () -> Unit,
    reduced: Boolean,
    font: androidx.compose.ui.text.font.FontFamily,
    ctx: SettingsCtx
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var idx = 0

    @Composable
    fun animChild(content: @Composable () -> Unit) {
        SettingsEnterItem(idx++, triggerKey = page.hashCode() * 31 + idx, reduced = reduced, content = content)
    }

    // Sheet-local form state (mockup sheet inputs).
    var pwCurrent by remember { mutableStateOf("") }
    var pwNew by remember { mutableStateOf("") }
    var pwConfirm by remember { mutableStateOf("") }
    var byok1 by remember { mutableStateOf("") }
    var byok2 by remember { mutableStateOf("") }
    var recoverPhrase by remember { mutableStateOf("") }
    var unlockPw by remember { mutableStateOf("") }
    var mfaSetupCode by remember { mutableStateOf("") }
    var mfaEnrollSecret by remember { mutableStateOf("") }
    var mfaEnrollFactorId by remember { mutableStateOf<String?>(null) }
    var keyNameInput by remember { mutableStateOf("") }
    var resetText by remember { mutableStateOf("") }
    var resetPw by remember { mutableStateOf("") }
    var planArtHeight by remember { mutableStateOf(220.dp) }
    var releases by remember { mutableStateOf<List<AppRelease>>(emptyList()) }
    var updateLoading by remember { mutableStateOf(false) }
    var updateBusy by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(UpdateProgress()) }
    var updateMessage by remember { mutableStateOf<String?>(null) }

    fun unlockSheet() {
        ctx.openSheet(
            SheetSpec(
                title = "Unlock vault",
                okText = "Unlock",
                check = {
                    when {
                        unlockPw.isBlank() -> "Enter your vault password"
                        unlockPw.length < 8 -> "Use at least 8 characters"
                        else -> null
                    }
                },
                apply = {
                    val meta = ctx.api.getVaultMeta(ctx.session)
                    if (meta == null) {
                        // First run: the same dialog creates the verifier so a
                        // new account is never asked to unlock a vault it
                        // never made (web: VaultSetupDialog).
                        ctx.api.createVault(ctx.session, unlockPw)
                        ctx.toast("Vault created and unlocked")
                    } else {
                        val ok = ctx.api.unlockVaultWithPassword(ctx.session, unlockPw)
                        if (!ok) throw live.squidcloud.app.data.SquidApiException("Incorrect vault password")
                        ctx.toast("Vault unlocked")
                    }
                    unlockPw = ""
                    ctx.onVaultChanged()
                },
                content = {
                    Column {
                        SettingsField("Vault password", unlockPw, { unlockPw = it }, font, password = true)
                        Text(
                            "If you haven't set a vault password yet, this one becomes it.",
                            style = authText(font, 12),
                            color = SetColor.Mute,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            )
        )
    }

    fun lockAction() {
        if (VaultSession.isUnlocked) {
            VaultSession.lock()
            ctx.onVaultChanged()
            ctx.toast("Vault locked")
        } else {
            unlockSheet()
        }
    }

    fun byokSheet() {
        ctx.openSheet(
            SheetSpec(
                title = "Your own key",
                okText = "Save key",
                check = {
                    when {
                        byok1.length < 8 -> "Use at least 8 characters"
                        byok1 != byok2 -> "Keys do not match"
                        else -> null
                    }
                },
                apply = {
                    ctx.api.setupByokAccountKey(ctx.session, byok1)
                    byok1 = ""
                    byok2 = ""
                    ctx.toast("Key saved")
                },
                content = {
                    SettingsField("Passphrase", byok1, { byok1 = it }, font, password = true)
                    SettingsField("Confirm passphrase", byok2, { byok2 = it }, font, password = true)
                }
            )
        )
    }

    fun recoverSheet() {
        ctx.openSheet(
            SheetSpec(
                title = "Recover vault",
                okText = "Recover",
                check = { if (recoverPhrase.isBlank()) "Enter your recovery phrase" else null },
                apply = {
                    ctx.api.recoverVaultWithPhrase(recoverPhrase.trim())
                    recoverPhrase = ""
                    ctx.onVaultChanged()
                    ctx.toast("Vault recovered")
                },
                content = {
                    SettingsField("Recovery phrase", recoverPhrase, { recoverPhrase = it }, font)
                }
            )
        )
    }

    fun confirmOffSheet(title: String, text: String, apply: suspend () -> Unit) {
        ctx.openSheet(
            SheetSpec(
                title = title,
                okText = "Turn off",
                danger = true,
                apply = apply,
                content = { Text(text, style = authText(font, 13), color = SetColor.Mute) }
            )
        )
    }

    fun pkToggle() {
        if (ctx.secPk) {
            confirmOffSheet("Remove passkey?", "Passkey sign-in stops until you add a new one.") {
                ctx.api.deletePasskeys(ctx.session)
                ctx.onPasskeyRemoved()
                ctx.toast("Passkey removed")
            }
            return
        }
        ctx.openSheet(
            SheetSpec(
                title = "Add a passkey",
                okText = "Continue",
                apply = {
                    val outcome = runSuspendCatching { ctx.api.passkeyRegister(ctx.session) }
                        .getOrElse {
                            live.squidcloud.app.data.PasskeyOutcome(available = false, message = it.message)
                        }
                    when {
                        outcome.registered -> ctx.onPasskeyRegistered(true)
                        outcome.available.not() -> throw live.squidcloud.app.data.SquidApiException(
                            "This device can't create a passkey. Add a screen lock and Google Password Manager, then try again."
                        )
                        else -> throw live.squidcloud.app.data.SquidApiException(
                            outcome.message ?: "Passkey registration failed. Please try again."
                        )
                    }
                },
                content = {
                    Column {
                        Text(
                            "Your device will ask for your face or fingerprint. The passkey is created inside this app — no browser redirect — and never leaves your phone.",
                            style = authText(font, 13),
                            color = SetColor.Mute
                        )
                        Text(
                            "The passkey is bound to this device and syncs with your password manager. If the prompt does not appear, make sure a screen lock is set.",
                            style = authText(font, 12),
                            color = SetColor.Mute,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                }
            )
        )
    }

    fun syncLock(enabled: Boolean, biometric: Boolean) {
        scope.launchIfActive {
            runCatching {
                ctx.api.setBiometricEnabled(
                    ctx.session,
                    enabled = enabled,
                    biometricEnabled = biometric,
                    pinHash = AppLock.pinHash,
                    pinSalt = AppLock.pinSalt
                )
            }
        }
    }

    fun bioToggle() {
        if (!AppLock.configured) {
            scope.launchIfActive {
                if (!AppLock.requireSetup()) return@launchIfActive
                ctx.onBioChanged(true)
                syncLock(true, AppLock.biometricEnabled)
                ctx.toast("App lock is on")
            }
            return
        }
        scope.launchIfActive {
            if (!AppLock.requireUnlock("Turn off app lock")) return@launchIfActive
            AppLock.disable()
            ctx.onBioChanged(false)
            syncLock(false, false)
            ctx.toast("App lock is off")
        }
    }

    fun changePasscode() {
        scope.launchIfActive {
            if (AppLock.configured && !AppLock.requireUnlock("Change your passcode")) return@launchIfActive
            if (!AppLock.requireSetup()) return@launchIfActive
            syncLock(true, AppLock.biometricEnabled)
            ctx.toast("Passcode updated")
        }
    }

    fun biometricToggle() {
        if (!isBiometricAvailable()) {
            ctx.toast("Biometrics aren't available on this device")
            return
        }
        scope.launchIfActive {
            if (!AppLock.requireUnlock("Change biometric unlock")) return@launchIfActive
            val next = !AppLock.biometricEnabled
            AppLock.setBiometric(next)
            syncLock(true, next)
            ctx.toast(if (next) "Biometric unlock on" else "Biometric unlock off")
        }
    }

    fun mfaToggle() {
        if (ctx.secMfa) {
            confirmOffSheet("Turn off two-factor?", "Sign-in will no longer ask for a code.") {
                val factor = runSuspendCatching { ctx.api.listMfaFactors(ctx.session) }.getOrNull()?.firstOrNull()
                if (factor != null) ctx.api.unenrollMfa(ctx.session, factor.id)
                ctx.onMfaChanged(false)
                ctx.toast("Two-factor disabled")
            }
            return
        }
        scope.launchIfActive {
            val enroll = runSuspendCatching { ctx.api.enrollTotp(ctx.session) }
            enroll.onSuccess { result ->
                mfaEnrollSecret = result.secret
                mfaEnrollFactorId = result.factorId
                mfaSetupCode = ""
                ctx.openSheet(
                    SheetSpec(
                        title = "Set up two-factor",
                        okText = "Verify",
                        check = { if (!Regex("^\\d{6}$").matches(mfaSetupCode)) "Enter the six-digit code" else null },
                        apply = {
                            ctx.api.verifyMfa(ctx.session, mfaSetupCode, mfaEnrollFactorId)
                            ctx.onMfaChanged(true)
                            ctx.toast("Two-factor enabled")
                        },
                        content = {
                            val otpUri = "otpauth://totp/SquidCloud:${ctx.session.email}?secret=$mfaEnrollSecret&issuer=SquidCloud&algorithm=SHA1&digits=6&period=30"
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(SetColor.Sage.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        V6Icon(ShieldCheckIcon, SetColor.Sage, 16.dp)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("Authenticator app", style = authText(font, 15, bold = true), color = SetColor.Ink)
                                        Text("1 of 2 · add the key", style = authText(font, 11), color = SetColor.Mute)
                                    }
                                }
                                Text(
                                    "Scan this code with Google Authenticator, 1Password, Authy or any TOTP app.",
                                    style = authText(font, 13),
                                    color = SetColor.Mute,
                                    modifier = Modifier.padding(top = 14.dp)
                                )
                                Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                                    QrCodeImage(otpUri, 176.dp)
                                }
                                Text(
                                    "Can’t scan? Add the setup key instead.",
                                    style = authText(font, 11),
                                    color = SetColor.Mute,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                                )
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(SetColor.Row)
                                        .clickable { copyToClipboard(mfaEnrollSecret); ctx.toast("Setup key copied") }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "SETUP KEY",
                                            style = authText(font, 9, bold = true).copy(letterSpacing = 1.5.sp),
                                            color = SetColor.Mute
                                        )
                                        Text(
                                            mfaEnrollSecret.chunked(4).joinToString(" "),
                                            style = authText(font, 15, bold = true).copy(fontFamily = FontFamily.Monospace),
                                            color = SetColor.Ink,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    V6Icon(CopyIcon, SetColor.Sage, 16.dp)
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Text(
                                        "Copy link",
                                        style = authText(font, 12, bold = true),
                                        color = SetColor.Sage,
                                        modifier = Modifier
                                            .clickable { copyToClipboard(otpUri); ctx.toast("Setup link copied") }
                                            .padding(vertical = 4.dp)
                                    )
                                    Text(
                                        "Copy key",
                                        style = authText(font, 12, bold = true),
                                        color = SetColor.Sage,
                                        modifier = Modifier
                                            .clickable { copyToClipboard(mfaEnrollSecret); ctx.toast("Setup key copied") }
                                            .padding(vertical = 4.dp)
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 22.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(SetColor.Sage.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        V6Icon(KeyRoundIcon, SetColor.Sage, 16.dp)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("Verify the code", style = authText(font, 15, bold = true), color = SetColor.Ink)
                                        Text("2 of 2 · enter 6 digits", style = authText(font, 11), color = SetColor.Mute)
                                    }
                                }
                                TotpDigits(mfaSetupCode, { mfaSetupCode = it }, font, reduced)
                                Text(
                                    "Codes rotate every 30 seconds. Enter the current one to finish.",
                                    style = authText(font, 11),
                                    color = SetColor.Mute,
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                        }
                    )
                )
            }.onFailure {
                ctx.toast(it.message ?: "Could not start two-factor setup.")
            }
        }
    }

    fun pwSheet() {
        ctx.openSheet(
            SheetSpec(
                title = "Change password",
                okText = "Update password",
                check = {
                    when {
                        pwCurrent.isBlank() || pwNew.isBlank() || pwConfirm.isBlank() -> "Fill in every field"
                        pwNew != pwConfirm -> "Passwords don’t match"
                        else -> null
                    }
                },
                apply = {
                    val newSession = ctx.api.changePassword(ctx.session, pwCurrent, pwNew)
                    ctx.onSessionReplaced(newSession)
                    pwCurrent = ""
                    pwNew = ""
                    pwConfirm = ""
                    ctx.toast("Password updated")
                },
                content = {
                    SettingsField("Current password", pwCurrent, { pwCurrent = it }, font, password = true)
                    SettingsField("New password", pwNew, { pwNew = it }, font, password = true)
                    SettingsField("Confirm password", pwConfirm, { pwConfirm = it }, font, password = true)
                }
            )
        )
    }

    fun leavePlanSheet() {
        val url = "${ctx.publicAppUrl}/settings/account"
        ctx.openSheet(
            SheetSpec(
                title = "You’re leaving the app",
                okText = "Open in browser",
                cancelText = "Stay in app",
                apply = {
                    openUrl(url)
                    delay(300)
                },
                content = {
                    Column {
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(SetColor.Sage),
                            contentAlignment = Alignment.Center
                        ) {
                            SettingsIcon(ExternalLinkIcon, Color.Black, 22.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Your browser will open to manage your plan. You may need to sign in again.",
                            style = authText(font, 15),
                            color = SetColor.Mute
                        )
                        UrlBox(LockKeyholeIcon, url, font)
                    }
                }
            )
        )
    }

    fun copyKeySheet(secret: String) {
        ctx.openSheet(
            SheetSpec(
                title = "Copy it now",
                okText = "Done",
                apply = { ctx.toast("Key created") },
                content = {
                    Text(
                        "This key is shown only once. Store it in a password manager.",
                        style = authText(font, 15),
                        color = SetColor.Mute
                    )
                    UrlBox(LockKeyholeIcon, secret, font)
                }
            )
        )
    }

    fun newKeySheet() {
        ctx.openSheet(
            SheetSpec(
                title = "New API key",
                okText = "Create",
                check = { if (keyNameInput.isBlank()) "Name the key" else null },
                apply = {
                    val secret = ctx.api.createApiKey(ctx.session, keyNameInput.trim())
                    val refreshed = runSuspendCatching { ctx.api.listApiKeys(ctx.session) }
                        .getOrDefault(ctx.apiKeys)
                    ctx.onKeysChanged(refreshed)
                    keyNameInput = ""
                    delay(400)
                    copyKeySheet(secret)
                },
                content = {
                    SettingsField("Key name", keyNameInput, { keyNameInput = it }, font)
                }
            )
        )
    }

    fun revokeSheet(key: ApiKey) {
        ctx.openSheet(
            SheetSpec(
                title = "Revoke key?",
                okText = "Revoke",
                danger = true,
                apply = {
                    ctx.api.deleteApiKey(ctx.session, key.id)
                    ctx.onKeysChanged(ctx.apiKeys.filter { it.id != key.id })
                    ctx.toast("Key revoked")
                },
                content = {
                    Text(
                        "Apps using it stop working.",
                        style = authText(font, 15),
                        color = SetColor.Mute
                    )
                }
            )
        )
    }

    fun resetSheet() {
        ctx.openSheet(
            SheetSpec(
                title = "Reset your vault?",
                okText = "Erase and reset",
                danger = true,
                check = {
                    when {
                        resetText != "RESET" -> "Type RESET in capitals"
                        resetPw.isBlank() -> "Enter your password"
                        else -> null
                    }
                },
                apply = {
                    ctx.api.resetVault(ctx.session, resetPw)
                    resetText = ""
                    resetPw = ""
                    ctx.toast("Vault erased")
                    delay(900)
                    ctx.onSignedOut()
                },
                content = {
                    SettingsField("Type RESET to confirm", resetText, { resetText = it }, font)
                    SettingsField("Current password", resetPw, { resetPw = it }, font, password = true)
                }
            )
        )
    }

    fun togglePref(key: String, value: Boolean, apply: (NotifPrefs) -> NotifPrefs) {
        val updated = apply(ctx.notifPrefs)
        ctx.onNotifChanged(updated)
        scope.launchIfActive { ctx.api.updateNotificationPref(ctx.session, key, JsonPrimitive(value)) }
        ctx.toast("Saved")
    }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.alpha(if (split) 0f else 1f)) {
                RoundHeaderButton(onClick = onBack, reduced = reduced, description = "Back", filled = true) {
                    SettingsIcon(ChevronLeftIcon, SetColor.Ink, 22.dp)
                }
            }
        }

        @Composable
        fun titleBlock(title: String, desc: String) {
            animChild {
                Text(title, style = authText(font, 32, bold = true), color = SetColor.Ink)
            }
            animChild {
                Text(
                    desc,
                    style = authText(font, 15),
                    color = SetColor.Mute,
                    modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
                )
            }
        }

        when (page) {
            SettingsPage.Profile -> {
                titleBlock("Profile", "How you appear on shared files.")
                animChild {
                    SettingsField("Full name", ctx.fullInput, ctx.onFullChange, font)
                }
                animChild {
                    SettingsField("Display name", ctx.displayInput, ctx.onDisplayChange, font)
                }
                animChild {
                    SettingsRow(
                        MailIcon, DotKind.Default, ctx.session.email, "Verified email",
                        reduced, enabled = false, trailing = {}
                    ) {}
                }
                Spacer(Modifier.weight(1f))
                animChild {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        AuthCta(
                            text = "Save changes",
                            loading = false,
                            height = 58.dp,
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.fillMaxWidth(),
                            disabled = !ctx.profileDirty,
                            onClick = ctx.onSaveProfile
                        )
                    }
                }
            }

            SettingsPage.Security -> {
                titleBlock("Security", "Protect how you sign in.")
                animChild {
                    SettingsRow(KeyRoundIcon, DotKind.Default, "Password", "Change your sign-in password", reduced) { pwSheet() }
                }
                animChild {
                    SettingsSwitchRow(FingerprintIcon, ctx.secPk, "Passkey", "Sign in without a password", reduced) { pkToggle() }
                }
                animChild {
                    SettingsSwitchRow(
                        ShieldCheckIcon,
                        ctx.snapshotPreviews,
                        "File previews",
                        "Encrypted thumbnails on this device",
                        reduced
                    ) { ctx.onSnapshotToggle() }
                }
                animChild {
                    SettingsSwitchRow(
                        LockKeyholeIcon,
                        AppLock.configured,
                        "App lock",
                        if (AppLock.configured) "Passcode required when the app opens" else "Six-digit passcode for this device",
                        reduced
                    ) { bioToggle() }
                }
                if (AppLock.configured) {
                    animChild {
                        SettingsRow(
                            KeyRoundIcon,
                            DotKind.Default,
                            "Change passcode",
                            "Update the six digits used to open the app",
                            reduced
                        ) { changePasscode() }
                    }
                    animChild {
                        SettingsSwitchRow(
                            ScanFaceIcon,
                            AppLock.biometricEnabled,
                            "Biometric unlock",
                            "Use your face or fingerprint",
                            reduced
                        ) { biometricToggle() }
                    }
                }
                animChild {
                    SettingsSwitchRow(SmartphoneIcon, ctx.secMfa, "Two-factor", "Authenticator app codes", reduced) { mfaToggle() }
                }
            }

            SettingsPage.Storage -> {
                titleBlock("Storage", "What your vault holds, and how to reclaim it.")
                if (ctx.storageLoading) {
                    animChild {
                        Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            SpokeSpinner(color = SetColor.Sage, reduced = reduced, size = 28.dp)
                        }
                    }
                } else if (ctx.storageError != null) {
                    animChild {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 30.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                ctx.storageError!!,
                                style = authText(font, 13),
                                color = SetColor.Coral,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            AuthCta(
                                text = "Try again",
                                loading = false,
                                height = 50.dp,
                                font = font,
                                reduced = reduced,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { ctx.onReloadStorage() }
                            )
                        }
                    }
                } else {
                    val buckets = storageBuckets(ctx.storageFiles)
                    animChild {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StorageMetric("Used", formatBytes(ctx.storageBytes), "cloud", Modifier.weight(1f))
                            StorageMetric("Files", ctx.storageFiles.size.toString(), "items", Modifier.weight(1f))
                            StorageMetric(
                                "Encrypted",
                                "${(if (ctx.storageFiles.size == 0) 0 else ctx.storageFiles.count { it.encrypted } * 100 / ctx.storageFiles.size)}%",
                                "sealed",
                                Modifier.weight(1f)
                            )
                        }
                    }
                    if (buckets.isEmpty()) {
                        animChild {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 42.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                V6Icon(HardDriveIcon, SetColor.Mute, 30.dp)
                                Spacer(Modifier.height(12.dp))
                                Text("Your cloud is empty", style = authText(font, 16, bold = true), color = SetColor.Ink)
                                Text(
                                    "Upload files and their analytics will appear here.",
                                    style = authText(font, 13),
                                    color = SetColor.Mute,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 5.dp)
                                )
                            }
                        }
                    } else {
                        animChild {
                            SectionHeader("What takes up space")
                        }
                        animChild {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(SetColor.Row)
                                    .padding(16.dp)
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(Color.Black.copy(alpha = 0.35f))
                                ) {
                                    buckets.filter { it.bytes > 0 }.forEach { bucket ->
                                        Box(
                                            Modifier
                                                .weight(bucket.bytes.toFloat())
                                                .height(12.dp)
                                                .background(bucket.color)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                buckets.forEach { bucket ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(bucket.color))
                                        Spacer(Modifier.width(9.dp))
                                        Text(bucket.label, style = authText(font, 13), color = SetColor.Ink, modifier = Modifier.weight(1f))
                                        Text(
                                            "${bucket.count} · ${formatBytes(bucket.bytes)}",
                                            style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                                            color = SetColor.Mute
                                        )
                                    }
                                }
                            }
                        }
                        animChild {
                            SectionHeader("Largest files")
                        }
                        animChild {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ctx.storageFiles.take(5).forEach { file ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(SetColor.Row)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PebbleFileIcon(file.name, 34.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            file.name,
                                            style = authText(font, 13, bold = true),
                                            color = SetColor.Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            formatBytes(file.sizeBytes),
                                            style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                                            color = SetColor.Mute
                                        )
                                    }
                                }
                            }
                        }
                    }
                    animChild { SectionHeader("Maintenance") }
                    animChild {
                        SettingsRow(
                            RotateCcwIcon,
                            DotKind.Default,
                            "Refresh analytics",
                            "Recalculate from the current cloud listing",
                            reduced
                        ) { ctx.onReloadStorage() }
                    }
                    animChild {
                        SettingsRow(
                            Trash2Icon,
                            DotKind.Red,
                            "Clear cloud storage",
                            "Delete cloud files and folders · local phone files stay",
                            reduced,
                            enabled = ctx.storageFiles.size > 0
                        ) { ctx.onClearStorage() }
                    }
                }
                if (ctx.storageClearProgress.isNotBlank()) {
                    animChild {
                        Text(
                            ctx.storageClearProgress,
                            style = authText(font, 11).copy(fontFamily = FontFamily.Monospace),
                            color = SetColor.Mute,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }

            SettingsPage.Plan -> {
                animChild {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val artW = maxWidth + 44.dp
                        Box(
                            Modifier
                                .width(artW)
                                .offset(x = (-22).dp)
                                .heightIn(min = 200.dp)
                                .onSizeChanged {
                                    val d = it.height
                                    planArtHeight = with(density) { d.toDp() }
                                }
                        ) {
                            AuthArt(
                                stepValue = 0,
                                artHeight = planArtHeight,
                                split = false,
                                reduced = reduced,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        translationY = -with(density) { 90.dp.toPx() }
                                    }
                            )
                        }
                    }
                }
                animChild {
                    Box(
                        Modifier
                            .padding(bottom = 14.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(SetColor.Ink)
                            .padding(horizontal = 20.dp, vertical = 7.dp)
                    ) {
                        Text(ctx.planLabel, style = authText(font, 15, bold = true), color = Color(0xFF111111))
                    }
                }
                animChild {
                    Text("Plans and\nsubscriptions", style = authText(font, 32, bold = true), color = SetColor.Ink)
                }
                animChild {
                    Text(
                        "Upgrades, payments and cancellations are managed on the SquidCloud web app.",
                        style = authText(font, 15),
                        color = SetColor.Mute,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                formatRenewalDate(ctx.subscriptionExpiresAt)?.let { renews ->
                    animChild {
                        Text(renews, style = authText(font, 13), color = SetColor.Mute, modifier = Modifier.padding(top = 10.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                animChild {
                    PressBox(
                        onClick = { leavePlanSheet() }, reduced = reduced,
                        modifier = Modifier.fillMaxWidth().padding(top = 22.dp)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(SetColor.Sage),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Manage on web", style = authText(font, 15, bold = true), color = SetColor.CtaInk)
                                Spacer(Modifier.width(10.dp))
                                SettingsIcon(ExternalLinkIcon, SetColor.CtaInk, 22.dp)
                            }
                        }
                    }
                }
            }

            SettingsPage.Api -> {
                titleBlock("Developer API", "Keys are shown once. Revoke any you don’t use.")
                if (ctx.apiKeys.isEmpty()) {
                    animChild {
                        Text("No keys yet.", style = authText(font, 15), color = SetColor.Mute)
                    }
                }
                ctx.apiKeys.forEach { key ->
                    animChild {
                        val sub = if (key.keyPrefix.isNotBlank()) "${key.keyPrefix}••••••••, tap to revoke"
                        else "sqc_••••••••, tap to revoke"
                        SettingsRow(KeyRoundIcon, DotKind.Default, key.name, sub, reduced) { revokeSheet(key) }
                    }
                }
                Spacer(Modifier.weight(1f))
                animChild {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        AuthCta(
                            text = "Create API key",
                            loading = false,
                            height = 58.dp,
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { newKeySheet() }
                        )
                    }
                }
            }

            SettingsPage.Vault -> {
                titleBlock("Vault", "Control access to your files.")
                animChild {
                    NotchCard(
                        sage = false,
                        label = "Status",
                        value = if (ctx.vaultUnlocked) "Unlocked" else "Locked",
                        sub = if (ctx.vaultUnlocked) "Your files are readable" else "Unlock to read your files",
                        pinIcon = if (ctx.vaultUnlocked) LockKeyholeOpenIcon else LockKeyholeIcon,
                        font = font,
                        reduced = reduced,
                        modifier = Modifier.fillMaxWidth(),
                        onFace = { lockAction() },
                        onPin = { lockAction() }
                    )
                }
                animChild {
                    SettingsRow(KeyRoundIcon, DotKind.Default, "Your own key", "Add an extra passphrase", reduced) { byokSheet() }
                }
                animChild {
                    SettingsRow(LifeBuoyIcon, DotKind.Default, "Recovery phrase", "Get back in if you lose access", reduced) { recoverSheet() }
                }
                Spacer(Modifier.weight(1f))
                animChild {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        AuthCta(
                            text = if (ctx.vaultUnlocked) "Lock vault" else "Unlock vault",
                            loading = false,
                            height = 58.dp,
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { lockAction() }
                        )
                    }
                }
            }

            SettingsPage.Notify -> {
                titleBlock("Notifications", "Choose what reaches you.")
                animChild {
                    SettingsSwitchRow(MailIcon, ctx.notifPrefs.emailEnabled, "Email", "Renewal reminders", reduced) {
                        togglePref("email_enabled", !ctx.notifPrefs.emailEnabled) { it.copy(emailEnabled = !it.emailEnabled) }
                    }
                }
                animChild {
                    SettingsSwitchRow(BellRingIcon, ctx.notifPrefs.popupEnabled, "In-app", "Alerts inside the app", reduced) {
                        togglePref("popup_enabled", !ctx.notifPrefs.popupEnabled) { it.copy(popupEnabled = !it.popupEnabled) }
                    }
                }
                animChild { SectionHeader("Remind me before renewal") }
                animChild {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.Black)
                            .padding(5.dp)
                    ) {
                        Row(Modifier.fillMaxWidth()) {
                            listOf(1, 3, 7).forEach { days ->
                                val selected = ctx.notifPrefs.warningLeadDays == days
                                PressBox(
                                    onClick = {
                                        ctx.onNotifChanged(ctx.notifPrefs.copy(warningLeadDays = days))
                                        scope.launchIfActive {
                                            ctx.api.updateNotificationPref(
                                                ctx.session, "warning_lead_days", JsonPrimitive(days)
                                            )
                                        }
                                    },
                                    reduced = reduced,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(if (selected) SetColor.Sage else Color.Transparent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (days == 1) "1 day" else "$days days",
                                            style = authText(font, 15, bold = selected),
                                            color = if (selected) SetColor.CtaInk else SetColor.Ink
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                animChild { SectionHeader("After a plan ends") }
                animChild {
                    SettingsSwitchRow(MailXIcon, !ctx.notifPrefs.doNotContact, "Follow-up emails", "Win-back messages", reduced) {
                        togglePref("do_not_contact", !ctx.notifPrefs.doNotContact) { it.copy(doNotContact = !it.doNotContact) }
                    }
                }
            }

            SettingsPage.Updates -> {
                titleBlock("Updates", "Install the latest native build.")
                LaunchedEffect(Unit) {
                    if (releases.isEmpty()) {
                        updateLoading = true
                        releases = runSuspendCatching { AppUpdater.releases() }.getOrDefault(emptyList())
                        updateLoading = false
                    }
                }
                val latest = releases.firstOrNull { !it.prerelease }
                val installed = AppVersion.name
                val newer = latest?.takeIf { compareVersions(it.version, installed) > 0 }
                animChild {
                    SettingsRow(
                        DownloadIcon, DotKind.Default, "Installed build",
                        "$installed${if (AppVersion.code > 0) " ($#{AppVersion.code})" else ""}",
                        reduced, enabled = false, trailing = {}
                    ) {}
                }
                animChild {
                    if (updateBusy) {
                        Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(updateProgress.label.ifBlank { "Preparing update" }, style = authText(font, 12), color = SetColor.Mute)
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = .10f))) {
                                Box(Modifier.fillMaxWidth(updateProgress.fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(99.dp)).background(SetColor.Sage))
                            }
                        }
                    } else if (latest == null) {
                        Text(
                            if (updateLoading) "Checking releases…" else "No releases found. Check your connection and try again.",
                            style = authText(font, 12), color = SetColor.Mute,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    } else {
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (newer != null) "Version ${latest.version} is available" else "You are on the newest build",
                                style = authText(font, 16, bold = true), color = SetColor.Ink
                            )
                            Text(
                                latest.title + " · " + latest.publishedAt.take(10),
                                style = authText(font, 11), color = SetColor.Mute
                            )
                            if (newer != null) {
                                AuthCta(
                                    text = "Install ${latest.version}",
                                    loading = false,
                                    height = 54.dp,
                                    font = font,
                                    reduced = reduced,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        if (!AppUpdater.canInstallPackages()) {
                                            updateMessage = "Allow SquidCloud to install unknown apps, then tap Install again."
                                            AppUpdater.openInstallSettings()
                                        } else {
                                            updateBusy = true
                                            updateProgress = UpdateProgress(0.01f, "Starting download")
                                            scope.launchIfActive {
                                                updateMessage = AppUpdater.install(latest) { p -> updateProgress = p }
                                                updateBusy = false
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                updateMessage?.let { msg ->
                    animChild {
                        Text(msg, style = authText(font, 11), color = SetColor.Sage, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                if (latest != null && latest.notes.isNotBlank()) {
                    animChild { SectionHeader("Release notes") }
                    animChild {
                        MarkdownBlock(latest.notes, font)
                    }
                }
                if (releases.size > 1) {
                    animChild { SectionHeader("Release history") }
                    releases.forEach { release ->
                        animChild {
                            SettingsRow(
                                DownloadIcon, DotKind.Default,
                                release.title.ifBlank { release.version },
                                "${release.version} · ${release.publishedAt.take(10)}",
                                reduced, enabled = false, trailing = {}
                            ) {}
                        }
                        if (release.apkUrl != null && compareVersions(release.version, installed) != 0) {
                            animChild {
                                PressBox(
                                    onClick = {
                                        if (!AppUpdater.canInstallPackages()) {
                                            updateMessage = "Allow SquidCloud to install unknown apps first."
                                            AppUpdater.openInstallSettings()
                                        } else {
                                            updateBusy = true
                                            updateProgress = UpdateProgress(0.01f, "Downloading ${release.version}")
                                            scope.launchIfActive {
                                                val older = compareVersions(release.version, installed) < 0
                                                updateMessage = AppUpdater.install(release) { p -> updateProgress = p } +
                                                    if (older) " · Android may refuse a downgrade over a newer install." else ""
                                                updateBusy = false
                                            }
                                        }
                                    },
                                    reduced = reduced,
                                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, bottom = 2.dp)
                                ) {
                                    Text(
                                        if (compareVersions(release.version, installed) < 0) "Reinstall ${release.version}" else "Install ${release.version}",
                                        style = authText(font, 11, bold = true), color = SetColor.Sage
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SettingsPage.Reset -> {
                titleBlock("Reset vault", "Erase your keys and start over.")
                animChild {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(30.dp))
                            .background(SetColor.Coral)
                            .padding(24.dp)
                    ) {
                        Column {
                            Text(
                                "This can’t be undone",
                                style = authText(font, 26, bold = true),
                                color = Color(0xFF150B09),
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            Text(
                                "Every file locked with your current keys becomes unreadable. Nobody can recover them.",
                                style = authText(font, 15),
                                color = Color(0xFF150B09)
                            )
                        }
                    }
                }
                animChild {
                    SettingsRow(LifeBuoyIcon, DotKind.Default, "Try recovery first", "Keeps your files", reduced) { recoverSheet() }
                }
                Spacer(Modifier.weight(1f))
                animChild {
                    SheetCta(text = "Reset vault", danger = true, loading = false, font = font) { resetSheet() }
                }
            }
        }
    }
}

@Composable
private fun UrlBox(icon: ImageVector, text: String, font: androidx.compose.ui.text.font.FontFamily) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(Color.Black)
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, SetColor.Sage, 16.dp)
            Spacer(Modifier.width(10.dp))
            Text(text, style = authText(font, 13), color = SetColor.Ink)
        }
    }
}

// Context handed to detail pages (keeps the many action lambdas in one place).
private class SettingsCtx(
    val api: SquidApi,
    val session: AuthSession,
    val profileState: Profile?,
    val fullInput: String,
    val displayInput: String,
    val onFullChange: (String) -> Unit,
    val onDisplayChange: (String) -> Unit,
    val profileDirty: Boolean,
    val onSaveProfile: () -> Unit,
    val secPk: Boolean,
    val secMfa: Boolean,
    val snapshotPreviews: Boolean,
    val onSnapshotToggle: () -> Unit,
    val bioEnabled: Boolean,
    val notifPrefs: NotifPrefs,
    val apiKeys: List<ApiKey>,
    val storageFiles: List<FileItem>,
    val storageBytes: Long,
    val storageLoading: Boolean,
    val storageError: String?,
    val storageClearProgress: String,
    val onReloadStorage: () -> Unit,
    val onClearStorage: () -> Unit,
    val vaultUnlocked: Boolean,
    val planLabel: String,
    val subscriptionExpiresAt: String?,
    val publicAppUrl: String,
    val reduced: Boolean,
    val toast: (String) -> Unit,
    val openSheet: (SheetSpec) -> Unit,
    val closeSheet: () -> Unit,
    val onVaultChanged: () -> Unit,
    val onPasskeyRegistered: (Boolean) -> Unit,
    val onPasskeyRemoved: () -> Unit,
    val onMfaChanged: (Boolean) -> Unit,
    val onBioChanged: (Boolean) -> Unit,
    val onNotifChanged: (NotifPrefs) -> Unit,
    val onKeysChanged: (List<ApiKey>) -> Unit,
    val onSignedOut: () -> Unit,
    val onSessionReplaced: (AuthSession) -> Unit
)
