package com.egerony.app.data.push

import com.egerony.app.core.util.appExceptionHandler
import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.resume

/**
 * Registers this phone's FCM token with the server (device_tokens) so the send-push Edge Function
 * can reach it. Does nothing when Firebase is not configured (no google-services.json at build).
 */
class PushManager(
    private val context: Context,
    private val clientProvider: () -> SupabaseClient
) {
    private val prefs = context.getSharedPreferences("push", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    private fun available(): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** Call after sign-in. */
    suspend fun register() {
        if (!available()) return
        val token = fetchToken() ?: return
        send(token)
    }

    /** Called by the messaging service when Firebase rotates the token. */
    fun onNewToken(token: String) {
        if (!available()) return
        scope.launch {
            try {
                send(token)
            } catch (_: Exception) {
                // not signed in yet: register() will send it after sign-in
            }
        }
    }

    /** Call BEFORE signing out, so the previous user stops receiving this phone's alerts. */
    suspend fun unregister() {
        val token = prefs.getString(KEY_TOKEN, null) ?: return
        try {
            clientProvider().postgrest.rpc("remove_device_token", buildJsonObject { put("p_token", token) })
        } catch (_: Exception) {
            // best effort
        }
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    private suspend fun send(token: String) {
        clientProvider().postgrest.rpc("register_device_token", buildJsonObject { put("p_token", token) })
        prefs.edit().putString(KEY_TOKEN, token).apply()
    }

    private suspend fun fetchToken(): String? = suspendCancellableCoroutine { cont ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
        }
    }

    private companion object {
        const val KEY_TOKEN = "fcm_token"
    }
}
