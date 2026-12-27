package com.egerony.app.data.model

data class LiveLeague(val id: String, val name: String)

enum class MatchState { LIVE, FINISHED, SCHEDULED, POSTPONED }

data class MatchEvent(
    val minute: String,
    val type: String, // goal | yellow | red
    val team: String?, // home | away
    val player: String?
)

data class LiveMatch(
    val id: String,
    val leagueId: String,
    val leagueName: String,
    val homeName: String,
    val awayName: String,
    val homeLogo: String?,
    val awayLogo: String?,
    val homeScore: Int,
    val awayScore: Int,
    val state: MatchState,
    val clock: String,
    val statusText: String,
    val kickoff: String,
    val events: List<MatchEvent>
)

/** One short-lived snapshot from the free source. Never stored in our database. */
data class LiveSnapshot(
    val leagues: List<LiveLeague>,
    val matches: List<LiveMatch>,
    val failedLeagues: List<String>
)

// ---- match details (summary, lineups, stats) ----

data class MatchHeader(
    val leagueName: String,
    val homeName: String,
    val awayName: String,
    val homeLogo: String?,
    val awayLogo: String?,
    val homeScore: Int,
    val awayScore: Int,
    val state: MatchState,
    val clock: String,
    val statusText: String,
    val kickoff: String,
    val venue: String?,
    val attendance: String?,
    val leagueId: String = "",
    val homeId: String = "",
    val awayId: String = ""
)

data class DetailEvent(
    val minute: String,
    val type: String, // goal | yellow | red | sub
    val team: String?, // home | away
    val player: String?,
    val assist: String?,
    val ownGoal: Boolean,
    val penalty: Boolean,
    val text: String
)

data class LineupPlayer(
    val name: String,
    val jersey: String,
    val position: String,
    val starter: Boolean,
    val subbedIn: Boolean,
    val subbedOut: Boolean,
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

data class Lineup(val formation: String?, val players: List<LineupPlayer>)

data class StatLine(val label: String, val home: String, val away: String)

data class MatchDetail(
    val header: MatchHeader,
    val events: List<DetailEvent>,
    val home: Lineup?,
    val away: Lineup?,
    val stats: List<StatLine>
)
