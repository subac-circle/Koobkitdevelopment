package com.egerony.app.data.tournament

import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.model.StandingRow
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.model.TournamentEntry
import com.egerony.app.data.model.TournamentStatus
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class TournamentDto(
    val id: String,
    val game: String,
    val name: String,
    val description: String? = null,
    val status: String = "open",
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("max_participants") val maxParticipants: Int? = null,
    @SerialName("participant_count") val participantCount: Int = 0,
    @SerialName("joined_by_me") val joinedByMe: Boolean = false,
    val format: String = "knockout",
    @SerialName("match_format") val matchFormat: String = "best_of_1",
    val platform: String = "android_mobile",
    val region: String = "open",
    val rules: String? = null,
    @SerialName("entry_type") val entryType: String = "free",
    @SerialName("entry_fee_cents") val entryFeeCents: Int = 0,
    val currency: String = "USD",
    @SerialName("prize_text") val prizeText: String? = null,
    @SerialName("sponsor_name") val sponsorName: String? = null,
    @SerialName("sponsor_details") val sponsorDetails: String? = null,
    @SerialName("organizer_id") val organizerId: String? = null,
    @SerialName("organizer_is_referee") val organizerIsReferee: Boolean = false,
    val visibility: String = "public",
    @SerialName("requires_approval") val requiresApproval: Boolean = false,
    @SerialName("my_request_status") val myRequestStatus: String? = null,
    @SerialName("pending_requests") val pendingRequests: Int = 0,
    @SerialName("rr_legs") val rrLegs: Int = 1,
    @SerialName("registration_closed") val registrationClosed: Boolean = false,
    @SerialName("organizer_name") val organizerName: String? = null,
    @SerialName("organizer_username") val organizerUsername: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("max_viewers") val maxViewers: Int? = null,
    @SerialName("run_mode") val runMode: String = "parallel",
    @SerialName("featured_until") val featuredUntil: String? = null
) {
    fun toDomain(): Tournament? {
        val g = Game.fromId(game) ?: return null
        return Tournament(
            id = id,
            game = g,
            name = name,
            description = description,
            status = TournamentStatus.from(status),
            startsAt = startsAt,
            maxParticipants = maxParticipants,
            participantCount = participantCount,
            joinedByMe = joinedByMe,
            format = format,
            matchFormat = matchFormat,
            platform = platform,
            region = region,
            rules = rules,
            entryType = entryType,
            entryFeeCents = entryFeeCents,
            currency = currency,
            prizeText = prizeText,
            sponsorName = sponsorName,
            sponsorDetails = sponsorDetails,
            organizerId = organizerId,
            organizerIsReferee = organizerIsReferee,
            visibility = visibility,
            requiresApproval = requiresApproval,
            myRequestStatus = myRequestStatus,
            pendingRequests = pendingRequests,
            rrLegs = rrLegs,
            registrationClosed = registrationClosed,
            organizerName = organizerName,
            organizerUsername = organizerUsername,
            createdAt = createdAt,
            maxViewers = maxViewers,
            runMode = runMode,
            featuredUntil = featuredUntil
        )
    }
}

@Serializable
private data class EntryDto(
    val id: String,
    val name: String,
    @SerialName("photo_url") val photoUrl: String? = null,
    val country: String? = null
)

@Serializable
private data class BracketDto(
    val id: String,
    val round: Int,
    @SerialName("match_index") val matchIndex: Int,
    val status: String = "pending",
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("home_participant_id") val homeId: String? = null,
    @SerialName("away_participant_id") val awayId: String? = null,
    @SerialName("winner_participant_id") val winnerId: String? = null,
    @SerialName("scheduled_at") val scheduledAt: String? = null,
    @SerialName("is_bye") val isBye: Boolean = false,
    @SerialName("referee_id") val refereeId: String? = null,
    val stage: String = "knockout",
    @SerialName("group_no") val groupNo: Int? = null
) {
    fun toDomain() = BracketMatch(
        id = id,
        round = round,
        matchIndex = matchIndex,
        status = status,
        homeName = homeName,
        awayName = awayName,
        homeScore = homeScore,
        awayScore = awayScore,
        homeWon = winnerId != null && winnerId == homeId,
        awayWon = winnerId != null && winnerId == awayId,
        scheduledAt = scheduledAt,
        isBye = isBye,
        refereeId = refereeId,
        stage = stage,
        groupNo = groupNo
    )
}

