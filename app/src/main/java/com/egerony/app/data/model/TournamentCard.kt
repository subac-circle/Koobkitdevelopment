package com.egerony.app.data.model

/** The numbers on a finished tournament's card (rpc `tournament_cards`): final A vs B, winner, time, viewers, follows... */
data class TournamentCard(
    val tournamentId: String,
    val homeName: String?,
    val homeUsername: String?,
    val homePhoto: String?,
    val awayName: String?,
    val awayUsername: String?,
    val awayPhoto: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    val winnerName: String?,
    val winnerPhoto: String?,
    /** How long the final lasted. */
    val durationMin: Int?,
    /** Different people who watched. */
    val viewersTotal: Int,
    /** Minutes watched by all viewers together. */
    val watchMinutes: Int,
    /** New followers of the organizer while the tournament ran. */
    val followsGained: Int,
    val joined: Int,
    /** The winner's prize in cents (0 = none). */
    val prizeCents: Int
) {
    val hasFinal: Boolean get() = homeName != null && awayName != null
}
