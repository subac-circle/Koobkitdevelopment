package com.egerony.app.feature.notifications

import com.egerony.app.core.nav.Routes
import com.egerony.app.data.model.AppNotification
import com.egerony.app.data.model.NotificationKind

/** Where a notification leads: the button label and the app route to open. */
data class NotificationTarget(val label: String, val route: String)

/** Titles written by start_tournament_now / the match-live trigger (migration 0020) for the players. */
private val MATCH_START_TITLES = setOf("Tartanka waa uu bilowday", "Ciyaarta waa LIVE hadda")

private val UUID_RE = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

/** null = a plain message with nothing to open. */
fun targetOf(n: AppNotification): NotificationTarget? = when {
    n.ref == "dispute" -> NotificationTarget("Fur cabashada", Routes.DISPUTES)
    n.ref == "duel" -> NotificationTarget("Fur Quick Match", Routes.QUICK_MATCH)
    n.ref == "requests" -> NotificationTarget("Fur codsiyada", Routes.MESSAGE_REQUESTS)
    n.kind == NotificationKind.TEAM && n.ref != null ->
        NotificationTarget("Fur kooxda", Routes.sportTeam(n.ref))
    // private chat: ref = "c:<conversation id>"; team chat: ref = team id
    n.kind == NotificationKind.CHAT && n.ref != null && n.ref.startsWith("c:") ->
        n.ref.removePrefix("c:").takeIf { UUID_RE.matches(it) }
            ?.let { NotificationTarget("Fur chat-ka", Routes.chat(it)) }
    n.kind == NotificationKind.CHAT && n.ref != null ->
        NotificationTarget("Fur chat-ka", Routes.teamChat(n.ref))
    n.ref != null && n.kind in setOf(
        NotificationKind.FOOTBALL_START, NotificationKind.GOAL, NotificationKind.FULL_TIME
    ) -> NotificationTarget("Fur ciyaarta", Routes.sportMatch(n.ref))
    n.kind == NotificationKind.LIVE && n.matchId != null ->
        NotificationTarget(
            // "match started" messages go to the players: the button is about sharing the screen
            if (n.title in MATCH_START_TITLES) "Wadaag shaashadda" else "Gal LIVE",
            Routes.liveMatch(n.matchId)
        )
    n.kind == NotificationKind.RESULT && n.matchId != null ->
        NotificationTarget("Fur taariikhda ciyaaraha", Routes.HISTORY)
    n.kind.isMatch && n.matchId != null ->
        NotificationTarget("Fur ciyaartayda", Routes.MY_MATCHES)
    n.tournamentId != null ->
        NotificationTarget("Fur tartanka", Routes.tournament(n.tournamentId))
    else -> null
}

/** Push taps carry "notification/<number>". Only that exact shape is accepted. */
fun notificationIdFromRoute(route: String?): String? =
    route?.takeIf { Regex("^notification/\\d+$").matches(it) }?.substringAfter('/')
