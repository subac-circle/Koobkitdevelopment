package com.egerony.app.data.stats

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class H2hMatch(val at: String? = null, val my: Int? = null, val opp: Int? = null, val won: Boolean? = null, val duel: Boolean = false)

@Serializable
data class HeadToHead(
    val matches: Int = 0,
    @SerialName("my_wins") val myWins: Int = 0,
    @SerialName("opp_wins") val oppWins: Int = 0,
    val last: H2hMatch? = null,
    val best: H2hMatch? = null,
    val recent: List<H2hMatch> = emptyList(),
    @SerialName("me_name") val meName: String = "",
    @SerialName("opp_name") val oppName: String = ""
)

@Serializable
data class Achievement(
    val key: String, val title: String, val emoji: String = "", val desc: String = "",
    val progress: Int = 0, val target: Int = 1, val earned: Boolean = false
)

@Serializable
data class Achievements(
    val matches: Int = 0, val wins: Int = 0, val titles: Int = 0,
    val streak: Int = 0, @SerialName("best_streak") val bestStreak: Int = 0,
    val items: List<Achievement> = emptyList()
)

@Serializable
data class CardPlayer(
    @SerialName("user_id") val userId: String? = null, val name: String = "",
    val score: Int? = null, val delta: Int? = null, val rating: Int? = null, val streak: Int = 0,
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
data class CardMvp(val name: String = "", val reason: String = "", val score: String? = null, val delta: Int? = null)

@Serializable
data class ResultCard(
    @SerialName("match_id") val matchId: String,
    val game: String = "", @SerialName("tournament_name") val tournamentName: String? = null,
    @SerialName("is_duel") val isDuel: Boolean = false, val forfeit: Boolean = false,
    val winner: CardPlayer = CardPlayer(), val loser: CardPlayer = CardPlayer(), val mvp: CardMvp? = null
)

@Serializable
data class ReactionCounts(val total: Map<String, Int> = emptyMap(), val recent: Map<String, Int> = emptyMap())

@Serializable
data class MatchComment(
    val id: String, @SerialName("user_id") val userId: String, val name: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null, val body: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    val mine: Boolean = false, @SerialName("can_hide") val canHide: Boolean = false
)

@Serializable
data class MatchDetails(
    val status: String = "", @SerialName("is_bye") val isBye: Boolean = false,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    @SerialName("match_format") val matchFormat: String? = null,
    val game: String = "", @SerialName("is_duel") val isDuel: Boolean = false,
    val referee: String? = null, val comments: Int = 0,
    @SerialName("can_card") val canCard: Boolean = false,
    @SerialName("result_requested") val resultRequested: Boolean = false
)

@Serializable
data class ResultFinal(
    @SerialName("match_id") val matchId: String? = null,
    @SerialName("home_name") val homeName: String? = null, @SerialName("home_photo") val homePhoto: String? = null,
    @SerialName("away_name") val awayName: String? = null, @SerialName("away_photo") val awayPhoto: String? = null,
    @SerialName("home_score") val homeScore: Int? = null, @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("winner_name") val winnerName: String? = null, @SerialName("winner_photo") val winnerPhoto: String? = null,
    @SerialName("duration_min") val durationMin: Int? = null
)

@Serializable
data class ResultMatchRow(
    val round: Int = 0, val home: String? = null, val away: String? = null,
    @SerialName("home_score") val homeScore: Int? = null, @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("home_won") val homeWon: Boolean = false, @SerialName("away_won") val awayWon: Boolean = false
)

@Serializable
data class ResultDetails(
    val name: String = "", val game: String = "", val format: String = "", @SerialName("match_format") val matchFormat: String? = null,
    val status: String = "", val organizer: String? = null,
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    val joined: Int = 0, @SerialName("prize_text") val prizeText: String? = null,
    @SerialName("prize_cents") val prizeCents: Int = 0, val currency: String = "USD",
    @SerialName("sponsor_name") val sponsorName: String? = null,
    @SerialName("sponsor_details") val sponsorDetails: String? = null,
    val viewers: Int = 0, @SerialName("watch_minutes") val watchMinutes: Int = 0, @SerialName("follows_gained") val followsGained: Int = 0,
    @SerialName("final") val finalMatch: ResultFinal = ResultFinal(),
    @SerialName("goals_total") val goalsTotal: Int = 0,
    @SerialName("matches_played") val matchesPlayed: Int = 0,
    val matches: List<ResultMatchRow> = emptyList()
)

@Serializable
data class EvidenceItem(
    val id: String, val path: String, val kind: String = "final",
    @SerialName("match_id") val matchId: String = "", val round: Int = 0,
    @SerialName("subject_name") val subjectName: String? = null,
    @SerialName("reported_home") val reportedHome: Int? = null,
    @SerialName("reported_away") val reportedAway: Int? = null,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

fun gameName(game: String) = when (game) {
    "efootball" -> "eFootball"; "fcmobile" -> "FC Mobile"; "pubg" -> "PUBG Mobile"; "freefire" -> "Free Fire"; "sport" -> "Sport"; else -> game
}

class StatsRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun headToHead(other: String): HeadToHead =
        client.postgrest.rpc("head_to_head", buildJsonObject { put("p_other", other) }).decodeAs<HeadToHead>()

    suspend fun achievements(userId: String?): Achievements =
        client.postgrest.rpc("player_achievements", buildJsonObject { if (userId != null) put("p_user", userId) }).decodeAs<Achievements>()

    suspend fun resultCard(matchId: String): ResultCard? =
        client.postgrest.rpc("match_result_card", buildJsonObject { put("p_match", matchId) }).decodeAsOrNull<ResultCard>()

    suspend fun react(matchId: String, emoji: String) {
        client.postgrest.rpc("match_react", buildJsonObject { put("p_match", matchId); put("p_emoji", emoji) })
    }

    suspend fun reactionCounts(matchId: String): ReactionCounts =
        client.postgrest.rpc("match_reaction_counts", buildJsonObject { put("p_match", matchId) }).decodeAs<ReactionCounts>()

    suspend fun comments(matchId: String): List<MatchComment> =
        client.postgrest.rpc("match_comments_list", buildJsonObject { put("p_match", matchId); put("p_limit", 60) })
            .decodeAs<List<MatchComment>>()

    suspend fun commentAdd(matchId: String, body: String) {
        client.postgrest.rpc("match_comment_add", buildJsonObject { put("p_match", matchId); put("p_body", body) })
    }

    suspend fun commentHide(id: String) {
        client.postgrest.rpc("match_comment_hide", buildJsonObject { put("p_id", id) })
    }

    suspend fun matchDetails(matchId: String): MatchDetails? =
        client.postgrest.rpc("match_details", buildJsonObject { put("p_match", matchId) }).decodeAsOrNull<MatchDetails>()

    suspend fun watchSet(tournamentId: String, on: Boolean) {
        client.postgrest.rpc("tournament_watch_set", buildJsonObject { put("p_tournament", tournamentId); put("p_on", on) })
    }

    suspend fun myWatches(): List<String> =
        client.postgrest.rpc("my_start_watches").decodeAs<List<String>>()

    suspend fun resultDetails(tournamentId: String): ResultDetails? =
        client.postgrest.rpc("tournament_result_details", buildJsonObject { put("p_tournament", tournamentId) })
            .decodeAsOrNull<ResultDetails>()

    /** Referee: save one screenshot (JPEG) of a player's screen as evidence, together with the score entered at that moment. */
    suspend fun addEvidence(matchId: String, subjectUserId: String?, jpeg: ByteArray, kind: String = "final") {
        val path = "$matchId/${System.currentTimeMillis()}_${subjectUserId?.take(8) ?: "x"}.jpg"
        client.storage.from("match-evidence").upload(path, jpeg)
        client.postgrest.rpc("match_evidence_add", buildJsonObject {
            put("p_match", matchId)
            if (subjectUserId != null) put("p_subject", subjectUserId)
            put("p_path", path)
            put("p_kind", kind)
        })
    }

    /** Player: "the match is over" + the last picture of my screen. The players stop sharing; organizer / referee enter the score. */
    suspend fun requestResult(matchId: String, jpeg: ByteArray) {
        val path = "$matchId/${System.currentTimeMillis()}_p.jpg"
        client.storage.from("match-evidence").upload(path, jpeg)
        client.postgrest.rpc("match_result_request", buildJsonObject {
            put("p_match", matchId)
            put("p_path", path)
        })
    }

    /** Organizer / referee: the request was a mistake, the match goes on. */
    suspend fun resumeMatch(matchId: String) {
        client.postgrest.rpc("match_result_resume", buildJsonObject { put("p_match", matchId) })
    }

    suspend fun evidence(matchId: String): List<EvidenceItem> =
        client.postgrest.rpc("match_evidence_list", buildJsonObject { put("p_match", matchId) }).decodeAs<List<EvidenceItem>>()

    suspend fun tournamentEvidence(tournamentId: String): List<EvidenceItem> =
        client.postgrest.rpc("tournament_evidence", buildJsonObject { put("p_tournament", tournamentId) }).decodeAs<List<EvidenceItem>>()

    suspend fun evidenceBytes(path: String): ByteArray = client.storage.from("match-evidence").downloadAuthenticated(path)

    /** Owner / admin: stop a LIVE match (organizer can start it again, or the tournament can be cancelled). */
    suspend fun stopLive(matchId: String, reason: String?) {
        client.postgrest.rpc("staff_stop_live", buildJsonObject {
            put("p_match", matchId)
            if (!reason.isNullOrBlank()) put("p_reason", reason.trim())
        })
    }
}
