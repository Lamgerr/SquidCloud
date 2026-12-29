package live.squidcloud.app.nav

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.Profile
import live.squidcloud.app.data.SessionStore
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.VaultSession

/** The five v1 surfaces, mirroring the web routes 1:1. */
enum class MainTab(val label: String, val route: String) {
    DASHBOARD("Files", "/dashboard"),
    ACCOUNT("Account", "/settings/account"),
    DEVELOPER("Developer", "/developer-api"),
    SUPPORT("Support", "/support")
}

sealed interface AppGate {
    /** Restoring a stored session / checking onboarding state. */
    data object Splash : AppGate

    /** No session — Auth screen (login / signup / forgot / reset views). */
    data object Auth : AppGate

    /** Signed in but profile has no username yet — OnboardingSetup. */
    data object Onboarding : AppGate

    /** Signed in and onboarded — the four-tab shell. */
    data class Main(val tab: MainTab = MainTab.DASHBOARD) : AppGate
}

data class AppUiState(
    val gate: AppGate = AppGate.Splash,
    val session: AuthSession? = null,
    val profile: Profile? = null,
    val busy: Boolean = false,
    val error: String? = null
)

/**
 * Owns the auth gate the web enforces with ProtectedRoute + the onboarding
 * redirect (src/App.tsx, src/pages/OnboardingSetup.tsx): splash while the
 * session restores, then Auth → Onboarding → Main. Kept as a plain class
 * over StateFlow so it needs no lifecycle library in common code.
 */
class AppViewModel(
    private val api: SquidApi
) {
    // Auth/session work must outlive individual screens and sheet animations.
    // A remembered composition scope throws `The coroutine scope left the
    // composition` if a late refresh lands after that node is gone.
    private val crashGuard = CoroutineExceptionHandler { _, e ->
        println("SquidCloud coroutine: ${e.message ?: e::class.simpleName}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + crashGuard)

    fun close() {
        scope.cancel()
    }
    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    val current: AppUiState get() = _state.value

    /** Tab queued by a deep link's ?next= (web: auth ?next= redirect target). */
    private var pendingTab: MainTab? = null

    fun queueTab(tab: MainTab?) {
        if (tab != null) pendingTab = tab
    }

    fun restore() {
        val stored = SessionStore.load()
        if (stored == null) {
            _state.update { it.copy(gate = AppGate.Auth) }
            return
        }
        scope.launch {
            setBusy(true)
            try {
                // Refresh first so expiry and a pending MFA step are
                // re-derived from the server (web: onAuthStateChange + AAL).
                val refreshed = runCatching { api.refreshSession(stored.refreshToken) }
                    .getOrDefault(stored)
                SessionStore.save(refreshed)
                if (refreshed.aal2Required) {
                    _state.update { it.copy(gate = AppGate.Auth, session = refreshed) }
                    return@launch
                }
                enterMain(refreshed, api.getProfile(refreshed))
            } catch (e: Exception) {
                SessionStore.clear()
                _state.update { it.copy(gate = AppGate.Auth, session = null, profile = null) }
            } finally {
                setBusy(false)
            }
        }
    }

    fun onSignedIn(session: AuthSession) {
        // MFA gate (web: AuthContext mfaRequired blocks the shell until the
        // challenge completes). The aal1 session is stored, but the app
        // stays on Auth where the verify step runs.
        if (session.aal2Required) {
            SessionStore.save(session)
            _state.update { it.copy(gate = AppGate.Auth, session = session, error = null) }
            return
        }
        SessionStore.save(session)
        scope.launch {
            setBusy(true)
            try {
                enterMain(session, api.getProfile(session))
            } catch (e: Exception) {
                // A brand-new account may have no profile row yet — onboarding
                // is still the right gate; the web creates it during signup.
                _state.update {
                    it.copy(
                        gate = AppGate.Onboarding,
                        session = session,
                        error = null
                    )
                }
            } finally {
                setBusy(false)
            }
        }
    }

    fun onOnboardingComplete(profile: Profile) {
        val session = current.session ?: return
        _state.update { it.copy(gate = AppGate.Main(), profile = profile, session = session, error = null) }
    }

    fun selectTab(tab: MainTab) {
        val gate = current.gate
        if (gate is AppGate.Main) {
            _state.update { it.copy(gate = gate.copy(tab = tab)) }
        }
    }

    fun signOut(reason: String? = null) {
        val session = current.session
        scope.launch {
            if (session != null) runCatching { api.signOut(session) }
            VaultSession.lock()
            pendingTab = null
            SessionStore.clear()
            _state.update { AppUiState(gate = AppGate.Auth, error = reason) }
        }
    }

    fun setBusy(busy: Boolean) = _state.update { it.copy(busy = busy) }

    fun setError(message: String?) = _state.update { it.copy(error = message) }

    private fun enterMain(session: AuthSession, profile: Profile) {
        _state.update {
            it.copy(
                session = session,
                profile = profile,
                error = null,
                gate = if (profile.isOnboardingComplete) {
                    val tab = pendingTab
                    pendingTab = null
                    AppGate.Main(tab ?: MainTab.DASHBOARD)
                } else {
                    AppGate.Onboarding
                }
            )
        }
    }
}
