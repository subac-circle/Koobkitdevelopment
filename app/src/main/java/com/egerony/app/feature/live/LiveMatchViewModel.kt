package com.egerony.app.feature.live

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.egerony.app.core.util.GENERIC_ERROR_MESSAGE
import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.live.Link
import com.egerony.app.data.live.LiveController
import com.egerony.app.data.live.RemoteVideo
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.live.LiveState
import com.egerony.app.data.live.LiveTokenInfo
import com.egerony.app.data.live.MatchRoom
import com.egerony.app.data.model.LiveScore
import com.egerony.app.data.model.LiveSourceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveMatchUi(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val role: String? = null,
    /** Watcher: automatic reconnect attempts are running. */
    val reconnecting: Boolean = false,
    val room: MatchRoom? = null,
    val roomBusy: Boolean = false,
    /** Live source of this match; null until the server answered (or migration 0024 missing = esports behaviour). */
    val mode: LiveSourceMode? = null,
    /** May THIS user publish (esports: player/owner; physical sport: owner, referee or assigned camera person). */
    val canBroadcast: Boolean = false,
    val canAssign: Boolean = false,
    val cameraUsername: String? = null,
    val assignBusy: Boolean = false,
    val assignMessage: String? = null,
    val error: String? = null
)

class LiveMatchViewModel(
    val matchId: String,
    private val repo: LiveRepository,
    private val controller: LiveController
) : ViewModel() {

    private val _ui = MutableStateFlow(LiveMatchUi())
    val ui: StateFlow<LiveMatchUi> = _ui.asStateFlow()
    val liveState: StateFlow<LiveState> = controller.state
    val videos: StateFlow<List<RemoteVideo>> = controller.videos
    val link: StateFlow<Link> = controller.link
    /** The camera person's own picture (preview). */
    val localVideo: StateFlow<io.livekit.android.room.track.VideoTrack?> = controller.localVideo
    fun flipCamera() = controller.flipCamera()
    val notice: StateFlow<String?> = controller.notice
    fun clearNotice() = controller.clearNotice()
    fun room() = controller.currentRoom

    private var info: LiveTokenInfo? = null
    private var watching = false
    private var sharingStarted = false
    private var cameraMode = false
    /** The room connection in use was made with the camera token (a watcher's token cannot publish). */
    private var cameraConnected = false
    private var wasSharing = false
    private var reconnectJob: Job? = null

    init {
        // Connection lost for good: watchers reconnect by themselves, a sharing player is told the share stopped.
        viewModelScope.launch {
            controller.link.collect { l ->
                if (l == Link.LOST) {
                    if (watching) startReconnect()
                    else if (sharingStarted) reportSharingOff()
                }
            }
        }
        // The player stopped sharing outside the app (system chip): tell the server too.
        viewModelScope.launch {
            controller.state.map { it.sharing }.distinctUntilChanged().collect { now ->
                if (wasSharing && !now && sharingStarted) reportSharingOff()
                wasSharing = now
            }
        }
    }

    private fun reportSharingOff() {
        viewModelScope.launch {
            try {
                repo.setSharing(matchId, false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // offline: the server clears it when the match ends
            }
        }
    }

    /** Watcher lost the room: try again with a FRESH token (up to 6 times, 2 s then growing to 10 s). */
    private fun startReconnect() {
        if (reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            _ui.update { it.copy(reconnecting = true, error = null) }
            var wait = 2_000L
            repeat(6) {
                delay(wait)
                try {
                    val i = repo.token(matchId).also { t -> info = t }
                    controller.connect(i.url, i.token, playerMode = i.role == "player")
                    _ui.update { it.copy(reconnecting = false, error = null) }
                    return@launch
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    controller.disconnect()
                    if ((ex.message ?: "").let { it.contains("not live") || it.contains("live full") }) {
                        _ui.update { it.copy(reconnecting = false, error = ex.toUserMessage()) }
                        return@launch
                    }
                    wait = minOf(wait * 2, 10_000L)
                }
            }
            _ui.update { it.copy(reconnecting = false, error = "Xiriirka waa go'ay. Riix \"Dib u xir\".") }
        }
    }

    /** Watcher: manual "Dib u xir" button. */
    fun reconnect() {
        watching = true
        startReconnect()
    }

    /** Asks the server who I am in this match (player / referee / viewer). */
    fun prepare() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.role == null, error = null) }
            try {
                val i = repo.token(matchId)
                info = i
                val li = repo.matchLiveInfo(matchId)
                _ui.update {
                    it.copy(
                        loading = false, role = i.role,
                        mode = li?.mode ?: LiveSourceMode.ESPORTS_SCREEN_SHARE,
                        canBroadcast = li?.canBroadcast ?: false,
                        canAssign = li?.canAssign ?: false,
                        cameraUsername = li?.cameraUsername
                    )
                }
                if (i.role == "player") startRoomPolling()
                if (i.role != "player") startViewerPing()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    private var pingJob: Job? = null

    /** While this screen is open a viewer reports "still watching" every 30 s (referees are ignored by the server). */
    private fun startViewerPing() {
        if (pingJob?.isActive == true) return
        pingJob = viewModelScope.launch {
            while (true) {
                repo.viewerPing(matchId)
                delay(30_000L)
            }
        }
    }

    private var pollJob: Job? = null

    /** Players check every 3 s whether a room code arrived (also pushed as a notification). */
    private fun startRoomPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (true) {
                try {
                    val r = repo.matchRoom(matchId)
                    _ui.update { it.copy(room = r) }
                } catch (ex: CancellationException) {
                    throw ex
                } catch (_: Exception) {
                    // offline for a moment: keep the last known code
                }
                delay(3_000)
            }
        }
    }

    /** Player: write the eFootball room code. The opponent is notified by the database. */
    fun sendRoomCode(code: String) {
        viewModelScope.launch {
            _ui.update { it.copy(roomBusy = true, error = null) }
            try {
                repo.setRoomCode(matchId, code.trim())
                val r = repo.matchRoom(matchId)
                _ui.update { it.copy(roomBusy = false, room = r) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(roomBusy = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Player: connect and publish the screen. [projectionData] comes from the system dialog. */
    fun startSharing(projectionData: Intent) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                if (!controller.state.value.connected) {
                    // always a fresh token: the old one may have expired after a lost connection
                    val i = repo.token(matchId).also { t -> info = t }
                    controller.connect(i.url, i.token, playerMode = true)
                }
                val audioProblem = controller.startScreenShare(projectionData)
                sharingStarted = true
                repo.setSharing(matchId, true)
                // the picture is shared; if the game sound is not, say why (short)
                _ui.update { it.copy(busy = false, error = audioProblem) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                controller.disconnect()
                // the generic message hides the real cause (e.g. "single app" on some phones): show it
                android.util.Log.e("KoobkitLive", "startSharing failed", ex)
                // the technical cause goes to ErrorLog (toUserMessage records it); the person gets a clear sentence
                val generic = ex.toUserMessage()
                _ui.update {
                    it.copy(
                        busy = false,
                        error = if (generic == GENERIC_ERROR_MESSAGE) {
                            "Wadaagista shaashadda way fashilantay. Hubi ogolaanshaha, kadibna isku day mar kale."
                        } else {
                            generic
                        }
                    )
                }
            }
        }
    }

    private val _score = MutableStateFlow<LiveScore?>(null)
    val score: StateFlow<LiveScore?> = _score.asStateFlow()

    fun refreshScore() {
        viewModelScope.launch {
            try {
                repo.liveScore(matchId)?.let { _score.value = it }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // keep the last score
            }
        }
    }

    /** Owner / referee: add (+1) or remove (-1) a goal. */
    fun addGoal(side: String, delta: Int) {
        viewModelScope.launch {
            try {
                repo.addGoal(matchId, side, delta)
                repo.liveScore(matchId)?.let { _score.value = it }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(error = ex.toUserMessage()) }
            }
        }
    }

    /** Camera person of a physical-sport match: connect with a publish-only token and film. */
    fun startCamera(withMic: Boolean = true) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                cameraMode = true
                if (!controller.state.value.connected || !cameraConnected) {
                    // always the camera token: a watcher's token (viewer) is not allowed to publish
                    val i = repo.cameraToken(matchId)
                    controller.connect(i.url, i.token)
                    cameraConnected = true
                }
                val problem = controller.startCamera()
                if (problem != null) {
                    controller.disconnect()
                    cameraConnected = false
                    _ui.update { it.copy(busy = false, error = problem) }
                    return@launch
                }
                if (withMic) {
                    try {
                        controller.setMicrophone(true)
                    } catch (ex: CancellationException) {
                        throw ex
                    } catch (_: Exception) {
                        // the picture goes on without sound
                    }
                }
                sharingStarted = true
                repo.setSharing(matchId, true)
                _ui.update { it.copy(busy = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                controller.disconnect()
                cameraConnected = false
                _ui.update { it.copy(busy = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun stopCamera() {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            try {
                controller.stopCamera()
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // already stopped
            }
            try {
                repo.setSharing(matchId, false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // the server also clears the flag when the match ends
            }
            sharingStarted = false
            controller.disconnect()
            _ui.update { it.copy(busy = false) }
        }
    }

    /** Owner / the match's referee: name the camera person by username (blank clears). */
    fun assignCamera(username: String) {
        viewModelScope.launch {
            _ui.update { it.copy(assignBusy = true, assignMessage = null, error = null) }
            try {
                repo.assignCamera(matchId, username.trim())
                val li = repo.matchLiveInfo(matchId)
                _ui.update {
                    it.copy(
                        assignBusy = false,
                        cameraUsername = li?.cameraUsername,
                        assignMessage = if (username.isBlank()) "Qofka kaamarada waa la saaray" else "Waa la qoondeeyay, wuu helay ogeysiis"
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val msg = ex.message ?: ""
                _ui.update {
                    it.copy(
                        assignBusy = false,
                        error = if (msg.contains("user not found")) "Username-kaas lama helin" else ex.toUserMessage()
                    )
                }
            }
        }
    }

    /** Referee / viewer: join the room to watch the players' screens. */
    fun watch() {
        watching = true
        if (controller.state.value.connected) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                val i = info ?: repo.token(matchId).also { info = it }
                controller.connect(i.url, i.token)
                _ui.update { it.copy(busy = false) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                controller.disconnect()
                _ui.update { it.copy(busy = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Viewer / referee: mute or unmute the room's sound (game sound + referee) for me only. */
    fun setListening(on: Boolean) = controller.setListening(on)

    fun setMic(on: Boolean) {
        viewModelScope.launch {
            try {
                controller.setMicrophone(on)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(error = ex.toUserMessage()) }
            }
        }
    }

    /** Watchers leave when the screen closes; a sharing player stays connected. */
    override fun onCleared() {
        frameKeeper.detach()
        if (cameraMode) {
            // leaving the screen stops the camera: tell the server even though this scope is closing
            if (sharingStarted) repo.setSharingDetached(matchId, false)
            controller.disconnect()
        } else if (info?.role != "player") {
            controller.disconnect()
        }
        super.onCleared()
    }

    private val frameKeeper = com.egerony.app.data.live.LatestFrameKeeper()

    /** Keeps the last good picture of my own shared screen (null = stop). */
    fun keepFrames(track: io.livekit.android.room.track.VideoTrack?) = frameKeeper.attach(track)

    /** Player: send the last good picture of my screen as the final screenshot. true = sent. */
    suspend fun sendFinalPicture(statsRepo: com.egerony.app.data.stats.StatsRepository): Boolean {
        val jpeg = frameKeeper.latest()
            ?: controller.localVideo.value?.let { com.egerony.app.data.live.FrameGrabber.grab(it, 2_500L) }
            ?: return false
        statsRepo.requestResult(matchId, jpeg)
        return true
    }

    /** Referee: one picture of every player's shared screen, saved as evidence next to the score entered now. Returns how many were saved. */
    suspend fun captureEvidence(statsRepo: com.egerony.app.data.stats.StatsRepository, kind: String = "final"): Int {
        val vids = videos.value
        if (vids.isEmpty()) return 0
        return kotlinx.coroutines.coroutineScope {
            vids.map { v ->
                async {
                    try {
                        val jpeg = com.egerony.app.data.live.FrameGrabber.grab(v.track)
                        if (jpeg == null) 0 else {
                            statsRepo.addEvidence(matchId, v.id.takeIf { id -> id.length == 36 }, jpeg, kind)
                            1
                        }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { 0 }
                }
            }.awaitAll().sum()
        }
    }

    /** The match is no longer LIVE (finished / stopped): stop my screen share and leave the room. */
    fun matchEnded() {
        viewModelScope.launch {
            try { controller.stopScreenShare() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            try { repo.setSharing(matchId, false) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            controller.disconnect()
        }
    }

    fun stopSharing() {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            try {
                controller.stopScreenShare()
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // already stopped
            }
            try {
                repo.setSharing(matchId, false)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                // the server also clears the flag when the match ends
            }
            controller.disconnect()
            _ui.update { it.copy(busy = false) }
        }
    }

    companion object {
        const val ARG = "matchId"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                LiveMatchViewModel(
                    matchId = handle.get<String>(ARG).orEmpty(),
                    repo = app.container.liveRepository,
                    controller = app.container.liveController
                )
            }
        }
    }
}
