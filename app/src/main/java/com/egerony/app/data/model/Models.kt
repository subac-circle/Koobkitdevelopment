package com.egerony.app.data.model

/** Games that have tournaments. Live Sports is a separate feature (no tournaments). */
enum class Game(
    val id: String,
    val title: String,
    val subtitle: String,
    val emoji: String
) {
    EFOOTBALL("efootball", "eFootball", "Tartamo & account", "\u26BD"),
    FC_MOBILE("fcmobile", "FC Mobile", "Tartamo & account", "\uD83C\uDFAE"),
    PUBG("pubg", "PUBG", "Tartamo & account", "\uD83C\uDFAF"),
    FREE_FIRE("freefire", "Free Fire", "Tartamo & account", "\uD83D\uDD25"),
    SPORT("sport", "Sports", "Koox diiwaan geli & tartamo", "\uD83C\uDFC6");

    /** Digital games need an in-game account before joining; Sports needs a registered team. */
    val needsAccount: Boolean get() = this != SPORT

    companion object {
        fun fromId(id: String?): Game? = entries.firstOrNull { it.id == id }
    }
}

data class GameAccount(
    val game: Game,
    val name: String,
    val phone: String?,
    val photoUrl: String?
)

enum class NotificationKind(val emoji: String, val isMatch: Boolean) {
    READY("\uD83D\uDD14", true),
    SCHEDULED("\uD83D\uDDD3", true),
    LIVE("\uD83D\uDD34", true),
    RESULT("\uD83C\uDFC6", true),
    RESCHEDULED("\uD83D\uDCC5", true),
    REMINDER("\u23F0", false),
    MATCH_REMINDER("\u23F0", true),
    FOOTBALL_START("\uD83D\uDFE2", true),
    GOAL("\u26BD", true),
    FULL_TIME("\uD83C\uDFC1", true),
    TOURNAMENT("\uD83C\uDFC6", false),
    TEAM("\uD83D\uDC65", false),
    CHAT("\uD83D\uDCAC", false),
    JOIN_ADMIN("\uD83D\uDC64", false),
    JOIN_REQUEST("\uD83D\uDE4B", false),
    TOURNAMENT_FULL("\uD83D\uDD14", false),
    BLOCKED("\u26D4", false),
    ACCOUNT("\uD83D\uDEE1", false);

    companion object {
        /** Maps the `kind` column of the notifications table. Unknown kinds show as a general message. */
        fun fromDb(kind: String): NotificationKind = when (kind) {
            "match_ready" -> READY
            "match_scheduled" -> SCHEDULED
            "match_rescheduled" -> RESCHEDULED
            "match_live" -> LIVE
            "match_result" -> RESULT
            "match_reminder" -> MATCH_REMINDER
            "football_start" -> FOOTBALL_START
            "football_goal" -> GOAL
            "football_result" -> FULL_TIME
            "tournament_reminder", "tournament_started", "tournament_finished",
            "tournament_joined", "tournament_cancelled" -> TOURNAMENT
            "team_added" -> TEAM
            "chat_message" -> CHAT
            "tournament_join_admin" -> JOIN_ADMIN
            "tournament_join_request" -> JOIN_REQUEST
            "tournament_request_accepted", "tournament_request_rejected" -> TOURNAMENT
            "tournament_full" -> TOURNAMENT_FULL
            "tournament_blocked" -> BLOCKED
            "account_banned", "account_unbanned" -> ACCOUNT
            else -> REMINDER
        }
    }
}

data class AppNotification(
    val id: String,
    val kind: NotificationKind,
    val sender: String,
    val title: String,
    val body: String,
    val timeAgo: String,
    val isRead: Boolean = false,
    val isArchived: Boolean = false,
    val matchId: String? = null,
    val tournamentId: String? = null,
    /** Football match key such as "uefa.champions:401915418" (football alerts only). */
    val ref: String? = null
) {
    /** Goal / kick-off / full-time alerts of Live Sports: they live in Menu > Live Sports > bell, not in Alerts. */
    val isLiveSports: Boolean
        get() = kind == NotificationKind.FOOTBALL_START || kind == NotificationKind.GOAL ||
            kind == NotificationKind.FULL_TIME || sender == "Live Sports"
}
