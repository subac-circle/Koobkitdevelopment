package com.egerony.app.core.nav

object Routes {
    const val SPLASH = "splash"

    // bottom tabs
    const val HOME = "home"
    const val TOURNAMENTS = "tournaments"
    const val LIVE = "live"
    const val NOTIFICATIONS = "notifications"
    const val PROFILE = "profile"

    // auth
    const val PRIVACY = "privacy"
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val SIGNUP = "signup"
    const val VERIFY_EMAIL = "verify_email"
    const val FORGOT_PASSWORD = "forgot_password"
    const val RESET_PASSWORD = "reset_password"

    // detail screens
    const val ARG_GAME_ID = "gameId"
    const val GAME = "game/{$ARG_GAME_ID}"
    fun game(gameId: String) = "game/$gameId"

    const val GAME_ACCOUNT = "account/{$ARG_GAME_ID}"
    fun account(gameId: String) = "account/$gameId"

    const val ARG_TOURNAMENT_ID = "tournamentId"
    const val TOURNAMENT_DETAIL = "tournament/{$ARG_TOURNAMENT_ID}"
    fun tournament(id: String) = "tournament/$id"

    const val SPORT_TEAMS = "sport/teams"
    const val SPORT_REGISTER = "sport/register"
    const val ARG_TEAM_ID = "teamId"
    const val SPORT_TEAM = "sport/team/{$ARG_TEAM_ID}"
    fun sportTeam(id: String) = "sport/team/$id"
    const val SPORT_MANAGE = "sport/team/{$ARG_TEAM_ID}/manage"
    fun sportManage(id: String) = "sport/team/$id/manage"
    const val TEAM_CHAT = "sport/team/{$ARG_TEAM_ID}/chat"
    fun teamChat(id: String) = "sport/team/$id/chat"

