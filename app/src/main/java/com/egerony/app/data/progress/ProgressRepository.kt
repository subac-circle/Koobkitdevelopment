package com.egerony.app.data.progress

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Rating, rank tier, level, XP, streak and season of one player (rpc player_progress). The server computes all of it. */
@Serializable
data class PlayerProgress(
    @SerialName("user_id") val userId: String = "",
    val rating: Int = 1000,
    val tier: String = "Bronze",
    val matches: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    @SerialName("win_rate") val winRate: Int = 0,
    val streak: Int = 0,
    @SerialName("best_streak") val bestStreak: Int = 0,
    val xp: Int = 0,
    val level: Int = 1,
    @SerialName("level_title") val levelTitle: String = "Rookie",
    @SerialName("xp_level_start") val xpLevelStart: Int = 0,
    @SerialName("xp_next_level") val xpNextLevel: Int = 50,
    @SerialName("rank_position") val rankPosition: Int? = null,
    @SerialName("season_name") val seasonName: String = "",
    @SerialName("season_ends_at") val seasonEndsAt: String? = null,
    @SerialName("season_points") val seasonPoints: Int = 0,
    @SerialName("season_matches") val seasonMatches: Int = 0
) {
    val ranked: Boolean get() = matches > 0
    /** 0..1 inside the current level. */
    val levelFraction: Float
        get() = if (xpNextLevel <= xpLevelStart) 0f else ((xp - xpLevelStart).toFloat() / (xpNextLevel - xpLevelStart)).coerceIn(0f, 1f)
}

@Serializable
data class RatingChange(
    @SerialName("match_id") val matchId: String,
    @SerialName("tournament_name") val tournamentName: String? = null,
    @SerialName("opponent_name") val opponentName: String? = null,
    @SerialName("opponent_username") val opponentUsername: String? = null,
    val won: Boolean? = null,
    val delta: Int = 0,
    @SerialName("rating_after") val ratingAfter: Int? = null,
    @SerialName("my_score") val myScore: Int? = null,
    @SerialName("opp_score") val oppScore: Int? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class LeaderRow(
    val pos: Int,
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val value: Int = 0,
    val tier: String = "Bronze",
    val wins: Int = 0,
    val matches: Int = 0
)

fun tierEmoji(tier: String): String = when (tier) {
    "Champion" -> "\uD83C\uDFC6"
    "Elite" -> "\uD83D\uDC51"
    "Diamond" -> "\uD83D\uDC8E"
    "Platinum" -> "\uD83D\uDD37"
    "Gold" -> "\uD83E\uDD47"
    "Silver" -> "\uD83E\uDD48"
    else -> "\uD83E\uDD49"
}

class ProgressRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()

    /** userId null = me. */
    suspend fun progress(userId: String?): PlayerProgress =
        client.postgrest.rpc("player_progress", buildJsonObject { put("p_user", userId) }).decodeList<PlayerProgress>().firstOrNull() ?: PlayerProgress()

    suspend fun history(userId: String?, limit: Int = 8): List<RatingChange> =
        client.postgrest.rpc("rating_history", buildJsonObject {
            put("p_user", userId)
            put("p_limit", limit)
        }).decodeList<RatingChange>()

    /** scope: "all" (best ratings) or "season" (most rating gained this month). */
    suspend fun leaderboard(scope: String, limit: Int = 50): List<LeaderRow> =
        client.postgrest.rpc("leaderboard", buildJsonObject {
            put("p_scope", scope)
            put("p_limit", limit)
        }).decodeList<LeaderRow>()
}
