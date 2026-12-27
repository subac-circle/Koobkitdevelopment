package com.egerony.app.data.remote

import com.egerony.app.core.config.AppConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

/** Only the anon key is used here. Service-role keys never ship in the app. */
fun createKoobkitSupabaseClient(): SupabaseClient = createSupabaseClient(
    supabaseUrl = AppConfig.supabaseUrl,
    supabaseKey = AppConfig.supabaseAnonKey
) {
    install(Auth) {
        host = AppConfig.DEEP_LINK_HOST
        scheme = AppConfig.DEEP_LINK_SCHEME
        flowType = FlowType.PKCE
    }
    install(Postgrest)
    install(Realtime)
    install(Storage)
    install(Functions)
}
