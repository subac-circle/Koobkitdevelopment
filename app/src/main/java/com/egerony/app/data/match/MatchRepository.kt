package com.egerony.app.data.match

import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.model.FinishedMatch
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.MyMatch
import com.egerony.app.data.model.RefereeMatch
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
private data class MyMatchDto(
    val id: String,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String,
    val round: Int = 1,
    val status: String = "ready",
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("i_won") val iWon: Boolean = false
)

@Serializable
private data class FinishedMatchDto(
    val id: String,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String,
    val round: Int = 1,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("home_photo") val homePhoto: String? = null,
    @SerialName("away_photo") val awayPhoto: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("winner_name") val winnerName: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("i_won") val iWon: Boolean = false
)

@Serializable
private data class RefereeMatchDto(
    val id: String,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String,
    val round: Int = 1,
    val status: String = "scheduled",
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("home_participant_id") val homeId: String? = null,
    @SerialName("away_participant_id") val awayId: String? = null,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null
)

@Serializable
private data class LiveGoalsDto(
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null
)

class MatchRepository(
    private val clientProvider: () -> SupabaseClient,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun myMatches(): List<MyMatch> =
        cache.read<List<MyMatchDto>>("my_matches") {
            client.from("my_matches")
                .select { order("scheduled_at", Order.ASCENDING) }
                .decodeList<MyMatchDto>()
        }
            .mapNotNull { d ->
                val g = Game.fromId(d.game) ?: return@mapNotNull null
                MyMatch(
                    d.id, d.tournamentName, g, d.round, d.status, d.scheduledAt,
                    d.homeName, d.awayName, d.homeScore, d.awayScore, d.iWon
                )
            }

    /** Finished matches, newest first (view match_history, migration 0044). [FinishedMatch.isMine] marks mine. */
    suspend fun matchHistory(): List<FinishedMatch> =
        cache.read<List<FinishedMatchDto>>("match_history") {
            client.from("match_history")
                .select {
                    order("finished_at", Order.DESCENDING)
                    limit(100)
                }
                .decodeList<FinishedMatchDto>()
        }
            .mapNotNull { d ->
                val g = Game.fromId(d.game) ?: return@mapNotNull null
                FinishedMatch(
                    d.id, d.tournamentName, g, d.round, d.homeName, d.awayName, d.homePhoto, d.awayPhoto,
                    d.homeScore, d.awayScore, d.winnerName, d.startedAt, d.finishedAt, d.durationSeconds,
                    d.isMine, d.iWon
                )
            }

    suspend fun refereeMatches(): List<RefereeMatch> =
        cache.read<List<RefereeMatchDto>>("referee_matches") {
            client.from("referee_matches")
                .select { order("scheduled_at", Order.ASCENDING) }
                .decodeList<RefereeMatchDto>()
        }
            .mapNotNull { d ->
                val g = Game.fromId(d.game) ?: return@mapNotNull null
                RefereeMatch(
                    d.id, d.tournamentName, g, d.round, d.status, d.scheduledAt,
                    d.homeId, d.awayId, d.homeName, d.awayName
                )
            }

    suspend fun startMatch(matchId: String) {
        client.postgrest.rpc("start_match", buildJsonObject { put("p_match", matchId) })
    }

    /** Goals written so far in a LIVE match (home, away), or null when the match is not live / not visible. */
    suspend fun liveGoals(matchId: String): Pair<Int, Int>? =
        client.from("live_matches")
            .select(Columns.list("home_score", "away_score")) { filter { eq("id", matchId) } }
            .decodeList<LiveGoalsDto>()
            .firstOrNull()
            ?.let { (it.homeScore ?: 0) to (it.awayScore ?: 0) }

    /** Ends the match: the player with more goals wins, the written goals are the result. Tie = error "tie". */
    suspend fun finishByGoals(matchId: String) {
        client.postgrest.rpc("finish_match_by_goals", buildJsonObject { put("p_match", matchId) })
    }

    /** Removes a player: the other one wins (goals already written count). [loserId] = participant id. */
    suspend fun forfeit(matchId: String, loserId: String) {
        client.postgrest.rpc(
            "forfeit_match",
            buildJsonObject {
                put("p_match", matchId)
                put("p_loser", loserId)
            }
        )
    }

    /** The winner is "Finished", the other player "Failed". Scores are optional. */
    suspend fun publishResult(matchId: String, winnerId: String, homeScore: Int?, awayScore: Int?) {
        client.postgrest.rpc(
            "publish_result",
            buildJsonObject {
                put("p_match", matchId)
                put("p_winner", winnerId)
                if (homeScore != null) put("p_home_score", homeScore)
                if (awayScore != null) put("p_away_score", awayScore)
            }
        )
    }
}
