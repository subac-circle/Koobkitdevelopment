package com.egerony.app.data.model

enum class TournamentStatus {
    DRAFT, OPEN, ONGOING, FINISHED, CANCELLED;

    companion object {
        fun from(value: String?): TournamentStatus = when (value) {
            "draft" -> DRAFT
            "ongoing" -> ONGOING
            "finished" -> FINISHED
            "cancelled" -> CANCELLED
            else -> OPEN
        }
    }
}

data class Tournament(
    val id: String,
    val game: Game,
    val name: String,
    val description: String?,
    val status: TournamentStatus,
    val startsAt: String?,
    val maxParticipants: Int?,
    val participantCount: Int,
    val joinedByMe: Boolean,
    /** Facts shown on the card and the details screen (migration 0047). */
    val format: String = "knockout",
    val matchFormat: String = "best_of_1",
    val platform: String = "android_mobile",
    val region: String = "open",
    val rules: String? = null,
    val entryType: String = "free",
    val entryFeeCents: Int = 0,
    val currency: String = "USD",
    val prizeText: String? = null,
    val sponsorName: String? = null,
    val sponsorDetails: String? = null,
    /** Who created it (migration 0049) and whether that organizer also acts as referee. */
    val organizerId: String? = null,
    val organizerIsReferee: Boolean = false,
    /** Z2: "public" / "private" (private = only people with the invite link), join requests, my request, pending count (organizer). */
    val visibility: String = "public",
    val requiresApproval: Boolean = false,
    val myRequestStatus: String? = null,
    val pendingRequests: Int = 0,
    /** Z4: 1 or 2 legs for Round Robin formats. */
    val rrLegs: Int = 1,
    /** Z7: who made it (search + profile) and when (Top 4 tie-break). */
    val organizerName: String? = null,
    val organizerUsername: String? = null,
    val createdAt: String? = null,
    /** Z3: the organizer closed registration. */
    val registrationClosed: Boolean = false,
    /** 0.73.0: how many people may watch one match live (null = unlimited). Referees and players never count. */
    val maxViewers: Int? = null,
    /** 1.2.0: "parallel" = every ready match goes live together (one referee per match); "sequential" = one match at a time. */
    val runMode: String = "parallel",
    /** 1.5.0 backend (0070): while this is in the future the organizer paid to have it on top of Home. */
    val featuredUntil: String? = null
) {
    /** True while the paid "Soo bandhig" period has not ended. */
    fun isFeaturedNow(): Boolean = featuredUntil != null && try {
        java.time.OffsetDateTime.parse(featuredUntil).isAfter(java.time.OffsetDateTime.now())
    } catch (_: Exception) {
        false
    }

    val isPrivate: Boolean get() = visibility == "private"
    val isFree: Boolean get() = entryType == "free" || entryFeeCents <= 0
}

/** What the admin types besides the name and size when creating / editing a tournament. */
data class TournamentDetailsInput(
    val description: String = "",
    val matchFormat: String = "best_of_1",
    val region: String = "open",
    val rules: String = "",
    val prizeText: String = "",
    val sponsorName: String = "",
    val sponsorDetails: String = "",
    /** 0.73.0: live viewer limit typed by the organizer. Blank = unlimited, else a whole number from 2. */
    val maxViewers: String = "",
    /** 1.2.0: "sequential" (one match at a time, 1 referee) or "parallel" (all together, one referee each). */
    val runMode: String = "sequential"
) {
    /** null = unlimited. Throws "invalid viewers" when the text is not a whole number from 2 up. */
    fun parsedMaxViewers(): Int? {
        val t = maxViewers.trim()
        if (t.isEmpty()) return null
        val n = t.toIntOrNull() ?: throw IllegalStateException("invalid viewers")
        if (n < 2 || n > 100000) throw IllegalStateException("invalid viewers")
        return n
    }
}

data class TournamentEntry(val id: String, val name: String, val photoUrl: String?, val country: String? = null)

data class BracketMatch(
    val id: String,
    val round: Int,
    val matchIndex: Int,
    val status: String,
    val homeName: String?,
    val awayName: String?,
    val homeScore: Int?,
    val awayScore: Int?,
    val homeWon: Boolean,
    val awayWon: Boolean,
    val scheduledAt: String? = null,
    val isBye: Boolean = false,
    val refereeId: String? = null,
    /** Z4: 'league' / 'group' / 'knockout' and the group number (groups only). */
    val stage: String = "knockout",
    val groupNo: Int? = null
)

data class StandingRow(
    val groupNo: Int?,
    val name: String,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val gf: Int,
    val ga: Int,
    val gd: Int,
    val points: Int,
    val rank: Int
)


/**
 * Referees a tournament needs: sequential = 1 (one match at a time); parallel = one per match that goes live together,
 * and the first round has the most matches (players / 2).
 */
fun refereesNeeded(runMode: String, players: Int?): Int {
    if (runMode != "parallel") return 1
    val p = players ?: return 1
    return maxOf(1, p / 2)
}
