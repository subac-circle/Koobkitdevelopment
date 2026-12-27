package com.egerony.app.feature.auth

import com.egerony.app.core.util.ErrorLog
import android.content.Context
import android.content.Intent
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.config.AppConfig
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.auth.AuthRepository
import com.egerony.app.data.auth.SessionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthState {
    data object Loading : AuthState
    data class SignedIn(val userId: String, val email: String?) : AuthState
    data object SignedOut : AuthState
    data object PasswordRecovery : AuthState
}

sealed interface AuthEvent {
    data object GoToVerifyEmail : AuthEvent
}

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** Email we are waiting to be verified (shown on the verify screen). */
    val pendingEmail: String? = null,
    /** Set when login failed because the email is not confirmed yet. */
    val unconfirmedEmail: String? = null
)

class AuthViewModel(private val repo: AuthRepository?) : ViewModel() {

    private val recoveryPending = MutableStateFlow(false)
    private var lastHandledLink: String? = null

    val authState: StateFlow<AuthState> =
        if (repo == null) {
            MutableStateFlow<AuthState>(AuthState.SignedOut)
        } else {
            combine<SessionInfo, Boolean, AuthState>(repo.sessionInfo, recoveryPending) { info, recovery ->
                when (info) {
                    is SessionInfo.Initializing -> AuthState.Loading
                    is SessionInfo.Active ->
                        if (recovery) AuthState.PasswordRecovery
                        else AuthState.SignedIn(info.userId, info.email)
                    is SessionInfo.None -> AuthState.SignedOut
                }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, AuthState.Loading)
        }

    private val _ui = MutableStateFlow(AuthUiState())
    val ui: StateFlow<AuthUiState> = _ui.asStateFlow()

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events: Flow<AuthEvent> = _events.receiveAsFlow()

    val isConfigured: Boolean get() = repo != null

    fun clearMessages() {
        _ui.update { it.copy(error = null, info = null, unconfirmedEmail = null) }
    }

    fun signIn(email: String, password: String) {
        val e = email.trim()
        if (!isValidEmail(e)) return fail("Geli email sax ah.")
        if (password.isEmpty()) return fail("Geli password-ka.")
        launchAuth { r ->
            try {
                r.signIn(e, password)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (ex.message?.contains("not confirmed", ignoreCase = true) == true) {
                    _ui.update { it.copy(unconfirmedEmail = e) }
                }
                throw ex
            }
        }
    }

    fun signUp(displayName: String, username: String, email: String, password: String, confirm: String) {
        val e = email.trim()
        val name = displayName.trim()
        val user = username.trim().lowercase()
        if (name.length > 60) return fail("Magaca aad buu u dheer yahay.")
        if (name.split(Regex("\\s+")).count { it.length >= 2 } < 3) {
            return fail("Geli magacaaga oo saddex ah (tusaale: Axmed Cali Maxamed).")
        }
        if (!USERNAME_REGEX.matches(user)) {
            return fail("Username-ku waa inuu ahaadaa 3 ilaa 20 xaraf: a-z, 0-9 iyo _ kaliya.")
        }
        if (!isValidEmail(e)) return fail("Geli email sax ah.")
        if (password.length < AppConfig.MIN_PASSWORD_LENGTH) {
            return fail("Password-ku waa inuu noqdaa ugu yaraan ${AppConfig.MIN_PASSWORD_LENGTH} xaraf.")
        }
        if (password != confirm) return fail("Labada password isma laha.")
        launchAuth { r ->
            r.signUp(e, password, name, user)
            _ui.update { it.copy(pendingEmail = e) }
            _events.trySend(AuthEvent.GoToVerifyEmail)
        }
    }

    fun resendConfirmation(email: String?) {
        val e = email?.trim().orEmpty()
        if (!isValidEmail(e)) return fail("Geli email sax ah.")
        launchAuth { r ->
            r.resendConfirmation(e)
            _ui.update { it.copy(info = "Email cusub ayaa laguu diray. Fiiri inbox-kaaga.", unconfirmedEmail = null) }
        }
    }

