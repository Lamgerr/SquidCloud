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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import live.squidcloud.app.components.HairlineRow
import live.squidcloud.app.components.MonoLabel
import live.squidcloud.app.components.ScreenHead
import live.squidcloud.app.components.SquidButton
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.Profile
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.TsCoreBridge
import live.squidcloud.app.data.VaultSession
import live.squidcloud.app.data.TsCoreBridgeMethods
import live.squidcloud.app.nav.MainTab
import live.squidcloud.app.theme.LocalSquidPalette
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidType

/**
 * Native Account settings (web: src/pages/AccountSettings.tsx). Same pod
 * structure — sections of hairline rows, one danger action — narrowed to
 * what v1 can honestly do natively: show the signed-in profile, report the
 * TS-core vault state, jump to the Developer tab for API keys, and sign
 * out. Deep sections (MFA factors, BYOK/SDE cards, webhooks, CLI devices,
 * payment history) follow the bridge/platform actuals; each row says so
 * instead of dead-ending silently.
 */
@Composable
fun AccountSettingsScreen(
    api: SquidApi,
    tsCore: TsCoreBridge,
    session: AuthSession,
    profile: Profile?,
    onSelectTab: (MainTab) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSquidPalette.current
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var vaultExists by remember { mutableStateOf<Boolean?>(null) }
    var vaultTick by remember { mutableStateOf(0) }
    var signingOut by remember { mutableStateOf(false) }

    LaunchedEffect(Unit, vaultTick) {
        vaultExists = runCatching { api.getVaultMeta(session) }.getOrNull() != null
    }
    val vaultUnlocked = VaultSession.isUnlocked
    val vaultState = when {
        vaultExists == null -> "Checking vault…"
        vaultExists == false -> "No vault on this account yet. Create one from Files — sealed with a master password only you know."
        vaultUnlocked -> "Vault unlocked on this device. Keys stay in memory only and clear on sign-out."
        else -> "Vault locked. Unlock with your master password from Files."
    }

    fun soon(what: String) {
        notice = "$what arrives with its platform module. The web app's Account settings already has it today."
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        ScreenHead(
            title = "Account",
            caption = "Profile, security, vault and devices."
        )
        Spacer(Modifier.height(22.dp))

        if (notice != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, palette.line)
                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.03f))
                    .padding(13.dp)
            ) {
                Text(notice!!, style = SquidType.BodySmall, color = SquidColor.Mute)
            }
            Spacer(Modifier.height(16.dp))
        }

        Pod("Profile") {
            HairlineRow(
                title = profile?.username?.ifBlank { "Unnamed operator" } ?: "Unnamed operator",
                meta = session.email.uppercase()
            )
            HairlineRow(
                title = "Edit profile & photo",
                meta = "USERNAME · AVATAR",
                onClick = { soon("Profile editing") },
                trailing = { Chevron() }
            )
        }
        Spacer(Modifier.height(14.dp))

        Pod("Security") {
            HairlineRow(
                title = "Passkey & biometrics",
                meta = "NOT CONFIGURED HERE",
                onClick = { soon("Passkey enrollment") },
                trailing = { Chevron() }
            )
            HairlineRow(
                title = "Two-factor authentication",
                meta = "MANAGE FACTORS ON THE WEB",
                onClick = { soon("MFA management") },
                trailing = { Chevron() }
            )
            HairlineRow(
                title = "Password",
                meta = "CHANGE INCLUDES VAULT REWRAP",
                onClick = { soon("Password change") },
                trailing = { Chevron() }
            )
        }
        Spacer(Modifier.height(14.dp))

        Pod("Vault") {
            HairlineRow(
                title = "Encryption core",
                meta = "PBKDF2 · AES-256-GCM · ON-DEVICE",
                trailing = {
                    Text(
                        when {
                            vaultExists == null -> "CHECKING"
                            vaultUnlocked -> "UNLOCKED"
                            vaultExists == true -> "LOCKED"
                            else -> "NOT SET"
                        },
                        style = SquidType.Eyebrow,
                        color = if (vaultUnlocked) SquidColor.Ok else SquidColor.Amber
                    )
                }
            )
            Text(
                vaultState,
                style = SquidType.BodySmall,
                color = SquidColor.Mute,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
            if (vaultUnlocked) {
                HairlineRow(
                    title = "Lock vault",
                    meta = "CLEAR KEYS FROM MEMORY",
                    onClick = {
                        VaultSession.lock()
                        vaultTick++
                    },
                    trailing = { Chevron() }
                )
            } else {
                HairlineRow(
                    title = if (vaultExists == true) "Unlock vault" else "Create vault",
                    meta = "MASTER PASSWORD · IN FILES",
                    onClick = { onSelectTab(MainTab.DASHBOARD) },
                    trailing = { Chevron() }
                )
            }
            HairlineRow(
                title = "Recovery phrase",
                meta = "24 WORDS · KEEP OFFLINE",
                onClick = { soon("Recovery phrase display") },
                trailing = { Chevron() }
            )
        }
        Spacer(Modifier.height(14.dp))

        Pod("Developer") {
            HairlineRow(
                title = "API keys",
                meta = "MINT · REVOKE · LIMITS",
                onClick = { onSelectTab(MainTab.DEVELOPER) },
                trailing = { Chevron() }
            )
            HairlineRow(
                title = "Webhooks",
                meta = "EVENTS · DELIVERIES",
                onClick = { soon("Webhook management") },
                trailing = { Chevron() }
            )
            HairlineRow(
                title = "CLI devices",
                meta = "PAIR A TERMINAL",
                onClick = { soon("CLI pairing") },
                trailing = { Chevron() }
            )
        }
        Spacer(Modifier.height(14.dp))

        Pod("This device") {
            HairlineRow(
                title = "SquidCloud for Android",
                meta = "VERSION 12.0.0 · BUILD 3",
                trailing = { Text("LATEST CHECK VIA STORE", style = SquidType.Eyebrow, color = palette.faint) }
            )
        }
        Spacer(Modifier.height(22.dp))

        SquidButton(
            text = "Sign out",
            onClick = {
                signingOut = true
                scope.launch {
                    onSignOut()
                    signingOut = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            danger = true,
            loading = signingOut
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Signing out locks the vault and clears the stored session on this device.",
            style = SquidType.BodySmall.copy(fontSize = (11.5).sp),
            color = palette.faint
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Chevron() {
    Text("›", style = SquidType.Body, color = LocalSquidPalette.current.faint)
}

@Composable
private fun Pod(title: String, content: @Composable () -> Unit) {
    val palette = LocalSquidPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, palette.line)
            .background(SquidColor.Surface.copy(alpha = 0.55f))
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            MonoLabel(title, color = SquidColor.Mute)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.lineSoft))
        content()
        Spacer(Modifier.height(2.dp))
    }
}
