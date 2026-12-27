package com.egerony.app.data.duel

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class DuelOpponent(
    val id: String = "",
    val name: String = "",
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("in_game_name") val inGameName: String? = null,
    val rating: Int = 1000,
    val tier: String = "Bronze"
)

@Serializable
data class DuelScore(val my: Int = 0, val opp: Int = 0)

/** One 1v1 duel (Quick Match, Challenge or Open Challenge). The server decides every field. */
@Serializable
data class DuelInfo(
    val id: String = "",
    val kind: String = "quick",
    val game: String = "efootball",
    @SerialName("match_format") val matchFormat: String = "best_of_1",
    val status: String = "pending",
    @SerialName("match_id") val matchId: String? = null,
    val mismatches: Int = 0,
    @SerialName("expires_in") val expiresIn: Int = 0,
    @SerialName("me_ok") val meOk: Boolean = false,
    @SerialName("opp_ok") val oppOk: Boolean = false,
    @SerialName("i_started") val iStarted: Boolean = false,
    @SerialName("my_report") val myReport: DuelScore? = null,
    @SerialName("opp_reported") val oppReported: Boolean = false,
    @SerialName("my_shots") val myShots: Int = 0,
    @SerialName("opp_shots") val oppShots: Int = 0,
    val disputed: Boolean = false,
    val opponent: DuelOpponent? = null,
    // only in "last" (a duel that just ended)
    val won: Boolean? = null,
    val delta: Int? = null,
    @SerialName("rating_after") val ratingAfter: Int? = null,
    val xp: Int? = null,
    @SerialName("my_score") val myScore: Int? = null,
    @SerialName("opp_score") val oppScore: Int? = null,
    @SerialName("i_won") val iWon: Boolean? = null
)

@Serializable
data class DuelQueue(
    val game: String = "efootball",
    @SerialName("match_format") val matchFormat: String = "best_of_1",
    val waited: Int = 0
)

@Serializable
data class DuelOverview(
    val queue: DuelQueue? = null,
    val duel: DuelInfo? = null,
    val incoming: List<DuelInfo> = emptyList(),
    val outgoing: List<DuelInfo> = emptyList(),
    val last: DuelInfo? = null
)

@Serializable
data class OpenChallenge(
    @SerialName("duel_id") val duelId: String,
    @SerialName("user_id") val userId: String,
    val name: String = "",
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val rating: Int = 1000,
    val tier: String = "Bronze",
    val game: String = "efootball",
    @SerialName("match_format") val matchFormat: String = "best_of_1"
)

@Serializable
data class DuelShot(val path: String = "", val mine: Boolean = false, val at: String? = null)

/** One row of "my Quick Match history". Scores are present only when both players agreed. */
@Serializable
data class DuelHistoryItem(
    val id: String = "",
    @SerialName("match_id") val matchId: String? = null,
    val game: String = "efootball",
    @SerialName("match_format") val matchFormat: String = "best_of_1",
    val status: String = "finished",
    val at: String? = null,
    val agreed: Boolean = false,
    val forfeit: Boolean = false,
    @SerialName("my_score") val myScore: Int? = null,
    @SerialName("opp_score") val oppScore: Int? = null,
    @SerialName("i_won") val iWon: Boolean? = null,
    val delta: Int? = null,
    val opponent: DuelOpponent? = null,
    val shots: List<DuelShot> = emptyList()
)

@Serializable
data class LiveDuel(
    @SerialName("match_id") val matchId: String,
    val game: String = "efootball",
    @SerialName("home_name") val homeName: String = "",
    @SerialName("away_name") val awayName: String = "",
    @SerialName("home_photo") val homePhoto: String? = null,
    @SerialName("away_photo") val awayPhoto: String? = null,
    @SerialName("home_rating") val homeRating: Int = 1000,
    @SerialName("away_rating") val awayRating: Int = 1000
)

fun duelGameLabel(game: String) = if (game == "fcmobile") "FC Mobile" else "eFootball"
fun duelFormatLabel(format: String) = if (format == "best_of_3") "Best of 3" else "Best of 1"

class DuelRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun overview(): DuelOverview =
        client.postgrest.rpc("duel_overview").decodeAs<DuelOverview>()

    suspend fun join(game: String, format: String) {
        client.postgrest.rpc("quick_match_join", buildJsonObject {
            put("p_game", game)
            put("p_format", format)
        })
    }

    suspend fun cancelSearch() {
        client.postgrest.rpc("quick_match_cancel")
    }

    suspend fun challenge(userId: String, game: String, format: String) {
        client.postgrest.rpc("duel_challenge", buildJsonObject {
            put("p_user", userId)
            put("p_game", game)
            put("p_format", format)
        })
    }

    suspend fun respond(duelId: String, accept: Boolean) {
        client.postgrest.rpc("duel_respond", buildJsonObject {
            put("p_duel", duelId)
            put("p_accept", accept)
        })
    }

    suspend fun cancel(duelId: String) {
        client.postgrest.rpc("duel_cancel", buildJsonObject { put("p_duel", duelId) })
    }

    suspend fun openCreate(game: String, format: String) {
        client.postgrest.rpc("duel_open_create", buildJsonObject {
            put("p_game", game)
            put("p_format", format)
        })
    }

    suspend fun openList(game: String?): List<OpenChallenge> =
        client.postgrest.rpc("duel_open_list", buildJsonObject { put("p_game", game) }).decodeList<OpenChallenge>()

    suspend fun openJoin(duelId: String) {
        client.postgrest.rpc("duel_open_join", buildJsonObject { put("p_duel", duelId) })
    }

    /** Returns "waiting", "finished", "mismatch" or "cancelled". */
    suspend fun report(matchId: String, my: Int, opp: Int): String =
        client.postgrest.rpc("duel_report", buildJsonObject {
            put("p_match", matchId)
            put("p_my", my)
            put("p_opp", opp)
        }).decodeAs<String>()

    suspend fun history(limit: Int = 20): List<DuelHistoryItem> =
        client.postgrest.rpc("duel_history", buildJsonObject { put("p_limit", limit) }).decodeAs<List<DuelHistoryItem>>()

    suspend fun liveDuels(): List<LiveDuel> = client.postgrest.rpc("live_duels").decodeList<LiveDuel>()

    fun shotUrl(path: String): String = client.storage.from("duel-shots").publicUrl(path)

    /** Uploads one screenshot (JPEG) of the game and registers it. The opponent is told that the game is over. */
    suspend fun uploadShot(matchId: String, jpeg: ByteArray) {
        val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
        val path = "$matchId/${uid}_${System.currentTimeMillis()}.jpg"
        client.storage.from("duel-shots").upload(path, jpeg)
        client.postgrest.rpc("duel_shot_add", buildJsonObject {
            put("p_match", matchId)
            put("p_path", path)
        })
    }

    suspend fun forfeit(matchId: String) {
        client.postgrest.rpc("duel_forfeit", buildJsonObject { put("p_match", matchId) })
    }
}
