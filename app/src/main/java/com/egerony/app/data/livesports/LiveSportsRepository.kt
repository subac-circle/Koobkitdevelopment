package com.egerony.app.data.livesports

import com.egerony.app.data.model.DetailEvent
import com.egerony.app.data.model.Lineup
import com.egerony.app.data.model.LineupPlayer
import com.egerony.app.data.model.LiveLeague
import com.egerony.app.data.model.LiveMatch
import com.egerony.app.data.model.LiveSnapshot
import com.egerony.app.data.model.MatchDetail
import com.egerony.app.data.model.MatchEvent
import com.egerony.app.data.model.MatchHeader
import com.egerony.app.data.model.MatchState
import com.egerony.app.data.model.StatLine
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class LeagueDto(val id: String, val name: String)

@Serializable
private data class EventDto(
    val minute: String = "",
    val type: String = "",
    val team: String? = null,
    val player: String? = null
)

@Serializable
private data class MatchDto(
    val id: String,
    val leagueId: String,
    val leagueName: String,
    val homeName: String,
    val awayName: String,
    val homeLogo: String? = null,
    val awayLogo: String? = null,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    val state: String = "scheduled",
    val clock: String = "",
    val statusText: String = "",
    val kickoff: String = "",
    val events: List<EventDto> = emptyList()
)

@Serializable
private data class SnapshotDto(
    val leagues: List<LeagueDto> = emptyList(),
    val matches: List<MatchDto> = emptyList(),
    val errors: List<String> = emptyList()
)

@Serializable
private data class HeaderDto(
    val leagueName: String = "",
    val homeName: String = "",
    val awayName: String = "",
    val homeLogo: String? = null,
    val awayLogo: String? = null,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    val state: String = "scheduled",
    val clock: String = "",
    val statusText: String = "",
    val kickoff: String = "",
    val venue: String? = null,
    val attendance: JsonElement? = null,
    val leagueId: String = "",
    val homeId: String = "",
    val awayId: String = ""
)

@Serializable
private data class DetailEventDto(
    val minute: String = "",
    val type: String = "",
    val team: String? = null,
    val player: String? = null,
    val assist: String? = null,
    val ownGoal: Boolean = false,
    val penalty: Boolean = false,
    val text: String = ""
)

@Serializable
private data class LineupPlayerDto(
    val name: String = "",
    val jersey: String = "",
    val position: String = "",
    val starter: Boolean = false,
    val subbedIn: Boolean = false,
    val subbedOut: Boolean = false,
    val shortName: String = "",
    val goals: Int = 0,
    val assists: Int = 0,
    val yellow: Int = 0,
    val red: Int = 0,
    val ownGoals: Int = 0,
    val subMinute: String = "",
    val subbedInFor: String? = null,
    val photo: String? = null
)

@Serializable
private data class LineupDto(val formation: String? = null, val players: List<LineupPlayerDto> = emptyList())

@Serializable
private data class LineupsDto(val home: LineupDto? = null, val away: LineupDto? = null)

@Serializable
private data class StatDto(val label: String = "", val home: String = "-", val away: String = "-")

@Serializable
private data class DetailDto(
    val match: HeaderDto = HeaderDto(),
    val events: List<DetailEventDto> = emptyList(),
    val lineups: LineupsDto = LineupsDto(),
    val stats: List<StatDto> = emptyList()
)

private fun stateOf(value: String) = when (value) {
    "live" -> MatchState.LIVE
    "finished" -> MatchState.FINISHED
    "postponed" -> MatchState.POSTPONED
    else -> MatchState.SCHEDULED
}

private fun LineupDto.toDomain() = Lineup(
    formation,
    players.map {
        LineupPlayer(
            it.name, it.jersey, it.position, it.starter, it.subbedIn, it.subbedOut,
            it.shortName, it.goals, it.assists, it.yellow, it.red, it.ownGoals,
            it.subMinute, it.subbedInFor, it.photo
        )
    }
)

/** Talks to the `live-scores` Edge Function. Nothing is saved in the database. */
class LiveSportsRepository(private val clientProvider: () -> SupabaseClient) {
    private val client: SupabaseClient get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun snapshot(league: String = "all"): LiveSnapshot {
        val response = client.functions.invoke(
            function = "live-scores",
            body = buildJsonObject { put("league", league) }
        )
        val dto = json.decodeFromString<SnapshotDto>(response.bodyAsText())
        return LiveSnapshot(
            leagues = dto.leagues.map { LiveLeague(it.id, it.name) },
            matches = dto.matches.map { m ->
                LiveMatch(
                    id = m.id,
                    leagueId = m.leagueId,
                    leagueName = m.leagueName,
                    homeName = m.homeName,
                    awayName = m.awayName,
                    homeLogo = m.homeLogo,
                    awayLogo = m.awayLogo,
                    homeScore = m.homeScore,
                    awayScore = m.awayScore,
                    state = stateOf(m.state),
                    clock = m.clock,
                    statusText = m.statusText,
                    kickoff = m.kickoff,
                    events = m.events.map { MatchEvent(it.minute, it.type, it.team, it.player) }
                )
            },
            failedLeagues = dto.errors
        )
    }

    /** Full details of one match. [matchId] looks like "eng.1:401879268". */
    suspend fun matchDetail(matchId: String): MatchDetail {
        val response = client.functions.invoke(
            function = "live-scores",
            body = buildJsonObject { put("matchId", matchId) }
        )
        val dto = json.decodeFromString<DetailDto>(response.bodyAsText())
        val m = dto.match
        return MatchDetail(
            header = MatchHeader(
                m.leagueName, m.homeName, m.awayName, m.homeLogo, m.awayLogo,
                m.homeScore, m.awayScore, stateOf(m.state), m.clock, m.statusText, m.kickoff,
                m.venue, (m.attendance as? JsonPrimitive)?.contentOrNull,
                leagueId = m.leagueId, homeId = m.homeId, awayId = m.awayId
            ),
            events = dto.events.map {
                DetailEvent(it.minute, it.type, it.team, it.player, it.assist, it.ownGoal, it.penalty, it.text)
            },
            home = dto.lineups.home?.toDomain(),
            away = dto.lineups.away?.toDomain(),
            stats = dto.stats.map { StatLine(it.label, it.home, it.away) }
        )
    }
}