@Serializable
private data class StandingDto(
    @SerialName("group_no") val groupNo: Int? = null,
    val name: String = "?",
    val played: Int = 0, val won: Int = 0, val drawn: Int = 0, val lost: Int = 0,
    val gf: Int = 0, val ga: Int = 0, val gd: Int = 0, val points: Int = 0, val rank: Int = 0
) {
    fun toDomain() = StandingRow(groupNo, name, played, won, drawn, lost, gf, ga, gd, points, rank)
}

data class Moderator(val userId: String, val name: String)

@Serializable
private data class ModeratorDto(@SerialName("user_id") val userId: String, val name: String = "")

/** One person on a tournament: role is organizer / referee / player; [gameName] = his account name in that game. */
data class TournamentPerson(
    val userId: String,
    val role: String,
    val name: String,
    val username: String?,
    val avatarUrl: String?,
    val gameName: String?
)

@Serializable
private data class TournamentPersonDto(
    @SerialName("user_id") val userId: String,
    val role: String = "player",
    @SerialName("display_name") val displayName: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("in_game_name") val inGameName: String? = null
)

@Serializable
private data class TournamentCardDto(
    @SerialName("tournament_id") val tournamentId: String,
    @SerialName("home_name") val homeName: String? = null,
    @SerialName("home_username") val homeUsername: String? = null,
    @SerialName("home_photo") val homePhoto: String? = null,
    @SerialName("away_name") val awayName: String? = null,
    @SerialName("away_username") val awayUsername: String? = null,
    @SerialName("away_photo") val awayPhoto: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("winner_name") val winnerName: String? = null,
    @SerialName("winner_photo") val winnerPhoto: String? = null,
    @SerialName("duration_min") val durationMin: Int? = null,
    @SerialName("viewers_total") val viewersTotal: Int = 0,
    @SerialName("watch_minutes") val watchMinutes: Int = 0,
    @SerialName("follows_gained") val followsGained: Int = 0,
    val joined: Int = 0,
    @SerialName("prize_cents") val prizeCents: Int = 0
)

