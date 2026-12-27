package com.egerony.app.data.auth

import android.content.Context
import android.content.Intent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import java.security.MessageDigest
import java.util.UUID
import com.egerony.app.core.config.AppConfig
import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.local.SessionMemory
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** SDK-independent view of the session, so the UI never touches Supabase types. */
sealed interface SessionInfo {
    data object Initializing : SessionInfo
    data class Active(val userId: String, val email: String?) : SessionInfo
    data object None : SessionInfo
}

class AuthRepository(
    private val client: SupabaseClient,
    private val memory: SessionMemory,
    private val cache: OfflineCache
) {

    val sessionInfo: Flow<SessionInfo> = client.auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Initializing -> SessionInfo.Initializing
            is SessionStatus.Authenticated -> {
                val user = status.session.user
                val id = user?.id.orEmpty()
                if (id.isNotBlank()) memory.save(id, user?.email)
                SessionInfo.Active(id, user?.email)
            }
            is SessionStatus.NotAuthenticated -> {
                // Really signed out (or the server rejected the session): forget this user.
                memory.clear()
                cache.clearAll()
                SessionInfo.None
            }
            is SessionStatus.RefreshFailure -> {
                // No internet at start-up: the session cannot be refreshed right now, but the user
                // is still logged in. The SDK keeps retrying and recovers once online.
                val user = client.auth.currentUserOrNull()
                val id = user?.id ?: memory.userId
                if (id != null) SessionInfo.Active(id, user?.email ?: memory.email) else SessionInfo.None
            }
            else -> SessionInfo.None
        }
    }

    suspend fun signUp(emailValue: String, passwordValue: String, displayName: String, username: String) {
        client.auth.signUpWith(Email, redirectUrl = AppConfig.AUTH_REDIRECT_URL) {
            email = emailValue
            password = passwordValue
            data = buildJsonObject {
                put("display_name", displayName)
                put("username", username)
            }
        }
    }

    suspend fun signIn(emailValue: String, passwordValue: String) {
        client.auth.signInWith(Email) {
            email = emailValue
            password = passwordValue
        }
    }

    /**
     * "Continue with Google": the phone's own Google account sheet (Credential Manager) gives a Google ID token,
     * and Supabase turns it into a session. No browser, free. [activityContext] must be an Activity.
     * A one-time nonce is sent so a stolen token cannot be replayed.
     * Throws androidx.credentials exceptions (cancelled / no account / not set up) for the caller to explain.
     */
    suspend fun signInWithGoogle(activityContext: Context, webClientId: String) {
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val manager = CredentialManager.create(activityContext)
        val result = try {
            // 1) the quick bottom sheet with the Google accounts of this phone
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setNonce(hashedNonce)
                .build()
            manager.getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: NoCredentialException) {
            // 2) the sheet found nothing: Google's full "Sign in with Google" screen (it can also add an account)
            val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(hashedNonce).build()
            manager.getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        }
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            client.auth.signInWith(IDToken) {
                idToken = google.idToken
                provider = Google
                nonce = rawNonce
            }
        } else {
            throw IllegalStateException("Unsupported credential type")
        }
    }

    suspend fun resendConfirmation(emailValue: String) {
        client.auth.resendEmail(OtpType.Email.SIGNUP, emailValue)
    }

    suspend fun sendPasswordReset(emailValue: String) {
        client.auth.resetPasswordForEmail(
            email = emailValue,
            redirectUrl = AppConfig.RECOVERY_REDIRECT_URL
        )
    }

    suspend fun updatePassword(newPassword: String) {
        client.auth.updateUser { password = newPassword }
    }

    suspend fun signOut() {
        client.auth.signOut()
    }

    fun handleDeepLink(intent: Intent) {
        client.handleDeeplinks(intent)
    }
}
