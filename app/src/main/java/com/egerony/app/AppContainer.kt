package com.egerony.app

import com.egerony.app.core.config.AppConfig
import com.egerony.app.core.util.NotConfiguredException
import com.egerony.app.data.account.GameAccountRepository
import com.egerony.app.data.admin.AdminRepository
import com.egerony.app.data.auth.AuthRepository
import com.egerony.app.data.call.CallManager
import com.egerony.app.data.call.CallRepository
import com.egerony.app.data.status.StatusRepository
import com.egerony.app.data.update.UpdateChecker
import com.egerony.app.data.call.GroupCallManager
import com.egerony.app.data.call.GroupCallRepository
import com.egerony.app.data.live.LiveController
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.livesports.LiveSportsRepository
import com.egerony.app.data.match.MatchRepository
import com.egerony.app.data.follow.FollowsStore
import com.egerony.app.data.notification.NotificationPrefsRepository
import com.egerony.app.data.notification.NotificationsStore
import com.egerony.app.data.media.MediaRepository
import com.egerony.app.data.profile.ProfileRepository
import com.egerony.app.data.push.PushManager
import com.egerony.app.data.remote.createKoobkitSupabaseClient
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.sport.SportRepository
import com.egerony.app.data.tournament.TournamentRepository
import com.egerony.app.data.local.ConnectivityMonitor
import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.local.SessionMemory
import com.egerony.app.data.prefetch.PrefetchCoordinator
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth

/** Manual dependency container (lighter than Hilt/Koin for Termux builds). */
class AppContainer(private val appContext: android.content.Context) {
    val isConfigured: Boolean = AppConfig.isSupabaseConfigured

    private val supabase: SupabaseClient? by lazy {
        if (isConfigured) createKoobkitSupabaseClient() else null
    }

    /** Repositories throw NotConfiguredException instead of returning null. */
    private fun requireClient(): SupabaseClient = supabase ?: throw NotConfiguredException()

    val sessionMemory: SessionMemory by lazy { SessionMemory(appContext) }

    /** The signed-in user's id; also known while offline (from the saved session). */
    val currentUserId: () -> String? = {
        (if (isConfigured) supabase?.auth?.currentUserOrNull()?.id else null) ?: sessionMemory.userId
    }
    val offlineCache: OfflineCache by lazy { OfflineCache(appContext, currentUserId) }
    val connectivity: ConnectivityMonitor by lazy { ConnectivityMonitor(appContext) }

    val authRepository: AuthRepository? by lazy {
        supabase?.let { AuthRepository(it, sessionMemory, offlineCache) }
    }

    val profileRepository: ProfileRepository by lazy { ProfileRepository({ requireClient() }, currentUserId, offlineCache) }
    val mediaRepository: MediaRepository by lazy { MediaRepository { requireClient() } }
    val gameAccountRepository: GameAccountRepository by lazy {
        GameAccountRepository({ requireClient() }, mediaRepository, currentUserId, offlineCache)
    }
    val progressRepository: com.egerony.app.data.progress.ProgressRepository by lazy {
        com.egerony.app.data.progress.ProgressRepository { requireClient() }
    }
    val statsRepository: com.egerony.app.data.stats.StatsRepository by lazy {
        com.egerony.app.data.stats.StatsRepository { requireClient() }
    }
    val disputeRepository: com.egerony.app.data.dispute.DisputeRepository by lazy {
        com.egerony.app.data.dispute.DisputeRepository { requireClient() }
    }
    val duelRepository: com.egerony.app.data.duel.DuelRepository by lazy {
        com.egerony.app.data.duel.DuelRepository { requireClient() }
    }
    val plansRepository: com.egerony.app.data.plans.PlansRepository by lazy {
        com.egerony.app.data.plans.PlansRepository { requireClient() }
    }
    val tournamentRepository: TournamentRepository by lazy { TournamentRepository({ requireClient() }, offlineCache) }
    val sportRepository: SportRepository by lazy { SportRepository({ requireClient() }, currentUserId, offlineCache) }
    val creatorRepository: com.egerony.app.data.creator.CreatorRepository by lazy {
        com.egerony.app.data.creator.CreatorRepository { requireClient() }
    }
    val chatRepository: ChatRepository by lazy { ChatRepository({ requireClient() }, offlineCache, appContext.cacheDir) }
    /** Offline O2: warms the cache while online (see PrefetchCoordinator). */
    val prefetch: PrefetchCoordinator by lazy {
        PrefetchCoordinator(
            appContext, currentUserId, offlineCache,
            profileRepository, tournamentRepository, matchRepository, gameAccountRepository, sportRepository
        )
    }
    val adminRepository: AdminRepository by lazy { AdminRepository { requireClient() } }
    val matchRepository: MatchRepository by lazy { MatchRepository({ requireClient() }, offlineCache) }
    /** Alerts: the `notifications` table + Realtime. Started after sign-in, stopped on sign-out. */
    val notificationsStore: NotificationsStore by lazy { NotificationsStore({ requireClient() }, currentUserId, offlineCache) }
    val followsStore: FollowsStore by lazy { FollowsStore({ requireClient() }, offlineCache) }
    val notificationPrefsRepository: NotificationPrefsRepository by lazy {
        NotificationPrefsRepository({ requireClient() }, currentUserId, offlineCache)
    }

    val pushManager: PushManager by lazy { PushManager(appContext) { requireClient() } }

    val reportRepository: com.egerony.app.data.report.ReportRepository by lazy {
        com.egerony.app.data.report.ReportRepository({ requireClient() }, currentUserId)
    }
    val liveRepository: LiveRepository by lazy { LiveRepository { requireClient() } }
    /** Goal messages for the player of a LIVE match (banner on top, see KoobkitApp). */
    val goalWatcher: com.egerony.app.data.live.GoalWatcher by lazy {
        com.egerony.app.data.live.GoalWatcher(liveRepository) { currentUserId() != null }
    }
    val livekitRepository: com.egerony.app.data.livekit.LivekitRepository by lazy {
        com.egerony.app.data.livekit.LivekitRepository { requireClient() }
    }

    /** One LiveKit room for the whole app, so screen sharing survives navigation. */
    val liveController: LiveController by lazy { LiveController(appContext) }

    val liveSportsRepository: LiveSportsRepository by lazy { LiveSportsRepository { requireClient() } }

    /** Voice / video calls between two people (migration 0038). */
    val callRepository: CallRepository by lazy { CallRepository { requireClient() } }
    val updateChecker: UpdateChecker by lazy { UpdateChecker(appContext) }
    val statusRepository: StatusRepository by lazy { StatusRepository({ requireClient() }, appContext.cacheDir, currentUserId) }

    /** The one call this phone can have; lives here so a push message can ring it while the app is closed. */
    val callManager: CallManager by lazy {
        CallManager(appContext, callRepository).also { it.busyElsewhere = { groupCallManager.isActive } }
    }

    /** Group voice calls (migration 0043): the call of a group, everybody in the group can join. */
    val groupCallRepository: GroupCallRepository by lazy { GroupCallRepository { requireClient() } }
    val groupCallManager: GroupCallManager by lazy {
        GroupCallManager(appContext, groupCallRepository, chatRepository, sportRepository).also {
            it.busyElsewhere = { callManager.ui.value.phase != com.egerony.app.data.call.CallPhase.IDLE }
        }
    }
}