class TournamentRepository(
    private val clientProvider: () -> SupabaseClient,
    private val cache: OfflineCache
) {
    private val client: SupabaseClient get() = clientProvider()

    suspend fun list(game: Game?): List<Tournament> =
        cache.read<List<TournamentDto>>("tournaments:${game?.id ?: "all"}") {
            client.from("tournaments_overview")
                .select {
                    if (game != null) {
                        filter { eq("game", game.id) }
                    }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<TournamentDto>()
        }.mapNotNull { it.toDomain() }

    /** The tournaments I organize (created by me). Cached like the other lists. */
    suspend fun organized(): List<Tournament> =
        cache.read<List<TournamentDto>>("tournaments:mine") {
            val uid = client.auth.currentUserOrNull()?.id ?: error("Not authenticated")
            client.from("tournaments_overview")
                .select {
                    filter { eq("organizer_id", uid) }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<TournamentDto>()
        }.mapNotNull { it.toDomain() }

    /** Z8: the public tournaments one creator made (the "Videos" tab of his profile). */
    suspend fun byCreator(userId: String): List<Tournament> =
        cache.read<List<TournamentDto>>("tournaments:creator:$userId") {
            client.from("tournaments_overview")
                .select {
                    filter {
                        eq("organizer_id", userId)
                        eq("visibility", "public")
                    }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<TournamentDto>()
        }.mapNotNull { it.toDomain() }

    suspend fun get(id: String): Tournament =
        cache.read<TournamentDto>("tournament:$id") {
            client.from("tournaments_overview")
                .select { filter { eq("id", id) } }
                .decodeSingle<TournamentDto>()
        }.toDomain() ?: error("Unknown game")

    suspend fun entries(tournamentId: String): List<TournamentEntry> =
        cache.read<List<EntryDto>>("entries:$tournamentId") {
            client.from("tournament_entries")
                .select {
                    filter { eq("tournament_id", tournamentId) }
                    order("joined_at", Order.ASCENDING)
                }
                .decodeList<EntryDto>()
        }.map { TournamentEntry(it.id, it.name, it.photoUrl, it.country) }

    suspend fun bracket(tournamentId: String): List<BracketMatch> =
        cache.read<List<BracketDto>>("bracket:$tournamentId") {
            client.from("tournament_bracket")
                .select {
                    filter { eq("tournament_id", tournamentId) }
                    order("round", Order.ASCENDING)
                    order("match_index", Order.ASCENDING)
                }
                .decodeList<BracketDto>()
        }.map { it.toDomain() }

    suspend fun standings(tournamentId: String): List<StandingRow> =
        cache.read<List<StandingDto>>("standings:$tournamentId") {
            client.postgrest.rpc(
                "tournament_standings",
                buildJsonObject { put("p_tournament", tournamentId) }
            ).decodeList<StandingDto>()
        }.map { it.toDomain() }

    /** Organizer / referee: puts every READY match (next matchday) LIVE. Returns how many. */
    suspend fun organizerStartReady(tournamentId: String): Int =
        client.postgrest.rpc(
            "organizer_start_ready_matches",
            buildJsonObject { put("p_tournament", tournamentId) }
        ).decodeAs<Int>()

    /**
     * Referee / Owner: exactly 2 players joined -> builds the bracket and puts the match LIVE at once.
     * Returns the id of that match. Every rule is enforced in the database (start_tournament_now).
     */
    suspend fun startNow(tournamentId: String): String =
        client.postgrest.rpc(
            "start_tournament_now",
            buildJsonObject { put("p_tournament", tournamentId) }
        ).decodeAs<String>()

    /**
     * Organizer-referee (or staff): builds the knockout bracket and puts EVERY round-1 match LIVE at once
     * (4 players -> 2 live matches, 8 -> 4 ...). Returns how many matches went live.
     */
    suspend fun organizerStart(tournamentId: String): Int =
        client.postgrest.rpc(
            "organizer_start_tournament",
            buildJsonObject { put("p_tournament", tournamentId) }
        ).decodeAs<Int>()

    /** Owner / Referee: remove a participant of an OPEN tournament and block them from joining it again. */
    suspend fun blockParticipant(participantId: String) {
        client.postgrest.rpc(
            "block_tournament_participant",
            buildJsonObject { put("p_participant", participantId) }
        )
    }

    /** [teamId] is required for Sport tournaments, ignored otherwise. */
    suspend fun join(tournamentId: String, teamId: String?) {
        client.postgrest.rpc(
            "join_tournament",
            buildJsonObject {
                put("p_tournament", tournamentId)
                if (teamId != null) put("p_team", teamId)
            }
        )
    }

    suspend fun leave(tournamentId: String) {
        client.postgrest.rpc(
            "leave_tournament",
            buildJsonObject { put("p_tournament", tournamentId) }
        )
    }

    /** Owner only (enforced in the database). [max] = number of players, or teams for Sports. */
    suspend fun create(game: Game, name: String, max: Int, details: TournamentDetailsInput = TournamentDetailsInput()) {
        val viewers = details.parsedMaxViewers() // check the number BEFORE anything is created
        val id = client.postgrest.rpc(
            "admin_create_tournament",
            buildJsonObject {
                put("p_game", game.id)
                put("p_name", name)
                put("p_max", max)
                put("p_description", details.description)
                put("p_match_format", details.matchFormat)
                put("p_region", details.region)
                put("p_rules", details.rules)
                put("p_prize_text", details.prizeText)
                put("p_sponsor_name", details.sponsorName)
                put("p_sponsor_details", details.sponsorDetails)
                put("p_entry_type", "free")
            }
        ).decodeAs<String>()
        setRunMode(id, details.runMode)
        if (viewers != null) setMaxViewers(id, viewers)
    }

    /** Organizer, referees and players of ONE tournament (rpc `tournament_people`). Empty on error. */
    suspend fun people(tournamentId: String): List<TournamentPerson> =
        try {
            client.postgrest.rpc("tournament_people", buildJsonObject { put("p_tournament", tournamentId) })
                .decodeList<TournamentPersonDto>()
                .map { TournamentPerson(it.userId, it.role, it.displayName?.takeIf { n -> n.isNotBlank() } ?: it.username ?: "?", it.username, it.avatarUrl, it.inGameName) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    /** The numbers for the finished-tournament cards (A vs B, winner, viewers, watch time, follows, joined, prize). Empty on error. */
    suspend fun cards(ids: List<String>): Map<String, com.egerony.app.data.model.TournamentCard> {
        if (ids.isEmpty()) return emptyMap()
        return try {
            client.postgrest.rpc(
                "tournament_cards",
                buildJsonObject {
                    put("p_ids", kotlinx.serialization.json.JsonArray(ids.take(60).map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
            ).decodeList<TournamentCardDto>().associate { d ->
                d.tournamentId to com.egerony.app.data.model.TournamentCard(
                    d.tournamentId, d.homeName, d.homeUsername, d.homePhoto, d.awayName, d.awayUsername, d.awayPhoto,
                    d.homeScore, d.awayScore, d.winnerName, d.winnerPhoto, d.durationMin,
                    d.viewersTotal, d.watchMinutes, d.followsGained, d.joined, d.prizeCents
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Organizer / owner: choose the referee of ONE match that has not started (null = automatic). */
    suspend fun setMatchReferee(matchId: String, refereeId: String?) {
        client.postgrest.rpc(
            "organizer_set_match_referee",
            buildJsonObject {
                put("p_match", matchId)
                put("p_referee", refereeId)
            }
        )
    }

    /** Organizer / owner: how the matches go live: "sequential" (one at a time) or "parallel" (together). */
    suspend fun setRunMode(id: String, mode: String) {
        client.postgrest.rpc(
            "set_tournament_run_mode",
            buildJsonObject {
                put("p_id", id)
                put("p_mode", mode)
            }
        )
    }

    /** Organizer / owner: limit how many people may watch each live match (null = unlimited). Players and referees never count. */
    suspend fun setMaxViewers(id: String, max: Int?) {
        client.postgrest.rpc(
            "set_tournament_max_viewers",
            buildJsonObject {
                put("p_id", id)
                put("p_max", max)
            }
        )
    }

    /** Any signed-in user (limits are enforced in the database: migration 0049). Returns the new tournament id. */
    suspend fun organizerCreate(
        game: Game, name: String, max: Int, details: TournamentDetailsInput, iAmReferee: Boolean,
        isPrivate: Boolean = false, format: String = "knockout", legs: Int = 1, requiresApproval: Boolean = true
    ): String {
        val viewers = details.parsedMaxViewers() // check the number BEFORE anything is created
        val id = client.postgrest.rpc(
            "organizer_create_tournament",
            buildJsonObject {
                put("p_game", game.id)
                put("p_name", name)
                put("p_max", max)
                put("p_description", details.description)
                put("p_match_format", details.matchFormat)
                put("p_region", details.region)
                put("p_rules", details.rules)
                put("p_prize_text", details.prizeText)
                put("p_sponsor_name", details.sponsorName)
                put("p_sponsor_details", details.sponsorDetails)
                put("p_i_am_referee", iAmReferee)
                put("p_visibility", if (isPrivate) "private" else "public")
                put("p_format", format)
                put("p_legs", legs)
                put("p_requires_approval", requiresApproval)
            }
        ).decodeAs<String>()
        setRunMode(id, details.runMode)
        if (viewers != null) setMaxViewers(id, viewers)
        return id
    }

    /** Organizer of an OPEN tournament (or the owner). */
    suspend fun organizerUpdate(
        id: String, name: String, max: Int, details: TournamentDetailsInput, iAmReferee: Boolean
    ) {
        val viewers = details.parsedMaxViewers()
        client.postgrest.rpc(
            "organizer_update_tournament",
            buildJsonObject {
                put("p_id", id)
                put("p_name", name)
                put("p_max", max)
                put("p_description", details.description)
                put("p_match_format", details.matchFormat)
                put("p_region", details.region)
                put("p_rules", details.rules)
                put("p_prize_text", details.prizeText)
                put("p_sponsor_name", details.sponsorName)
                put("p_sponsor_details", details.sponsorDetails)
                put("p_i_am_referee", iAmReferee)
            }
        )
        setMaxViewers(id, viewers)
        setRunMode(id, details.runMode)
    }

    /** Organizer stops his own open / ongoing tournament. */
    suspend fun organizerCancel(id: String) {
        client.postgrest.rpc("organizer_cancel_tournament", buildJsonObject { put("p_id", id) })
    }

    // ----- Z2: requests, invite link, manage (migration 0051) -----

    /** Organizer: switch public/private. Returns the invite code when it became private, else null. */
    suspend fun setVisibility(id: String, makePrivate: Boolean): String? =
        client.postgrest.rpc(
            "organizer_set_visibility",
            buildJsonObject { put("p_id", id); put("p_visibility", if (makePrivate) "private" else "public") }
        ).decodeAs<kotlinx.serialization.json.JsonElement>().asTextOrNull()

    /** The referees (moderators) the organizer chose; they run matches like him. */
    suspend fun moderators(id: String): List<Moderator> =
        client.postgrest.rpc("organizer_moderators", buildJsonObject { put("p_tournament", id) })
            .decodeList<ModeratorDto>().map { Moderator(it.userId, it.name) }

    /** Adds a referee by @username (or e-mail / exact name). Returns his name. */
    suspend fun addModerator(id: String, query: String): String =
        client.postgrest.rpc(
            "organizer_add_moderator",
            buildJsonObject { put("p_tournament", id); put("p_query", query) }
        ).decodeAs<String>()

    suspend fun removeModerator(id: String, userId: String) {
        client.postgrest.rpc(
            "organizer_remove_moderator",
            buildJsonObject { put("p_tournament", id); put("p_user", userId) }
        )
    }

    suspend fun setRegistrationClosed(id: String, closed: Boolean) {
        client.postgrest.rpc(
            "organizer_set_registration",
            buildJsonObject { put("p_tournament", id); put("p_closed", closed) }
        )
    }

    suspend fun inviteCode(id: String): String? =
        client.postgrest.rpc("get_invite_code", buildJsonObject { put("p_id", id) })
            .decodeAs<kotlinx.serialization.json.JsonElement>().asTextOrNull()

    suspend fun previewInvite(code: String): InvitePreview? =
        client.postgrest.rpc("preview_invite", buildJsonObject { put("p_code", code) })
            .decodeList<InvitePreviewDto>().firstOrNull()?.toDomain()

    suspend fun joinByCode(code: String): String =
        client.postgrest.rpc("join_by_code", buildJsonObject { put("p_code", code) }).decodeAs<String>()

    /** 1 = first in line, null = not on the waitlist. */
    suspend fun waitlistPosition(tournamentId: String): Int? =
        try {
            client.postgrest.rpc("my_waitlist_position", buildJsonObject { put("p_tournament", tournamentId) }).decodeAsOrNull<Int>()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    suspend fun cancelRequest(tournamentId: String) {
        client.postgrest.rpc("cancel_join_request", buildJsonObject { put("p_tournament", tournamentId) })
    }

    suspend fun respondRequest(requestId: String, accept: Boolean) {
        client.postgrest.rpc(
            "respond_join_request",
            buildJsonObject { put("p_request", requestId); put("p_accept", accept) }
        )
    }

    suspend fun joinRequests(tournamentId: String): List<JoinRequest> =
        client.postgrest.rpc("organizer_join_requests", buildJsonObject { put("p_tournament", tournamentId) })
            .decodeList<JoinRequestDto>().map { JoinRequest(it.id, it.display, it.username, it.status) }

    suspend fun hideForMe(id: String) {
        client.postgrest.rpc("hide_tournament_for_me", buildJsonObject { put("p_id", id) })
    }

    suspend fun deleteForAll(id: String) {
        client.postgrest.rpc("organizer_delete_tournament", buildJsonObject { put("p_id", id) })
    }
}

data class InvitePreview(
    val id: String, val name: String, val game: String, val status: String,
    val participantCount: Int, val max: Int?, val organizer: String, val joined: Boolean
)

data class JoinRequest(val id: String, val display: String, val username: String?, val status: String)

@Serializable
private data class InvitePreviewDto(
    val id: String, val name: String, val game: String, val status: String,
    @SerialName("participant_count") val participantCount: Int = 0,
    @SerialName("max_participants") val max: Int? = null,
    val organizer: String = "",
    val joined: Boolean = false
) {
    fun toDomain() = InvitePreview(id, name, game, status, participantCount, max, organizer, joined)
}

@Serializable
private data class JoinRequestDto(
    val id: String, val display: String = "", val username: String? = null, val status: String = "pending"
)

/** A text answer of an RPC that may be null (JSON null -> null). */
private fun kotlinx.serialization.json.JsonElement.asTextOrNull(): String? =
    (this as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