    const val LIVE_SPORTS = "live_sports"
    /** Menu > Live Sports > bell (top right): goal / kick-off / full-time alerts. They never show in the Alerts list. */
    const val LIVE_SPORTS_ALERTS = "live_sports/alerts"
    /** About > Waxa cusub: the full list of changes, own page with a back arrow. */
    const val WHATS_NEW = "about/whats_new"
    const val ARG_MATCH_ID = "matchId"
    const val LIVE_MATCH = "live_match/{$ARG_MATCH_ID}"
    /** Live tab: ONE tournament with several matches LIVE together (A vs B, C vs D...). */
    const val ARG_LIVE_TOURNAMENT_ID = "liveTournamentId"
    const val LIVE_TOURNAMENT = "live_tournament/{$ARG_LIVE_TOURNAMENT_ID}"
    fun liveTournament(id: String) = "live_tournament/$id"
    fun liveMatch(id: String) = "live_match/$id"
    const val ARG_NOTIFICATION_ID = "notificationId"
    const val NOTIFICATION_DETAIL = "notification/{$ARG_NOTIFICATION_ID}"
    fun notification(id: String) = "notification/$id"
    const val ARG_MATCH_KEY = "matchKey"
    const val SPORT_MATCH = "sport_match/{$ARG_MATCH_KEY}"
    /** "eng.1:401879268" -> "sport_match/eng.1_401879268" (no ':' in the route). */
    fun sportMatch(id: String) = "sport_match/" + id.replaceFirst(':', '_')
    const val MY_MATCHES = "matches"
    const val HISTORY = "history"
    const val REFEREE = "referee"
    /** SavedStateHandle key: the live match the referee just stopped (opens the result dialog). */
    const val KEY_FINISH_MATCH = "finish_match"
    const val CREATE_TOURNAMENT = "admin/create_tournament"
    const val ADMIN_TOURNAMENTS = "admin/tournaments"
    const val ADMIN_TOURNAMENT = "admin/tournament/{$ARG_TOURNAMENT_ID}"
    fun adminTournament(id: String) = "admin/tournament/$id"
    /** Any user: create / edit a tournament he organizes (migration 0049). */
    const val ORGANIZER_NEW = "organizer/new"
    const val ORGANIZER_EDIT = "organizer/edit/{$ARG_TOURNAMENT_ID}"
    fun organizerEdit(id: String) = "organizer/edit/$id"
    /** Z2: join a private tournament with its invite link / code. */
    const val ARG_CODE = "code"
    const val INVITE = "invite"
    const val LIVEKIT = "livekit"
    /** "Amniga Koobkit": LiveKit security + usage warnings (opened from the icon at the top right of LiveKit-kaaga). */
    const val LIVEKIT_SECURITY = "livekit/security"
    const val ARG_CREATOR_ID = "creatorId"
    /** Edit my profile (name, phone, game accounts, admin); the PROFILE tab itself is the TikTok-style page. */
    const val PROFILE_EDIT = "profile/edit"
    /** Following / Followers / Friends of a user; tab = following | followers | friends. */
    const val ARG_TAB = "tab"
    const val FOLLOWS = "follows/{$ARG_CREATOR_ID}/{$ARG_TAB}"
    fun follows(id: String, tab: String) = "follows/$id/$tab"
    /** Z8: a creator's profile (TikTok-style). */
    const val CREATOR = "creator/{$ARG_CREATOR_ID}"
    fun creator(id: String) = "creator/$id"
    const val INVITE_WITH_CODE = "invite/{$ARG_CODE}"
    fun invite(code: String) = "invite/$code"
    const val MY_TOURNAMENTS = "my_tournaments"
    const val ADMIN_USERS = "admin/users"
    const val ADMIN_TEAMS = "admin/teams"
    const val ADMIN_ORDERS = "admin/orders"
    const val ADMIN_PANEL = "admin/panel"
    const val PLUS = "plus"
    const val LEADERBOARD = "leaderboard"
    const val QUICK_MATCH = "quick_match"
    const val DISPUTES = "disputes"
    /** Finished tournament poster > details (goals, duration, times, prize, sponsor). */
    const val RESULT_DETAILS = "result/{$ARG_TOURNAMENT_ID}"
    fun resultDetails(id: String) = "result/$id"

    const val SETTINGS = "settings_screen"
    const val CHATS = "chats"
    const val NEW_CHAT = "chats/new"
    const val MESSAGE_REQUESTS = "chats/requests"
    const val NEW_CONTACT = "chats/new-contact"
    const val NEW_GROUP = "chats/new-group"
    const val ARG_CONV_ID = "convId"
    // (declared after ARG_CONV_ID: a const must exist before another const uses it)
    const val GROUP_INFO = "chat/{$ARG_CONV_ID}/group"
    fun groupInfo(convId: String) = "chat/$convId/group"
    /** A private (1-to-1) chat by conversation id. Team chats keep [TEAM_CHAT]. */
    const val CHAT = "chat/{$ARG_CONV_ID}"
    fun chat(convId: String) = "chat/$convId"
    const val STATUS_COMPOSE = "status/compose"
    const val ARG_USER_ID = "userId"
    const val STATUS_VIEW = "status/view/{$ARG_USER_ID}"
    fun statusView(userId: String) = "status/view/$userId"
    const val ABOUT = "about"
    const val CONTACT = "contact"
    const val REPORT_ISSUE = "report_issue"
    const val REPORT_INBOX = "report_inbox"

    const val ARG_KEY = "key"
    const val SOON = "soon/{$ARG_KEY}"
    fun soon(key: String) = "soon/$key"

    val bottomRoutes: List<String> = listOf(HOME, TOURNAMENTS, LIVE, CHATS, PROFILE)
    val authRoutes: List<String> = listOf(ONBOARDING, LOGIN, SIGNUP, VERIFY_EMAIL, FORGOT_PASSWORD, RESET_PASSWORD)
}
