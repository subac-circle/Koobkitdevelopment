package com.egerony.app.core.nav

import androidx.lifecycle.repeatOnLifecycle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.data.model.Game
import com.egerony.app.feature.about.AboutScreen
import com.egerony.app.feature.about.ContactScreen
import com.egerony.app.feature.accounts.GameAccountScreen
import com.egerony.app.feature.chat.ChatHomeScreen
import com.egerony.app.feature.chat.StatusComposeScreen
import com.egerony.app.feature.chat.StatusViewerScreen
import com.egerony.app.feature.chat.GroupInfoScreen
import com.egerony.app.feature.chat.NewGroupScreen
import com.egerony.app.feature.admin.AdminTournamentScreen
import com.egerony.app.feature.admin.AdminTournamentsScreen
import com.egerony.app.feature.admin.AdminTeamsScreen
import com.egerony.app.feature.admin.AdminUsersScreen
import com.egerony.app.feature.admin.CreateTournamentScreen
import com.egerony.app.feature.invite.InviteScreen
import com.egerony.app.feature.organizer.OrganizerTournamentScreen
import com.egerony.app.feature.auth.AuthEvent
import com.egerony.app.core.ui.UpdatePrompt
import com.egerony.app.core.ui.OfflineBanner
import com.egerony.app.feature.auth.AuthState
import com.egerony.app.feature.auth.AuthViewModel
import com.egerony.app.feature.auth.ForgotPasswordScreen
import com.egerony.app.feature.auth.LoginScreen
import com.egerony.app.feature.auth.ResetPasswordScreen
import com.egerony.app.feature.auth.SignUpScreen
import com.egerony.app.feature.auth.VerifyEmailScreen
import com.egerony.app.feature.common.PlaceholderScreen
import com.egerony.app.feature.game.GameScreen
import com.egerony.app.feature.home.HomeScreen
import com.egerony.app.feature.live.LiveGamesScreen
import com.egerony.app.feature.live.LiveMatchScreen
import com.egerony.app.feature.livesports.LiveSportsScreen
import com.egerony.app.feature.livesports.MatchDetailScreen
import com.egerony.app.feature.matches.MyMatchesScreen
import com.egerony.app.feature.matches.RefereeScreen
import com.egerony.app.feature.notifications.NotificationDetailScreen
import com.egerony.app.feature.notifications.notificationIdFromRoute
import com.egerony.app.feature.notifications.NotificationsScreen
import com.egerony.app.feature.profile.ProfileScreen
import com.egerony.app.feature.settings.SettingsScreen
import com.egerony.app.feature.splash.SplashScreen
import com.egerony.app.feature.chat.ChatScreen
import com.egerony.app.feature.chat.NewChatScreen
import com.egerony.app.feature.sport.ManageTeamScreen
import com.egerony.app.feature.sport.MyTeamsScreen
import com.egerony.app.feature.sport.RegisterTeamScreen
import com.egerony.app.feature.sport.TeamLineupScreen
import com.egerony.app.feature.tournaments.TournamentDetailScreen
import com.egerony.app.feature.tournaments.TournamentsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Navigate and wipe the whole back stack (used for sign-in / sign-out transitions). */
private fun NavHostController.navigateClearing(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
fun KoobkitApp(authViewModel: AuthViewModel, pendingRoute: MutableStateFlow<String?>) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute != null && currentRoute in Routes.bottomRoutes

    val authState by authViewModel.authState.collectAsStateWithLifecycle()
    val authUi by authViewModel.ui.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val swipeOrder = listOf(Routes.HOME, Routes.TOURNAMENTS, Routes.LIVE, Routes.CHATS, Routes.PROFILE)
    val swipeThresholdPx = with(LocalDensity.current) { 110.dp.toPx() }
    val openMenu: () -> Unit = { scope.launch { drawerState.open() } }
    val closeMenu: () -> Unit = { scope.launch { drawerState.close() } }

    val appContext = androidx.compose.ui.platform.LocalContext.current
    val appContainer = androidx.compose.runtime.remember { (appContext.applicationContext as KoobkitApplication).container }

    // language + country: send what was chosen on this phone (sign-up / settings), or take the saved ones when nothing is waiting
    LaunchedEffect(authState is AuthState.SignedIn) {
        if (authState !is AuthState.SignedIn) return@LaunchedEffect
        try {
            val repo = appContainer.profileRepository
            if (com.egerony.app.core.i18n.LangState.dirty) {
                repo.setMyLocale(com.egerony.app.core.i18n.LangState.country, com.egerony.app.core.i18n.LangState.lang.code)
                com.egerony.app.core.i18n.LangState.markSynced()
            } else {
                val l = repo.myLocale()
                com.egerony.app.core.i18n.LangState.adopt(l.language, l.country)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
    }

    // heartbeat: tells the server this user is in the app now (about once a minute, only while the app is visible)
    val hbOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(authState is AuthState.SignedIn) {
        if (authState !is AuthState.SignedIn) return@LaunchedEffect
        hbOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                try { appContainer.profileRepository.heartbeat() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
                kotlinx.coroutines.delay(60_000L)
            }
        }
    }

    // Shake-to-Report: shaking the phone opens "Report an Issue" (not while watching / playing a LIVE match, not on login screens)
    val shakeContext = androidx.compose.ui.platform.LocalContext.current
    com.egerony.app.feature.report.ShakeToReport(enabled = authState is AuthState.SignedIn) {
        val r = navController.currentDestination?.route.orEmpty()
        if (com.egerony.app.feature.report.ShakePrefs.enabled(shakeContext) &&
            r != Routes.REPORT_ISSUE && !r.startsWith("live_match") && !r.startsWith("live_tournament") && r != Routes.SPLASH
        ) navController.navigate(Routes.REPORT_ISSUE) { launchSingleTop = true }
    }
    BackHandler(enabled = drawerState.isOpen) { closeMenu() }

    val context = LocalContext.current
    val container = remember { (context.applicationContext as KoobkitApplication).container }
    val tappedRoute by pendingRoute.collectAsStateWithLifecycle()
    val online by container.connectivity.isOnline.collectAsStateWithLifecycle()
    // red dot on the Home bell (Alerts) and on the Live Sports bell (goal / kick-off / full-time alerts)
    val allAlerts by container.notificationsStore.items.collectAsStateWithLifecycle()
    val alertsUnread = allAlerts.count { !it.isRead && !it.isArchived && !it.isLiveSports }
    val liveSportsUnread = allAlerts.count { !it.isRead && !it.isArchived && it.isLiveSports }

    // Internet is back: reload alerts and follows so they are fresh again.
    LaunchedEffect(online, authState) {
        if (online && authState is AuthState.SignedIn) {
            container.notificationsStore.refresh()
            container.followsStore.refresh()
            container.prefetch.run()
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* the user's choice is respected; alerts still appear inside the app */ }

    // After sign-in: ask for the notification permission (Android 13+) and register this phone.
    LaunchedEffect(authState) {
        if (authState is AuthState.SignedOut) {
            container.notificationsStore.stop()
            container.followsStore.stop()
        }
        if (authState is AuthState.SignedIn) {
            container.notificationsStore.start()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            try {
                container.pushManager.register()
            } catch (_: Exception) {
                // push is optional; the app works without it
            }
        }
    }

    // The user tapped a push notification: open Alerts, then that exact message
    // (its "open match / tournament" button is inside). Back returns to the Alerts list.
    LaunchedEffect(tappedRoute, authState) {
        val current = navController.currentDestination?.route
        if (tappedRoute != null && authState is AuthState.SignedIn &&
            current != null && current != Routes.SPLASH
        ) {
            val inviteCode = tappedRoute?.takeIf { Regex("^invite/[A-Za-z0-9]{8}$").matches(it) }?.substringAfter('/')
            if (inviteCode != null) {
                // a shared invite link (egerony://t/CODE)
                navController.navigate(Routes.invite(inviteCode))
            } else {
                val notificationId = notificationIdFromRoute(tappedRoute)
                val isLiveSports = notificationId?.let { container.notificationsStore.get(it)?.isLiveSports } == true
                navController.navigateToTab(if (isLiveSports) Routes.LIVE_SPORTS_ALERTS else Routes.NOTIFICATIONS)
                if (notificationId != null) {
                    navController.navigate(Routes.notification(notificationId))
                }
            }
            pendingRoute.value = null
        }
    }

    // An invite link tapped inside the app (chat message): open the tournament and join at once.
    LaunchedEffect(Unit) {
        InviteLinkBus.code.collect { code ->
            if (code != null) {
                InviteLinkBus.code.value = null
                navController.navigate(Routes.invite(code))
            }
        }
    }

    // Global auth gate: react to sign-in / sign-out / password-recovery at any time.
    LaunchedEffect(authState) {
        val route = navController.currentDestination?.route ?: return@LaunchedEffect
        if (route == Routes.SPLASH) return@LaunchedEffect
        when (authState) {
            is AuthState.SignedIn ->
                if (route in Routes.authRoutes) navController.navigateClearing(Routes.HOME)
            is AuthState.SignedOut ->
                if (route !in Routes.authRoutes) navController.navigateClearing(Routes.LOGIN)
            is AuthState.PasswordRecovery ->
                if (route != Routes.RESET_PASSWORD) navController.navigateClearing(Routes.RESET_PASSWORD)
            is AuthState.Loading -> Unit
        }
    }

    // Goal messages for a player of a LIVE match: banner on top (inside Koobkit), a toast when Koobkit is not in front.
    var goalBannerText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) container.goalWatcher.start()
    }
    LaunchedEffect(Unit) {
        container.goalWatcher.messages.collect { text ->
            goalBannerText = text
            if (!container.callManager.appInForeground) {
                // over the game the player is in; a Toast when "Display over other apps" was not allowed
                if (!com.egerony.app.feature.live.GoalOverlay.show(context, text)) {
                    android.widget.Toast.makeText(context.applicationContext, text, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            kotlinx.coroutines.delay(com.egerony.app.feature.live.GOAL_BANNER_TOTAL_MS)
            if (goalBannerText == text) goalBannerText = null
        }
    }

    LaunchedEffect(Unit) {
        authViewModel.events.collect { event ->
            when (event) {
                is AuthEvent.GoToVerifyEmail ->
                    // If email confirmation is disabled the user is already signed in.
                    if (authViewModel.authState.value !is AuthState.SignedIn) {
                        navController.navigate(Routes.VERIFY_EMAIL)
                    }
            }
        }
    }

    // "Version cusub ayaa diyaar ah" (GitHub release newer than the installed app)
    UpdatePrompt(container.updateChecker, signedIn = authState is AuthState.SignedIn)

    // header of the Menu: my profile + my record (real data), refreshed each time the Menu opens
    var drawerUser by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.egerony.app.core.nav.DrawerUser()) }
    LaunchedEffect(drawerState.currentValue, authState) {
        if (authState !is AuthState.SignedIn || drawerState.currentValue != androidx.compose.material3.DrawerValue.Open) return@LaunchedEffect
        try {
            val p = container.profileRepository.getMyProfile()
            drawerUser = drawerUser.copy(
                name = p.displayName, username = p.username, koobId = p.koobId, avatarUrl = p.avatarUrl,
                isOwner = p.role == com.egerony.app.data.profile.AppRole.OWNER
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        try {
            val mine = container.matchRepository.matchHistory().filter { it.isMine }
            val wins = mine.count { it.iWon }
            val losses = mine.count { !it.iWon && it.winnerName != null }
            drawerUser = drawerUser.copy(
                played = mine.size, wins = wins,
                winRate = if (wins + losses == 0) 0 else wins * 100 / (wins + losses)
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentRoute == Routes.HOME || drawerState.isOpen,
        drawerContent = {
            AppDrawer(
                user = drawerUser,
                onEditProfile = {
                    closeMenu()
                    navController.navigate(Routes.PROFILE_EDIT)
                },
                onSignOut = {
                    closeMenu()
                    scope.launch {
                        try {
                            container.pushManager.unregister()
                        } catch (_: Exception) {
                            // best effort
                        }
                        authViewModel.signOut()
                    }
                },
                onSoon = { key ->
                    closeMenu()
                    navController.navigate(
                        when (key) {
                            "organize" -> Routes.ORGANIZER_NEW
                            "mytournaments" -> Routes.MY_TOURNAMENTS
                            "invite" -> Routes.INVITE
                            "plus" -> Routes.PLUS
                            "leaderboard" -> Routes.LEADERBOARD
                            "quickmatch" -> Routes.QUICK_MATCH
                            "disputes" -> Routes.DISPUTES
                            "livekit" -> Routes.LIVEKIT
                            "livesports" -> Routes.LIVE_SPORTS
                            "matches" -> Routes.MY_MATCHES
                            "history" -> Routes.HISTORY
                            "settings" -> Routes.SETTINGS
                            "chat" -> Routes.CHATS
                            "about" -> Routes.ABOUT
                            "contact" -> Routes.CONTACT
                            "report" -> Routes.REPORT_ISSUE
                            "adminpanel" -> Routes.ADMIN_PANEL
                            else -> Routes.soon(key)
                        }
                    )
                }
            )
        }
    ) {
        androidx.compose.foundation.layout.Box {
        Scaffold(
            containerColor = EgBackground,
            bottomBar = {
                Column {
                    if (!online && authState is AuthState.SignedIn) OfflineBanner()
                    if (showBottomBar) {
                        EgBottomBar(
                            currentRoute = currentRoute,
                            onSelect = { navController.navigateToTab(it) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.SPLASH,
                modifier = Modifier.padding(innerPadding).pointerInput(currentRoute) {
                    val idx = swipeOrder.indexOf(currentRoute)
                    if (idx < 0 || drawerState.isOpen) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var dx = 0f
                        var dy = 0f
                        do {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull() ?: break
                            val d = c.positionChange()
                            dx += d.x
                            dy += d.y
                        } while (e.changes.any { it.pressed })
                        if (abs(dx) > swipeThresholdPx && abs(dx) > 2 * abs(dy)) {
                            val target = if (dx < 0) idx + 1 else idx - 1
                            if (target in swipeOrder.indices) {
                                navController.navigateToTab(swipeOrder[target])
                            }
                        }
                    }
                }
            ) {
                composable(Routes.SPLASH) {
                    SplashScreen(
                        isReady = authState !is AuthState.Loading,
                        onFinished = {
                            val target = when (authState) {
                                is AuthState.SignedIn -> Routes.HOME
                                is AuthState.PasswordRecovery -> Routes.RESET_PASSWORD
                                else ->
                                    if (com.egerony.app.feature.onboarding.OnboardingState.isDone(context)) Routes.LOGIN
                                    else Routes.ONBOARDING
                            }
                            navController.navigate(target) {
                                popUpTo(Routes.SPLASH) { inclusive = true }
                            }
                        }
                    )
                }

                // ----- auth -----
                composable(Routes.ONBOARDING) {
                    com.egerony.app.feature.onboarding.OnboardingScreen(
                        onFinish = {
                            com.egerony.app.feature.onboarding.OnboardingState.markDone(context)
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                            }
                        }
                    )
                }
                composable(Routes.LOGIN) {
                    LoginScreen(
                        ui = authUi,
                        configured = authViewModel.isConfigured,
                        onLogin = authViewModel::signIn,
                        onResend = authViewModel::resendConfirmation,
                        onGoogle = authViewModel::signInWithGoogle,
                        onGoSignUp = {
                            authViewModel.clearMessages()
                            navController.navigate(Routes.SIGNUP)
                        },
                        onGoForgot = {
                            authViewModel.clearMessages()
                            navController.navigate(Routes.FORGOT_PASSWORD)
                        }
                    )
                }
                composable(Routes.SIGNUP) {
                    SignUpScreen(
                        ui = authUi,
                        configured = authViewModel.isConfigured,
                        onSignUp = authViewModel::signUp,
                        onGoLogin = {
                            authViewModel.clearMessages()
                            navController.popBackStack()
                        }
                    )
                }
                composable(Routes.VERIFY_EMAIL) {
                    VerifyEmailScreen(
                        ui = authUi,
                        onResend = authViewModel::resendConfirmation,
                        onGoLogin = {
                            authViewModel.clearMessages()
                            navController.navigateClearing(Routes.LOGIN)
                        }
                    )
                }
                composable(Routes.FORGOT_PASSWORD) {
                    ForgotPasswordScreen(
                        ui = authUi,
                        onSend = authViewModel::sendPasswordReset,
                        onGoLogin = {
                            authViewModel.clearMessages()
                            navController.popBackStack()
                        }
                    )
                }
                composable(Routes.RESET_PASSWORD) {
                    ResetPasswordScreen(
                        ui = authUi,
                        onSubmit = authViewModel::updatePassword,
                        onCancel = authViewModel::cancelRecovery
                    )
                }

                // ----- bottom tabs -----
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenGame = { navController.navigate(Routes.game(it.id)) },
                        onOpenLiveSports = { navController.navigate(Routes.LIVE_SPORTS) },
                        onOpenMenu = openMenu,
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenTournaments = { navController.navigateToTab(Routes.TOURNAMENTS) },
                        onOpenAlerts = { navController.navigate(Routes.NOTIFICATIONS) },
                        alertsUnread = alertsUnread,
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                        onOpenProfile = { navController.navigateToTab(Routes.PROFILE) },
                        onOpenCreator = { navController.navigate(Routes.creator(it)) },
                        onOpenQuickMatch = { navController.navigate(Routes.QUICK_MATCH) },
                        onCreateTournament = { navController.navigate(Routes.ORGANIZER_NEW) }
                    )
                }
                composable(Routes.TOURNAMENTS) {
                    TournamentsScreen(
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenMenu = openMenu,
                        onCreate = { navController.navigate(Routes.ORGANIZER_NEW) },
                        onEdit = { navController.navigate(Routes.organizerEdit(it)) }
                    )
                }
                composable(Routes.LIVE) {
                    LiveGamesScreen(
                        onOpenMenu = openMenu,
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                        onOpenTournament = { navController.navigate(Routes.liveTournament(it)) },
                        onOpenTournaments = { navController.navigateToTab(Routes.TOURNAMENTS) },
                        onOpenTournamentDetail = { navController.navigate(Routes.tournament(it)) },
                        onOpenLiveSports = { navController.navigate(Routes.LIVE_SPORTS) }
                    )
                }
                composable(
                    route = Routes.LIVE_TOURNAMENT,
                    arguments = listOf(navArgument(Routes.ARG_LIVE_TOURNAMENT_ID) { type = NavType.StringType })
                ) { entry ->
                    val tid = entry.arguments?.getString(Routes.ARG_LIVE_TOURNAMENT_ID).orEmpty()
                    com.egerony.app.feature.live.LiveTournamentScreen(
                        tournamentId = tid,
                        onBack = { navController.popBackStack() },
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) }
                    )
                }
                composable(Routes.NOTIFICATIONS) {
                    NotificationsScreen(
                        onBack = { navController.popBackStack() },
                        onOpen = { navController.navigate(Routes.notification(it)) }
                    )
                }
                composable(Routes.LIVE_SPORTS_ALERTS) {
                    NotificationsScreen(
                        liveSportsOnly = true,
                        onBack = { navController.popBackStack() },
                        onOpen = { navController.navigate(Routes.notification(it)) }
                    )
                }
                composable(Routes.WHATS_NEW) {
                    com.egerony.app.feature.about.WhatsNewScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    route = Routes.NOTIFICATION_DETAIL,
                    arguments = listOf(navArgument(Routes.ARG_NOTIFICATION_ID) { type = NavType.StringType })
                ) { entry ->
                    NotificationDetailScreen(
                        id = entry.arguments?.getString(Routes.ARG_NOTIFICATION_ID).orEmpty(),
                        onBack = { navController.popBackStack() },
                        onOpenTarget = { route -> navController.navigate(route) }
                    )
                }
                composable(Routes.PROFILE) {
                    com.egerony.app.feature.creator.MyProfileScreen(
                        onOpenMenu = openMenu,
                        onEdit = { navController.navigate(Routes.PROFILE_EDIT) },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenFollows = { id, tab -> navController.navigate(Routes.follows(id, tab)) },
                        onCreateTournament = { navController.navigate(Routes.ORGANIZER_NEW) },
                        onOpenLeaderboard = { navController.navigate(Routes.LEADERBOARD) }
                    )
                }
                composable(Routes.PROFILE_EDIT) {
                    ProfileScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAccount = { navController.navigate(Routes.account(it.id)) },
                        onCreateTournament = { navController.navigate(Routes.CREATE_TOURNAMENT) },
                        onManageTournaments = { navController.navigate(Routes.ADMIN_TOURNAMENTS) },
                        onManageUsers = { navController.navigate(Routes.ADMIN_USERS) },
                        onManageTeams = { navController.navigate(Routes.ADMIN_TEAMS) },
                        onManageOrders = { navController.navigate(Routes.ADMIN_ORDERS) },
                        onOpenReferee = { navController.navigate(Routes.REFEREE) }
                    )
                }
                composable(
                    Routes.FOLLOWS,
                    arguments = listOf(
                        navArgument(Routes.ARG_CREATOR_ID) { type = NavType.StringType },
                        navArgument(Routes.ARG_TAB) { type = NavType.StringType }
                    )
                ) {
                    com.egerony.app.feature.creator.FollowListScreen(
                        onBack = { navController.popBackStack() },
                        onOpenUser = { navController.navigate(Routes.creator(it)) }
                    )
                }

                // ----- details -----
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                        onAccountDeleted = {
                            scope.launch {
                                try {
                                    container.pushManager.unregister()
                                } catch (_: Exception) {
                                    // the account is gone anyway
                                }
                                authViewModel.signOut()
                            }
                        }
                    )
                }
                composable(Routes.PRIVACY) {
                    com.egerony.app.feature.about.PrivacyScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.CHATS) {
                    // Bottom tab "Chat": its own tabs at the top (Chats, Status, Calls, Settings)
                    ChatHomeScreen(
                        onBack = { navController.navigateToTab(Routes.HOME) },
                        onOpenChat = { row ->
                            // team chats keep their own screen (title + members from the team)
                            val team = row.teamId
                            navController.navigate(
                                if (row.kind == "team" && team != null) Routes.teamChat(team) else Routes.chat(row.convId)
                            )
                        },
                        onOpenConversation = { convId -> navController.navigate(Routes.chat(convId)) },
                        onNewChat = { navController.navigate(Routes.NEW_CHAT) },
                        onNewGroup = { navController.navigate(Routes.NEW_GROUP) },
                        onOpenAccount = { navController.navigate(Routes.PROFILE) { launchSingleTop = true } },
                        onOpenNotificationSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenContact = { navController.navigate(Routes.CONTACT) },
                        onOpenAbout = { navController.navigate(Routes.ABOUT) },
                        onOpenStatusCompose = { navController.navigate(Routes.STATUS_COMPOSE) },
                        onOpenStatus = { uid -> navController.navigate(Routes.statusView(uid)) },
                        onOpenRequests = { navController.navigate(Routes.MESSAGE_REQUESTS) }
                    )
                }
                composable(Routes.NEW_CONTACT) {
                    com.egerony.app.feature.chat.NewContactScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.MESSAGE_REQUESTS) {
                    com.egerony.app.feature.chat.MessageRequestsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenConversation = { convId ->
                            navController.navigate(Routes.chat(convId)) {
                                popUpTo(Routes.MESSAGE_REQUESTS) { inclusive = true }
                            }
                        }
                    )
                }
                composable(Routes.STATUS_COMPOSE) {
                    StatusComposeScreen(
                        onBack = { navController.popBackStack() },
                        onPosted = { navController.popBackStack() }
                    )
                }
                composable(
                    Routes.STATUS_VIEW,
                    arguments = listOf(navArgument(Routes.ARG_USER_ID) { type = NavType.StringType })
                ) { entry ->
                    StatusViewerScreen(
                        userId = entry.arguments?.getString(Routes.ARG_USER_ID).orEmpty(),
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.NEW_GROUP) {
                    NewGroupScreen(
                        onBack = { navController.popBackStack() },
                        onCreated = { convId ->
                            navController.navigate(Routes.chat(convId)) {
                                popUpTo(Routes.NEW_GROUP) { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    Routes.GROUP_INFO,
                    arguments = listOf(navArgument(Routes.ARG_CONV_ID) { type = NavType.StringType })
                ) { entry ->
                    GroupInfoScreen(
                        convId = entry.arguments?.getString(Routes.ARG_CONV_ID).orEmpty(),
                        onBack = { navController.popBackStack() },
                        onLeft = { navController.popBackStack(Routes.CHATS, false) }
                    )
                }
                composable(Routes.NEW_CHAT) {
                    NewChatScreen(
                        onNewGroup = { navController.navigate(Routes.NEW_GROUP) },
                        onNewContact = { navController.navigate(Routes.NEW_CONTACT) },
                        onNewStatus = { navController.navigate(Routes.STATUS_COMPOSE) },
                        onBack = { navController.popBackStack() },
                        onOpened = { convId ->
                            navController.navigate(Routes.chat(convId)) {
                                popUpTo(Routes.NEW_CHAT) { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    Routes.CHAT,
                    arguments = listOf(navArgument(Routes.ARG_CONV_ID) { type = NavType.StringType })
                ) { entry ->
                    ChatScreen(
                        convId = entry.arguments?.getString(Routes.ARG_CONV_ID).orEmpty(),
                        onBack = { navController.popBackStack() },
                        onOpenGroupInfo = { navController.navigate(Routes.groupInfo(it)) }
                    )
                }
                composable(Routes.ABOUT) {
                    AboutScreen(
                        onBack = { navController.popBackStack() },
                        onOpenWhatsNew = { navController.navigate(Routes.WHATS_NEW) }
                    )
                }
                composable(Routes.ADMIN_PANEL) {
                    com.egerony.app.feature.admin.AdminPanelScreen(
                        onBack = { navController.popBackStack() },
                        onOpenReferee = { navController.navigate(Routes.REFEREE) },
                        onCreateTournament = { navController.navigate(Routes.CREATE_TOURNAMENT) },
                        onManageTournaments = { navController.navigate(Routes.ADMIN_TOURNAMENTS) },
                        onManageUsers = { navController.navigate(Routes.ADMIN_USERS) },
                        onManageTeams = { navController.navigate(Routes.ADMIN_TEAMS) },
                        onManageOrders = { navController.navigate(Routes.ADMIN_ORDERS) }
                    )
                }
                composable(Routes.REPORT_ISSUE) {
                    com.egerony.app.feature.report.ReportIssueScreen(
                        onBack = { navController.popBackStack() },
                        onOpenInbox = { navController.navigate(Routes.REPORT_INBOX) }
                    )
                }
                composable(Routes.REPORT_INBOX) {
                    com.egerony.app.feature.report.ReportInboxScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.CONTACT) {
                    ContactScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.LIVE_SPORTS) {
                    LiveSportsScreen(
                        onOpenMenu = null,
                        onBack = { navController.popBackStack() },
                        onOpenMatch = { navController.navigate(Routes.sportMatch(it)) },
                        onOpenAlerts = { navController.navigate(Routes.LIVE_SPORTS_ALERTS) },
                        alertsUnread = liveSportsUnread
                    )
                }
                composable(
                    route = Routes.SPORT_MATCH,
                    arguments = listOf(navArgument(Routes.ARG_MATCH_KEY) { type = NavType.StringType })
                ) {
                    MatchDetailScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    route = Routes.GAME,
                    arguments = listOf(navArgument(Routes.ARG_GAME_ID) { type = NavType.StringType })
                ) { entry ->
                    val game = Game.fromId(entry.arguments?.getString(Routes.ARG_GAME_ID))
                    if (game != null) {
                        GameScreen(
                            game = game,
                            onBack = { navController.popBackStack() },
                            onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                            onOpenMyTeams = { navController.navigate(Routes.SPORT_TEAMS) },
                            onOpenAccount = { navController.navigate(Routes.account(it.id)) }
                        )
                    } else {
                        PlaceholderScreen(titleKey = "", onBack = { navController.popBackStack() })
                    }
                }
                composable(
                    route = Routes.GAME_ACCOUNT,
                    arguments = listOf(navArgument(Routes.ARG_GAME_ID) { type = NavType.StringType })
                ) {
                    GameAccountScreen(
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(
                    route = Routes.TOURNAMENT_DETAIL,
                    arguments = listOf(navArgument(Routes.ARG_TOURNAMENT_ID) { type = NavType.StringType })
                ) {
                    TournamentDetailScreen(
                        onBack = { navController.popBackStack() },
                        onRegisterTeam = { navController.navigate(Routes.SPORT_REGISTER) },
                        onCreateAccount = { navController.navigate(Routes.account(it.id)) },
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                        onOpenCreator = { navController.navigate(Routes.creator(it)) }
                    )
                }
                composable(
                    Routes.CREATOR,
                    arguments = listOf(navArgument(Routes.ARG_CREATOR_ID) { type = NavType.StringType })
                ) {
                    com.egerony.app.feature.creator.CreatorProfileScreen(
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenChat = { navController.navigate(Routes.chat(it)) },
                        onOpenFollows = { id, tab -> navController.navigate(Routes.follows(id, tab)) },
                        onOpenLeaderboard = { navController.navigate(Routes.LEADERBOARD) }
                    )
                }
                composable(Routes.SPORT_TEAMS) {
                    MyTeamsScreen(
                        onBack = { navController.popBackStack() },
                        onRegisterTeam = { navController.navigate(Routes.SPORT_REGISTER) },
                        onOpenTeam = { navController.navigate(Routes.sportTeam(it)) }
                    )
                }
                composable(
                    Routes.SPORT_TEAM,
                    arguments = listOf(navArgument(Routes.ARG_TEAM_ID) { type = NavType.StringType })
                ) { entry ->
                    TeamLineupScreen(
                        teamId = entry.arguments?.getString(Routes.ARG_TEAM_ID).orEmpty(),
                        onBack = { navController.popBackStack() },
                        onNewTeam = { navController.navigate(Routes.SPORT_REGISTER) },
                        onManage = {
                            navController.navigate(Routes.sportManage(entry.arguments?.getString(Routes.ARG_TEAM_ID).orEmpty()))
                        },
                        onOpenChat = {
                            navController.navigate(Routes.teamChat(entry.arguments?.getString(Routes.ARG_TEAM_ID).orEmpty()))
                        }
                    )
                }
                composable(
                    Routes.TEAM_CHAT,
                    arguments = listOf(navArgument(Routes.ARG_TEAM_ID) { type = NavType.StringType })
                ) { entry ->
                    ChatScreen(
                        teamId = entry.arguments?.getString(Routes.ARG_TEAM_ID).orEmpty(),
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    Routes.SPORT_MANAGE,
                    arguments = listOf(navArgument(Routes.ARG_TEAM_ID) { type = NavType.StringType })
                ) { entry ->
                    ManageTeamScreen(
                        teamId = entry.arguments?.getString(Routes.ARG_TEAM_ID).orEmpty(),
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Routes.SPORT_REGISTER) {
                    RegisterTeamScreen(
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(Routes.CREATE_TOURNAMENT) {
                    CreateTournamentScreen(
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(Routes.MY_TOURNAMENTS) {
                    com.egerony.app.feature.tournaments.MyTournamentsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onCreate = { navController.navigate(Routes.ORGANIZER_NEW) },
                        onEdit = { navController.navigate(Routes.organizerEdit(it)) }
                    )
                }
                composable(Routes.LIVEKIT) {
                    com.egerony.app.feature.livekit.LivekitScreen(
                        onBack = { navController.popBackStack() },
                        onOpenWarnings = { navController.navigate(Routes.LIVEKIT_SECURITY) }
                    )
                }
                composable(Routes.LIVEKIT_SECURITY) {
                    com.egerony.app.feature.livekit.LivekitSecurityScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.INVITE) {
                    InviteScreen(
                        initialCode = null,
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) }
                    )
                }
                composable(
                    route = Routes.INVITE_WITH_CODE,
                    arguments = listOf(navArgument(Routes.ARG_CODE) { type = NavType.StringType })
                ) { entry ->
                    InviteScreen(
                        initialCode = entry.arguments?.getString(Routes.ARG_CODE),
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) }
                    )
                }
                composable(Routes.ORGANIZER_NEW) {
                    com.egerony.app.feature.organizer.OrganizerWizardScreen(
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() },
                        onOpenLivekit = { navController.navigate(Routes.LIVEKIT) }
                    )
                }
                composable(
                    route = Routes.ORGANIZER_EDIT,
                    arguments = listOf(navArgument(Routes.ARG_TOURNAMENT_ID) { type = NavType.StringType })
                ) { entry ->
                    OrganizerTournamentScreen(
                        editId = entry.arguments?.getString(Routes.ARG_TOURNAMENT_ID),
                        onBack = { navController.popBackStack() },
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(Routes.MY_MATCHES) {
                    com.egerony.app.feature.matches.MatchesHubScreen(
                        startTab = 0,
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenLive = { navController.navigate(Routes.liveTournament(it)) },
                        onOpenProfile = { navController.navigate(Routes.creator(it)) },
                        onOpenResult = { navController.navigate(Routes.resultDetails(it)) }
                    )
                }
                // notifications about results ("history") open the same page on its Dhamaaday tab
                composable(Routes.HISTORY) {
                    com.egerony.app.feature.matches.MatchesHubScreen(
                        startTab = 0,
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) },
                        onOpenLive = { navController.navigate(Routes.liveTournament(it)) },
                        onOpenProfile = { navController.navigate(Routes.creator(it)) },
                        onOpenResult = { navController.navigate(Routes.resultDetails(it)) }
                    )
                }
                composable(Routes.REFEREE) { entry ->
                    // "Jooji & dhig natiijada" in LIVE leaves the match id here; the panel opens its result dialog.
                    val finishId by entry.savedStateHandle
                        .getStateFlow<String?>(Routes.KEY_FINISH_MATCH, null)
                        .collectAsStateWithLifecycle()
                    RefereeScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                        finishMatchId = finishId,
                        onFinishHandled = { entry.savedStateHandle[Routes.KEY_FINISH_MATCH] = null }
                    )
                }
                composable(
                    route = Routes.LIVE_MATCH,
                    arguments = listOf(navArgument(Routes.ARG_MATCH_ID) { type = NavType.StringType })
                ) { liveEntry ->
                    LiveMatchScreen(
                        onBack = { navController.popBackStack() },
                        onFinishMatch = {
                            val id = liveEntry.arguments?.getString(Routes.ARG_MATCH_ID)
                            navController.popBackStack()
                            if (navController.currentDestination?.route != Routes.REFEREE) {
                                navController.navigate(Routes.REFEREE) { launchSingleTop = true }
                            }
                            navController.currentBackStackEntry?.savedStateHandle?.set(Routes.KEY_FINISH_MATCH, id)
                        }
                    )
                }
                composable(Routes.ADMIN_TOURNAMENTS) {
                    AdminTournamentsScreen(
                        onBack = { navController.popBackStack() },
                        onOpen = { navController.navigate(Routes.adminTournament(it)) }
                    )
                }
                composable(
                    route = Routes.ADMIN_TOURNAMENT,
                    arguments = listOf(navArgument(Routes.ARG_TOURNAMENT_ID) { type = NavType.StringType })
                ) {
                    AdminTournamentScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.ADMIN_USERS) {
                    AdminUsersScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.QUICK_MATCH) {
                    com.egerony.app.feature.duel.DuelScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLive = { navController.navigate(Routes.liveMatch(it)) },
                        onOpenProfile = { navController.navigate(Routes.creator(it)) }
                    )
                }
                composable(
                    Routes.RESULT_DETAILS,
                    arguments = listOf(navArgument(Routes.ARG_TOURNAMENT_ID) { type = NavType.StringType })
                ) { entry ->
                    com.egerony.app.feature.posters.ResultDetailsScreen(
                        tournamentId = entry.arguments?.getString(Routes.ARG_TOURNAMENT_ID).orEmpty(),
                        onBack = { navController.popBackStack() },
                        onOpenTournament = { navController.navigate(Routes.tournament(it)) }
                    )
                }
                composable(Routes.DISPUTES) {
                    com.egerony.app.feature.dispute.DisputesScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.LEADERBOARD) {
                    com.egerony.app.feature.progress.LeaderboardScreen(
                        onBack = { navController.popBackStack() },
                        onOpenProfile = { navController.navigate(Routes.creator(it)) }
                    )
                }
                composable(Routes.PLUS) {
                    com.egerony.app.feature.plans.KoobkitPlusScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.ADMIN_ORDERS) {
                    com.egerony.app.feature.plans.AdminOrdersScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.ADMIN_TEAMS) {
                    AdminTeamsScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    route = Routes.SOON,
                    arguments = listOf(navArgument(Routes.ARG_KEY) { type = NavType.StringType })
                ) { entry ->
                    PlaceholderScreen(
                        titleKey = entry.arguments?.getString(Routes.ARG_KEY).orEmpty(),
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
        com.egerony.app.feature.live.GoalBanner(goalBannerText)
        }
    }
}
