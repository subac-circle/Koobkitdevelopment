package com.egerony.app.data.live

import com.egerony.app.core.util.appExceptionHandler
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.LiveGameMatch
import com.egerony.app.data.model.LiveMatchInfo
import com.egerony.app.data.model.LiveScore
import com.egerony.app.data.model.LiveSourceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class LiveTokenInfo(val url: String, val token: String, val role: String)

/** The eFootball room code of one match: who wrote it, and the code. */
data class MatchRoom(val hostName: String, val roomCode: String, val iAmHost: Boolean)

@Serializable
private data class RoomDto(
    @SerialName("host_name") val hostName: String = "",
    @SerialName("room_code") val roomCode: String = "",
    @SerialName("i_am_host") val iAmHost: Boolean = false
)

@Serializable
private data class LiveInfoDto(
    @SerialName("live_mode") val liveMode: String? = null,
    @SerialName("can_broadcast") val canBroadcast: Boolean = false,
    @SerialName("can_assign") val canAssign: Boolean = false,
    @SerialName("camera_username") val cameraUsername: String? = null
)

@Serializable
private data class TokenDto(val url: String, val token: String, val role: String)

@Serializable
private data class LiveGameDto(
    val id: String,
    @SerialName("tournament_name") val tournamentName: String = "",
    val game: String,
    val round: Int = 1,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    val sharing: Boolean = true,
    @SerialName("home_photo") val homePhoto: String? = null,
    @SerialName("away_photo") val awayPhoto: String? = null,
    @SerialName("i_am_referee") val iAmReferee: Boolean = false,
    @SerialName("my_side") val mySide: String? = null,
    @SerialName("tournament_id") val tournamentId: String = "",
    @SerialName("is_duel") val isDuel: Boolean = false
)

@Serializable
private data class GoalDto(val home: Int = 0, val away: Int = 0)

@Serializable
private data class LiveTournamentIdDto(@SerialName("tournament_id") val tournamentId: String? = null)

@Serializable
private data class LiveMatchTournamentDto(
    val id: String = "",
    @SerialName("tournament_id") val tournamentId: String? = null
)

/** Asks the `livekit-token` Edge Function for a short-lived token for ONE live match. */
data class MyGoals(val matchId: String, val side: String, val home: Int, val away: Int)

class LiveRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    /** App-wide scope (this repository lives in AppContainer) for calls that must outlive a screen. */
    private val detachedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)

    suspend fun token(matchId: String): LiveTokenInfo = fetchToken("livekit-token", matchId)

    /** A viewer's app says "still watching" (every ~30 s): this is the real watch time on the finished card. Never throws. */
    suspend fun viewerPing(matchId: String) {
        try {
            client.postgrest.rpc("live_viewer_ping", buildJsonObject { put("p_match", matchId) })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // offline: this one tick is simply not counted
        }
    }

    /** Publish-only token for the camera person of a physical-sport match. */
    suspend fun cameraToken(matchId: String): LiveTokenInfo = fetchToken("livekit-camera-token", matchId)

    private suspend fun fetchToken(function: String, matchId: String): LiveTokenInfo {
        try {
            val response = client.functions.invoke(
                function = function,
                body = buildJsonObject { put("matchId", matchId) }
            )
            val dto = json.decodeFromString<TokenDto>(response.bodyAsText())
            return LiveTokenInfo(dto.url, dto.token, dto.role)
        } catch (e: RestException) {
            // The function answers with a status code; map it to messages the UI understands.
            throw IllegalStateException(
                when (e.statusCode) {
                    401 -> "not authenticated"
                    403 -> "not allowed"
                    404 -> "match not found"
                    409 -> "match not live"
                    429 -> "live full"
                    500 -> "livekit not configured"
                    else -> "live error ${e.statusCode}"
                }
            )
        }
    }

    /** The LIVE match of this tournament that I may see (null when none). Used by the tournament page. */
    suspend fun liveMatchIdForTournament(tournamentId: String): String? =
        client.from("live_matches")
            .select { filter { eq("tournament_id", tournamentId) } }
            .decodeList<LiveGameDto>()
            .firstOrNull()
            ?.id

    /** Ids of the tournaments that have a LIVE match right now (only the ones I may see). Empty on any error. */
    suspend fun liveTournamentIds(): Set<String> =
        try {
            client.from("live_matches")
                .select(columns = io.github.jan.supabase.postgrest.query.Columns.list("tournament_id"))
                .decodeList<LiveTournamentIdDto>()
                .mapNotNull { it.tournamentId }
                .toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptySet()
        }

    /**
     * How many VIEWERS are watching each of these LIVE matches right now (LiveKit room count, asked through the
     * `livekit-viewers` Edge Function). A match is missing from the map when the number is unknown.
     */
    suspend fun viewerCounts(matchIds: List<String>): Map<String, Int> {
        if (matchIds.isEmpty()) return emptyMap()
        return try {
            val response = client.functions.invoke(
                function = "livekit-viewers",
                body = buildJsonObject {
                    put("matchIds", kotlinx.serialization.json.JsonArray(matchIds.take(30).map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
            )
            val counts = json.parseToJsonElement(response.bodyAsText()).jsonObject["counts"]?.jsonObject ?: return emptyMap()
            buildMap {
                counts.forEach { (id, v) ->
                    val n = (v as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull
                    if (n != null) put(id, n)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Tournaments that have a match LIVE now -> viewers watching all their live matches together
     * (null = the number is unknown, but the tournament is live). Empty on any error.
     */
    suspend fun liveTournaments(): Map<String, Int?> =
        try {
            val rows = client.from("live_matches")
                .select(columns = io.github.jan.supabase.postgrest.query.Columns.list("id", "tournament_id"))
                .decodeList<LiveMatchTournamentDto>()
            val byTournament = rows.filter { it.tournamentId != null }.groupBy({ it.tournamentId!! }, { it.id })
            val counts = viewerCounts(rows.map { it.id })
            byTournament.mapValues { (_, ids) ->
                val known = ids.mapNotNull { counts[it] }
                if (known.isEmpty()) null else known.sum()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }

    /** Tournament matches that are LIVE and being screen-shared right now. */
    suspend fun liveGames(): List<LiveGameMatch> =
        client.from("live_matches")
            .select { order("started_at", Order.DESCENDING) }
            .decodeList<LiveGameDto>()
            .filter { !it.isDuel } // Quick Match duels have their own section (liveDuels)
            .mapNotNull { d ->
                Game.fromId(d.game)?.let {
                    LiveGameMatch(
                        d.id, d.tournamentName, it, d.round, d.homeName, d.awayName,
                        d.homeScore ?: 0, d.awayScore ?: 0, d.sharing,
                        d.homePhoto, d.awayPhoto, d.iAmReferee, d.mySide, d.tournamentId
                    )
                }
            }

    /** The LIVE matches I play in: (match id, my side "home"/"away", home goals, away goals). Feeds the goal messages. */
    suspend fun myLiveGoals(): List<MyGoals> =
        client.from("live_matches")
            .select { filter { neq("my_side", "") } }
            .decodeList<LiveGameDto>()
            .filter { it.mySide != null }
            .map { MyGoals(it.id, it.mySide!!, it.homeScore ?: 0, it.awayScore ?: 0) }

    /** Live score + names of one match (null when the match is not visible / not live). */
    suspend fun liveScore(matchId: String): LiveScore? =
        client.from("live_matches")
            .select { filter { eq("id", matchId) } }
            .decodeList<LiveGameDto>()
            .firstOrNull()
            ?.let { LiveScore(it.homeName, it.awayName, it.homeScore ?: 0, it.awayScore ?: 0) }

    /** Owner / referee: +1 or -1 goal for "home" or "away" during the match. */
    suspend fun addGoal(matchId: String, side: String, delta: Int) {
        client.postgrest.rpc(
            "add_match_goal",
            buildJsonObject {
                put("p_match", matchId)
                put("p_side", side)
                put("p_delta", delta)
            }
        )
    }

    /** The room code written for this match, or null when nobody has written one yet. */
    suspend fun matchRoom(matchId: String): MatchRoom? =
        client.postgrest.rpc("get_match_room", buildJsonObject { put("p_match", matchId) })
            .decodeList<RoomDto>()
            .firstOrNull()
            ?.let { MatchRoom(it.hostName, it.roomCode, it.iAmHost) }

    /** The first player who sends a code becomes the host; the other player gets a notification. */
    suspend fun setRoomCode(matchId: String, code: String) {
        client.postgrest.rpc(
            "set_match_room_code",
            buildJsonObject {
                put("p_match", matchId)
                put("p_code", code)
            }
        )
    }

    /** Player tells the server that screen sharing started / stopped. */
    suspend fun setSharing(matchId: String, sharing: Boolean) {
        client.postgrest.rpc(
            "set_match_sharing",
            buildJsonObject {
                put("p_match", matchId)
                put("p_sharing", sharing)
            }
        )
    }

    /** Server-side answer: live source mode and what I may do. null = migration 0024 not deployed (old behaviour). */
    suspend fun matchLiveInfo(matchId: String): LiveMatchInfo? = try {
        val result = client.postgrest.rpc("match_live_info", buildJsonObject { put("p_match", matchId) })
        json.decodeFromString<List<LiveInfoDto>>(result.data).firstOrNull()?.let { d ->
            LiveSourceMode.fromDb(d.liveMode)?.let {
                LiveMatchInfo(it, d.canBroadcast, d.canAssign, d.cameraUsername)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Owner / the match's referee names the camera person by username (blank = clear). */
    suspend fun assignCamera(matchId: String, username: String) {
        client.postgrest.rpc(
            "assign_match_camera",
            buildJsonObject {
                put("p_match", matchId)
                put("p_username", username)
            }
        )
    }

    /** Fire-and-forget "sharing off" that survives the screen being closed. */
    fun setSharingDetached(matchId: String, sharing: Boolean) {
        detachedScope.launch {
            try {
                setSharing(matchId, sharing)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // offline: the server clears it when the match ends
            }
        }
    }
}
