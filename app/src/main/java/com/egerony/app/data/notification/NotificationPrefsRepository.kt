package com.egerony.app.data.notification

import com.egerony.app.data.local.OfflineCache
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which notification types the user wants. All on by default (no saved row = all on). */
data class NotificationPrefs(
    val tournamentMatches: Boolean = true,
    val tournamentUpdates: Boolean = true,
    val footballStart: Boolean = true,
    val footballGoals: Boolean = true,
    val footballResults: Boolean = true
)

@Serializable
private data class PrefsDto(
    @SerialName("user_id") val userId: String,
    @SerialName("tournament_matches") val tournamentMatches: Boolean = true,
    @SerialName("tournament_updates") val tournamentUpdates: Boolean = true,
    @SerialName("football_start") val footballStart: Boolean = true,
    @SerialName("football_goals") val footballGoals: Boolean = true,
    @SerialName("football_results") val footballResults: Boolean = true
)

/** Reads / saves the user's own row in `notification_prefs` (RLS: own row only). */
class NotificationPrefsRepository(
    private val clientProvider: () -> SupabaseClient,
    private val uidProvider: () -> String?,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()

    private fun uid(): String =
        client.auth.currentUserOrNull()?.id ?: uidProvider() ?: throw IllegalStateException("Not signed in")

    suspend fun load(): NotificationPrefs {
        val row = cache.read<List<PrefsDto>>("notification_prefs") {
            client.from("notification_prefs")
                .select { filter { eq("user_id", uid()) } }
                .decodeList<PrefsDto>()
        }.firstOrNull() ?: return NotificationPrefs()
        return NotificationPrefs(
            row.tournamentMatches, row.tournamentUpdates,
            row.footballStart, row.footballGoals, row.footballResults
        )
    }

    suspend fun save(p: NotificationPrefs) {
        client.from("notification_prefs").upsert(
            PrefsDto(
                userId = uid(),
                tournamentMatches = p.tournamentMatches,
                tournamentUpdates = p.tournamentUpdates,
                footballStart = p.footballStart,
                footballGoals = p.footballGoals,
                footballResults = p.footballResults
            )
        )
    }
}