    fun sendPasswordReset(email: String) {
        val e = email.trim()
        if (!isValidEmail(e)) return fail("Geli email sax ah.")
        launchAuth { r ->
            r.sendPasswordReset(e)
            _ui.update { it.copy(info = "Haddii email-kan jiro, link ayaa loogu diray. Fiiri inbox-kaaga.") }
        }
    }

    fun updatePassword(newPassword: String, confirm: String) {
        if (newPassword.length < AppConfig.MIN_PASSWORD_LENGTH) {
            return fail("Password-ku waa inuu noqdaa ugu yaraan ${AppConfig.MIN_PASSWORD_LENGTH} xaraf.")
        }
        if (newPassword != confirm) return fail("Labada password isma laha.")
        launchAuth { r ->
            r.updatePassword(newPassword)
            recoveryPending.value = false
        }
    }

    fun cancelRecovery() {
        recoveryPending.value = false
        signOut()
    }

    fun signOut() {
        val r = repo ?: return
        viewModelScope.launch {
            try {
                r.signOut()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(error = ex.toUserMessage()) }
            }
        }
    }

    /** Called from MainActivity for egerony://auth/callback links. */
    fun handleDeepLink(intent: Intent?) {
        val r = repo ?: return
        val uri = intent?.data ?: return
        if (uri.scheme != AppConfig.DEEP_LINK_SCHEME || uri.host != AppConfig.DEEP_LINK_HOST) return
        val key = uri.toString()
        if (key == lastHandledLink) return
        lastHandledLink = key

        if (uri.path == AppConfig.RECOVERY_PATH) {
            recoveryPending.value = true
            viewModelScope.launch {
                delay(30_000)
                if (authState.value !is AuthState.PasswordRecovery) recoveryPending.value = false
            }
        }
        r.handleDeepLink(intent)
    }

    /** "Continue with Google" button. [activityContext] = the Activity (the Google account sheet needs it). */
    fun signInWithGoogle(activityContext: Context) {
        val webId = AppConfig.googleWebClientId
        if (webId.isBlank()) {
            fail("Google sign-in weli lama habayn: ku dar GOOGLE_WEB_CLIENT_ID local.properties (eeg docs/google_signin_setup.md).")
            return
        }
        launchAuth { r ->
            try {
                r.signInWithGoogle(activityContext, webId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: GetCredentialCancellationException) {
                // the person closed the Google sheet, OR Google refused (wrong SHA-1 / client): keep the reason so it can be seen
                ErrorLog.record(ex)
                fail("Google waa la joojiyay (" + (ex.errorMessage?.toString() ?: ex.type) + "). Haddii aadan laftaadu xidhin, tag About > Dir qaladka oo noo soo dir.")
            } catch (ex: NoCredentialException) {
                ErrorLog.record(ex)
                fail("Google ma helin akoon la isticmaali karo. Hubi in telefoonkaaga ku jiro akoon Google, kadibna isku day mar kale.")
            } catch (ex: GetCredentialException) {
                ErrorLog.record(ex)
                fail("Gelitaanka Google wuu fashilmay. Isku day mar kale, ama isticmaal email-ka.")
            }
        }
    }

    private fun fail(message: String) {
        _ui.update { it.copy(error = message, info = null) }
    }

    private fun launchAuth(block: suspend (AuthRepository) -> Unit) {
        val r = repo
        if (r == null) {
            fail("Supabase weli lama habayn. Eeg Phase 3.")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isLoading = true, error = null, info = null) }
            try {
                block(r)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(error = ex.toUserMessage()) }
            }
            _ui.update { it.copy(isLoading = false) }
        }
    }

    private fun isValidEmail(value: String) = Patterns.EMAIL_ADDRESS.matcher(value).matches()

    companion object {
        val USERNAME_REGEX = Regex("^[a-z0-9_]{3,20}$")

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                AuthViewModel(app.container.authRepository)
            }
        }
    }
}
