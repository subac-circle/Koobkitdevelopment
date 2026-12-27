package com.egerony.app.data.model

/** A match I play in (from the my_matches view). */
data class MyMatch(
    val id: String,
    val tournamentName: String,
    val game: Game,
    val round: Int,
    val status: String,
    val scheduledAt: String?,
    val homeName: String?,
    val awayName: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    val iWon: Boolean
)

/** A match assigned to me as referee (from the referee_matches view). */
data class RefereeMatch(
    val id: String,
    val tournamentName: String,
    val game: Game,
    val round: Int,
    val status: String,
    val scheduledAt: String?,
    val homeId: String?,
    val awayId: String?,
    val homeName: String?,
    val awayName: String?
)

/** A tournament match that is LIVE and whose player is sharing the screen (Live tab). */
data class LiveGameMatch(
    val id: String,
    val tournamentName: String,
    val game: Game,
    val round: Int,
    val homeName: String?,
    val awayName: String?,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    /** false = staff-only entry: LIVE but nobody shares yet. */
    val sharing: Boolean = true,
    val homePhoto: String? = null,
    val awayPhoto: String? = null,
    /** I run this match (organizer-referee / moderator / assigned referee). */
    val iAmReferee: Boolean = false,
    /** "home" / "away" when I play in it. */
    val mySide: String? = null,
    /** Which tournament the match belongs to (the Live tab groups matches by tournament). */
    val tournamentId: String = "",
    /** A Quick Match duel: the thumbnail shows no 0 - 0 score (results are entered by the players afterwards). */
    val isDuel: Boolean = false
)

/** The live score of one match (changed by the referee / owner during the match). */
data class LiveScore(val homeName: String?, val awayName: String?, val home: Int, val away: Int)

/** A finished match with everything the History / Dhammaaday poster shows (from the match_history view). */
data class FinishedMatch(
    val id: String,
    val tournamentName: String,
    val game: Game,
    val round: Int,
    val homeName: String?,
    val awayName: String?,
    val homePhoto: String?,
    val awayPhoto: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    val winnerName: String?,
    val startedAt: String?,
    val finishedAt: String?,
    val durationSeconds: Int?,
    /** I played in this match. */
    val isMine: Boolean,
    val iWon: Boolean
)
