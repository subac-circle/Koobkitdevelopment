package com.egerony.app.data.live

import com.egerony.app.core.util.appExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Tells a player about goals while his match is LIVE: "Waxaad leedahay 1 goal" when the referee gives HIM a goal,
 * "Waxaa lagu leeyahay 1 goal" when the other player gets one. Polls only while a user is signed in; every few
 * seconds while he has a LIVE match, rarely otherwise. A goal removed by the referee (-) stays silent.
 */
class GoalWatcher(
    private val repo: LiveRepository,
    private val signedIn: () -> Boolean
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + appExceptionHandler)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val lastMine = HashMap<String, Int>()
    private val lastTheirs = HashMap<String, Int>()
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch {
            while (true) {
                var hasLive = false
                if (signedIn()) {
                    try {
                        val rows = repo.myLiveGoals()
                        hasLive = rows.isNotEmpty()
                        val ids = rows.map { it.matchId }.toSet()
                        lastMine.keys.retainAll(ids)
                        lastTheirs.keys.retainAll(ids)
                        for (r in rows) {
                            val mine = if (r.side == "home") r.home else r.away
                            val theirs = if (r.side == "home") r.away else r.home
                            val pm = lastMine[r.matchId]
                            val pt = lastTheirs[r.matchId]
                            // the first look at a match only remembers the score (no message for old goals)
                            if (pm != null && mine > pm) _messages.tryEmit("Waxaad leedahay $mine goals")
                            if (pt != null && theirs > pt) _messages.tryEmit("Waxaa lagugu leeyahay $theirs goals")
                            lastMine[r.matchId] = mine
                            lastTheirs[r.matchId] = theirs
                        }
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        // offline: try again later
                    }
                } else {
                    lastMine.clear(); lastTheirs.clear()
                }
                delay(if (hasLive) 4_000L else 20_000L)
            }
        }
    }
}
