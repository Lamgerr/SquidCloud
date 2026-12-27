package live.squidcloud.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.ComposeUIViewController
import live.squidcloud.app.data.FakeSquidApi
import live.squidcloud.app.data.SquidConfig
import live.squidcloud.app.data.SupabaseHttpApi
import live.squidcloud.app.data.UnavailableTsCore

/**
 * Universal-link / custom-scheme delivery for iOS, fed by the Swift
 * host's `onOpenURL` (see iosApp/ContentView.swift). Snapshot state so
 * the Compose root recomposes when a link arrives, warm or cold.
 */
object IosLinks {
    var current by mutableStateOf<AuthDeepLink?>(null)
}

/** Called from Swift for every opened URL; parses with the shared parser. */
fun handleOpenURL(raw: String) {
    parseSquidDeepLink(raw)?.let { IosLinks.current = it }
}

/**
 * iOS entry point called from the Swift host (iosApp/ContentView.swift).
 * Config comes from the host's Info.plist / environment so no key is
 * compiled into the framework: `SQUID_SUPABASE_URL` / `SQUID_SUPABASE_ANON_KEY`.
 * Unconfigured builds run on the fake API so every screen still renders.
 */
fun MainViewController(
    supabaseUrl: String,
    anonKey: String
) = ComposeUIViewController {
    val config = SquidConfig(supabaseUrl, anonKey)
    val api = if (config.isConfigured) SupabaseHttpApi(config) else FakeSquidApi()
    SquidApp(
        api = api,
        tsCore = UnavailableTsCore(),
        supabaseUrl = supabaseUrl.ifBlank { "https://aouqcwbdoyrccjcrhzzi.supabase.co" },
        anonKey = anonKey,
        deepLink = IosLinks.current,
        onDeepLinkHandled = { IosLinks.current = null }
    )
}
