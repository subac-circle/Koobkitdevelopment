package com.egerony.app.core.config

import com.egerony.app.BuildConfig

object AppConfig {
    val supabaseUrl: String = BuildConfig.SUPABASE_URL
    val supabaseAnonKey: String = BuildConfig.SUPABASE_ANON_KEY
    val googleWebClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID

    /** False until real values are put in local.properties (Phase 3). */
    val isSupabaseConfigured: Boolean
        get() = supabaseUrl.startsWith("https://") &&
            !supabaseUrl.contains("YOUR_PROJECT") &&
            supabaseAnonKey.isNotBlank() &&
            supabaseAnonKey != "YOUR_ANON_KEY"

    const val DEEP_LINK_SCHEME = "egerony"
    const val DEEP_LINK_HOST = "auth"
    const val AUTH_REDIRECT_URL = "egerony://auth/callback"
    const val RECOVERY_PATH = "/callback/reset"
    const val RECOVERY_REDIRECT_URL = "egerony://auth/callback/reset"

    const val MIN_PASSWORD_LENGTH = 8
}
