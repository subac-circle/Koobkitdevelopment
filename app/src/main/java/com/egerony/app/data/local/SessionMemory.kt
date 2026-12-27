package com.egerony.app.data.local

import android.content.Context

/**
 * The last signed-in user, saved on this phone. Used only to keep the user "logged in" while the
 * network is down at start-up (the server cannot refresh the session then). Cleared on sign-out
 * or when the server says the session is no longer valid.
 */
class SessionMemory(context: Context) {
    private val prefs = context.getSharedPreferences("egerony_session_memory", Context.MODE_PRIVATE)

    val userId: String? get() = prefs.getString(KEY_ID, null)
    val email: String? get() = prefs.getString(KEY_EMAIL, null)

    fun save(id: String, email: String?) {
        if (id.isBlank()) return
        prefs.edit().putString(KEY_ID, id).putString(KEY_EMAIL, email).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ID = "user_id"
        const val KEY_EMAIL = "email"
    }
}
