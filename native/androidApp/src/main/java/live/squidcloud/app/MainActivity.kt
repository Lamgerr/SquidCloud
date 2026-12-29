package live.squidcloud.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import live.squidcloud.app.AuthDeepLink
import live.squidcloud.app.parseSquidDeepLink
import live.squidcloud.app.data.AndroidHost
import live.squidcloud.app.data.AppLock
import live.squidcloud.app.data.AppVersion
import live.squidcloud.app.data.ExternalFileStore
import live.squidcloud.app.data.FakeSquidApi
import live.squidcloud.app.data.SquidConfig
import live.squidcloud.app.data.SupabaseHttpApi

/**
 * Android host for the shared Compose UI. Intent surface carried over from
 * the old Capacitor shell (AndroidManifest.xml): launcher, https App Links
 * for squidcloud.vercel.app (OAuth return on /oauth/, signup-confirmation
 * landing on /dashboard), the live.squidcloud.app scheme (password
 * recovery), and SEND/SEND_MULTIPLE share targets whose URIs queue in
 * AndroidHost.sharedUris for the Dashboard.
 *
 * Deep links are parsed into AuthDeepLink and PKCE-exchanged in the shared
 * root (Main.kt); OAuth provider errors (?error=…) surface as toasts there.
 * The photo picker launcher is registered here (proper lifecycle) and
 * driven from shared code through AndroidHost.photoLauncher.
 */
class MainActivity : ComponentActivity() {

    private var deepLink by mutableStateOf<AuthDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Vault app: keep decrypted previews, TOTP seeds and API secrets out of
        // screenshots, screen recordings and the recents thumbnail.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) {
            setRecentsScreenshotEnabled(false)
        }
        AndroidHost.context = applicationContext
        AndroidHost.activity = this
        AndroidHost.photoLauncher = registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri -> AndroidHost.deliverPhoto(uri) }
        AndroidHost.fileLauncher = registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris -> AndroidHost.deliverFiles(uris) }
        AndroidHost.mediaPermLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result -> AndroidHost.deliverMediaPermission(result) }
        handleIntent(intent)

        AppVersion.name = BuildConfig.VERSION_NAME
        AppVersion.code = BuildConfig.VERSION_CODE
        val config = SquidConfig(BuildConfig.SQUID_SUPABASE_URL, BuildConfig.SQUID_SUPABASE_ANON_KEY)
        val api = if (config.isConfigured) SupabaseHttpApi(config) else FakeSquidApi()

        setContent {
            SquidApp(
                api = api,
                supabaseUrl = config.supabaseUrl,
                anonKey = config.anonKey,
                publicAppUrl = config.publicAppUrl,
                deepLink = deepLink,
                onDeepLinkHandled = { deepLink = null }
            )
        }
    }

    override fun onStop() {
        AppLock.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (AndroidHost.activity === this) AndroidHost.activity = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return

        // External viewer: another app asked SquidCloud to display a local
        // file. The content URI remains readable for the lifetime of this
        // activity; the shared viewer reads it directly.
        if (intent.action == Intent.ACTION_VIEW) {
            val data = intent.data
            if (data != null && (data.scheme == "content" || data.scheme == "file")) {
                ExternalFileStore.open(AndroidHost.describeUri(data))
                return
            }
        }

        // Share targets: files shared into SquidCloud from other apps.
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                if (uri != null && uri !in AndroidHost.sharedUris) {
                    AndroidHost.sharedUris.add(uri)
                }
                return
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("UNCHECKED_CAST")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                uris?.forEach { uri ->
                    if (uri !in AndroidHost.sharedUris) AndroidHost.sharedUris.add(uri)
                }
                return
            }
        }

        val uri: Uri = intent.data ?: return
        // Open-by-default links (verified App Links + app scheme):
        // OAuth return, signup-confirmation landing, recovery/next/tab
        // auth links, passkey returns. Parsing is shared with iOS.
        parseSquidDeepLink(uri.toString())?.let { deepLink = it }
    }
}
