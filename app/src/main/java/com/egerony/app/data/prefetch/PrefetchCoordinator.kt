package com.egerony.app.data.prefetch

import com.egerony.app.core.util.appExceptionHandler
import android.content.Context
import com.egerony.app.data.account.GameAccountRepository
import com.egerony.app.data.local.OfflineCache
import com.egerony.app.data.match.MatchRepository
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.profile.AppRole
import com.egerony.app.data.profile.ProfileRepository
import com.egerony.app.data.sport.SportRepository
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Warm cache (offline phase O2). While the phone is online it quietly reads the "core pack" through
 * the normal repositories; every repository read saves its answer in [OfflineCache], so those screens
 * also open without internet later. It never shows anything and every step may fail on its own.
 *
 * Runs at most once per [MIN_GAP_MS] per user (a run is only counted when the server really answered).
 */
class PrefetchCoordinator(
    context: Context,
    private val userId: () -> String?,
    private val cache: OfflineCache,
    private val profile: ProfileRepository,
    private val tournaments: TournamentRepository,
    private val matches: MatchRepository,
    private val accounts: GameAccountRepository,
    private val sport: SportRepository
) {
    private val prefs = context.getSharedPreferences("egerony_prefetch", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)
    private val running = AtomicBoolean(false)

    /** Call whenever the user is signed in and online (app start, internet back, after sign-in). */
    fun run(force: Boolean = false) {
        val uid = userId() ?: return
        val last = prefs.getLong(KEY_LAST + uid, 0L)
        if (!force && System.currentTimeMillis() - last < MIN_GAP_MS) return
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            try {
                doRun(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // a warm-up must never crash or bother the user
            } finally {
                running.set(false)
            }
        }
    }

    private suspend fun doRun(uid: String) {
        // 1) Profile first: it also tells us whether the server is really reachable.
        val before = cache.savedAt("profile") ?: 0L
        val me = step { profile.getMyProfile() }
        val reached = (cache.savedAt("profile") ?: 0L) > before
        if (!reached) return
        if (userId() != uid) return // signed out meanwhile

        // 2) Tournaments of every state (draft/open/ongoing/finished/cancelled): the list has no status filter.
        val all: List<Tournament> = step { tournaments.list(null) } ?: emptyList()
        for (g in Game.entries) step { tournaments.list(g) }
        step { tournaments.organized() }

        // 3) Details of the tournaments I joined + the newest ones.
        val chosen = (all.filter { it.joinedByMe } + all.take(RECENT_TOURNAMENTS))
            .distinctBy { it.id }
            .take(MAX_DETAILS)
        for (t in chosen) {
            if (userId() != uid) return
            step { tournaments.get(t.id) }
            step { tournaments.entries(t.id) }
            if (t.status != TournamentStatus.OPEN && t.status != TournamentStatus.DRAFT) {
                step { tournaments.bracket(t.id) }
            }
        }

        // 4) My matches, history, game accounts, teams.
        step { matches.myMatches() }
        step { matches.matchHistory() }
        step { accounts.myAccounts() }
        step { sport.myTeams() }
        step { sport.memberTeams() }
        if (me != null && (me.role == AppRole.REFEREE || me.role == AppRole.OWNER)) {
            step { matches.refereeMatches() }
        }

        prefs.edit().putLong(KEY_LAST + uid, System.currentTimeMillis()).apply()
    }

    /** One step: a failure is ignored (the next step still runs); cancellation is passed on. */
    private suspend fun <T> step(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val KEY_LAST = "last_run_"
        const val MIN_GAP_MS = 15 * 60 * 1000L
        const val RECENT_TOURNAMENTS = 12
        const val MAX_DETAILS = 25
    }
}
