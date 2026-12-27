package com.egerony.app.data.admin

import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.model.AdminTeam
import com.egerony.app.data.model.AdminUser
import com.egerony.app.data.profile.AppRole
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class UserDto(
    val id: String,
    @SerialName("display_name") val displayName: String = "",
    val email: String? = null,
    val role: String = "user",
    @SerialName("banned_at") val bannedAt: String? = null,
    @SerialName("ban_reason") val banReason: String? = null
) {
    fun toDomain() = AdminUser(
        id, displayName.ifBlank { email.orEmpty() }, email, AppRole.from(role), bannedAt, banReason
    )
}

@Serializable
private data class TeamDto(
    val id: String,
    val name: String = "",
    @SerialName("coach_name") val coachName: String = "",
    @SerialName("coach_phone") val coachPhone: String = ""
)

/** Owner-only operations. Every call is re-checked in the database (RLS + SECURITY DEFINER). */
class AdminRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun users(): List<AdminUser> =
        client.from("profiles")
            .select(Columns.list("id", "display_name", "email", "role", "banned_at", "ban_reason")) {
                order("display_name", Order.ASCENDING)
            }
            .decodeList<UserDto>()
            .map { it.toDomain() }

    suspend fun referees(): List<AdminUser> =
        client.from("profiles")
            .select(Columns.list("id", "display_name", "email", "role")) {
                filter { isIn("role", listOf("referee", "owner")) }
                order("display_name", Order.ASCENDING)
            }
            .decodeList<UserDto>()
            .map { it.toDomain() }

    /** Owner stops a running tournament; the players are notified (with the reason) by the database. */
    suspend fun cancelTournament(tournamentId: String, reason: String?) {
        client.postgrest.rpc(
            "cancel_tournament",
            buildJsonObject {
                put("p_id", tournamentId)
                put("p_reason", reason?.trim()?.takeIf { it.isNotEmpty() })
            }
        )
    }

    suspend fun teams(): List<AdminTeam> =
        client.from("sport_teams")
            .select(Columns.list("id", "name", "coach_name", "coach_phone")) {
                order("name", Order.ASCENDING)
            }
            .decodeList<TeamDto>()
            .map { AdminTeam(it.id, it.name, it.coachName, it.coachPhone) }

    suspend fun updateTeam(teamId: String, name: String, coachName: String, coachPhone: String) {
        client.postgrest.rpc(
            "admin_update_team",
            buildJsonObject {
                put("p_team", teamId)
                put("p_name", name)
                put("p_coach_name", coachName)
                put("p_coach_phone", coachPhone)
            }
        )
    }

    /** The team owner and its members are notified. A team that ever entered a tournament cannot be deleted. */
    suspend fun deleteTeam(teamId: String, reason: String?) {
        client.postgrest.rpc(
            "admin_delete_team",
            buildJsonObject {
                put("p_team", teamId)
                put("p_reason", reason?.trim()?.takeIf { it.isNotEmpty() })
            }
        )
    }

    /** Owner only. A ban is enforced by the database (sign-in blocked, sessions deleted, user notified). */
    suspend fun setBan(userId: String, banned: Boolean, reason: String?) {
        client.postgrest.rpc(
            "admin_set_ban",
            buildJsonObject {
                put("p_user", userId)
                put("p_banned", banned)
                put("p_reason", reason?.trim()?.takeIf { it.isNotEmpty() })
            }
        )
    }

    suspend fun setRole(userId: String, role: AppRole) {
        client.postgrest.rpc(
            "set_user_role",
            buildJsonObject {
                put("target", userId)
                put("new_role", role.name.lowercase())
            }
        )
    }

    /** Owner / Referee: start a READY or SCHEDULED match right now (LIVE). Both players are notified. */
    suspend fun startMatchNow(matchId: String) {
        client.postgrest.rpc("start_match_now", buildJsonObject { put("p_match", matchId) })
    }

    /** Owner / Referee: open tournament with exactly 2 players -> bracket + LIVE match in one step. */
    suspend fun startTournamentNow(tournamentId: String) {
        client.postgrest.rpc("start_tournament_now", buildJsonObject { put("p_tournament", tournamentId) })
    }

    suspend fun generateBracket(tournamentId: String) {
        client.postgrest.rpc(
            "generate_knockout_bracket",
            buildJsonObject { put("p_tournament", tournamentId) }
        )
    }

    suspend fun updateTournament(tournamentId: String, name: String, max: Int, details: TournamentDetailsInput) {
        val viewers = details.parsedMaxViewers()
        client.postgrest.rpc(
            "admin_update_tournament",
            buildJsonObject {
                put("p_id", tournamentId)
                put("p_name", name)
                put("p_max", max)
                put("p_description", details.description)
                put("p_match_format", details.matchFormat)
                put("p_region", details.region)
                put("p_rules", details.rules)
                put("p_prize_text", details.prizeText)
                put("p_sponsor_name", details.sponsorName)
                put("p_sponsor_details", details.sponsorDetails)
            }
        )
        client.postgrest.rpc(
            "set_tournament_max_viewers",
            buildJsonObject {
                put("p_id", tournamentId)
                put("p_max", viewers)
            }
        )
        client.postgrest.rpc(
            "set_tournament_run_mode",
            buildJsonObject {
                put("p_id", tournamentId)
                put("p_mode", details.runMode)
            }
        )
    }

    suspend fun deleteTournament(tournamentId: String) {
        client.postgrest.rpc(
            "delete_tournament",
            buildJsonObject { put("p_id", tournamentId) }
        )
    }

    /** [isoTime] like 2026-10-12T15:00:00+03:00. Also used to reschedule (logged in the database). */
    suspend fun scheduleMatch(matchId: String, isoTime: String, refereeId: String) {
        client.postgrest.rpc(
            "schedule_match",
            buildJsonObject {
                put("p_match", matchId)
                put("p_scheduled_at", isoTime)
                put("p_referee", refereeId)
            }
        )
    }
}
