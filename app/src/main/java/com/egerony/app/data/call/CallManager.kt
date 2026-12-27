package com.egerony.app.data.call

import com.egerony.app.core.util.appExceptionHandler
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.egerony.app.R
import com.egerony.app.feature.call.CallActivity
import com.egerony.app.push.CallNotifications
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

enum class CallPhase {
    IDLE,
    /** I called; the other phone has not confirmed the ring yet (maybe offline). */
    CALLING,
    /** I called; the other phone is ringing. */
    RINGING,
    /** Someone is calling me. */
    INCOMING,
    CONNECTING,
    ACTIVE,
    /** Showing why it ended for a moment (and playing the decline / no-answer sound). */
    ENDED
}

enum class CallEnd { DECLINED, NO_ANSWER, ENDED, FAILED, CANCELLED, MISSED }

data class CallUi(
    val callId: String? = null,
    val phase: CallPhase = CallPhase.IDLE,
    val video: Boolean = false,
    val outgoing: Boolean = false,
    /** The OTHER person (the callee for the caller, the caller for the one called). */
    val peerName: String = "",
    val peerAvatar: String? = null,
    val micOn: Boolean = true,
    val speakerOn: Boolean = false,
    val cameraOn: Boolean = false,
    val seconds: Int = 0,
    val end: CallEnd? = null,
    val note: String? = null
)

/**
 * The one call this phone can have at a time. Lives in AppContainer (not in a screen), so the call
 * survives the screen being closed and can be started by a push message while the app is closed.
 *
 * The caller learns what happens by asking the server once a second (call_info); the called phone is
 * rung by a push message (call-push Edge Function) and told to stop by another one.
 */
class CallManager(
    private val appContext: Context,
    private val repository: CallRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + appExceptionHandler)
    private val sounds = CallSounds(appContext)

    private val _ui = MutableStateFlow(CallUi())
    val ui: StateFlow<CallUi> = _ui.asStateFlow()

    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    /** Set by the container: is a group call going on? (one call at a time) */
    var busyElsewhere: () -> Boolean = { false }

    /** Set by the Application (counts started activities). */
    @Volatile
    var appInForeground: Boolean = false

    var currentRoom: Room? = null
        private set

    private var flowJob: Job? = null
    private var loopJob: Job? = null
    private var eventsJob: Job? = null
    private var resetJob: Job? = null
    private var activeSince = 0L
    private var ringingInApp = false

    // ---------------------------------------------------------------- outgoing

    fun startOutgoing(convId: String, video: Boolean, peerName: String, peerAvatar: String?) {
        if (_ui.value.phase != CallPhase.IDLE) {
            openUi()
            return
        }
        if (busyElsewhere()) return
        resetJob?.cancel()
        _ui.value = CallUi(
            phase = CallPhase.CALLING, video = video, outgoing = true,
            peerName = peerName, peerAvatar = peerAvatar,
            speakerOn = video, cameraOn = video
        )
        openUi()
        flowJob = scope.launch { runOutgoing(convId, video) }
    }

    private suspend fun runOutgoing(convId: String, video: Boolean) {
        val id = try {
            repository.start(convId, if (video) "video" else "voice")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            finish(CallEnd.FAILED, note = callErrorText(e))
            return
        }
        _ui.update { it.copy(callId = id) }
        sounds.loopRing(R.raw.call_caller, ringtone = false)

        val startedAt = SystemClock.elapsedRealtime()
        var baseAge = -1
        var baseAt = 0L
        while (scope.isActive) {
            val info = try {
                repository.info(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val now = SystemClock.elapsedRealtime()
            if (info != null) {
                if (baseAge < 0) {
                    baseAge = info.ageSecs
                    baseAt = now
                }
                when (info.status) {
                    "ringing" -> if (info.delivered && _ui.value.phase == CallPhase.CALLING) {
                        _ui.update { it.copy(phase = CallPhase.RINGING) }
                    }
                    "accepted" -> {
                        sounds.stop()
                        connect(id)
                        return
                    }
                    "declined" -> {
                        // caller hears "rejection sound" for up to 15 s
                        finish(CallEnd.DECLINED, soundWindow = R.raw.call_rejected)
                        return
                    }
                    "ended" -> {
                        finish(CallEnd.ENDED)
                        return
                    }
                    else -> { // missed / cancelled: the SERVER closed it after its 60 s deadline
                        finish(CallEnd.NO_ANSWER, soundWindow = R.raw.call_no_answer)
                        return
                    }
                }
            }
            // The 60 s deadline is the SERVER's (call_info closes the call as missed after 60 s, for both phones).
            // Only a phone that could never reach the server uses its own clock, a little later.
            if (baseAge < 0 && (now - startedAt) / 1000 >= 65) {
                try {
                    repository.cancel(id, true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                finish(CallEnd.NO_ANSWER, soundWindow = R.raw.call_no_answer)
                return
            }
            delay(1000)
        }
    }

    // ---------------------------------------------------------------- incoming

    /** A push message "call_invite" arrived (data: call_id, kind, caller_name, caller_avatar, created_at). */
    fun onInvite(data: Map<String, String>) {
        val id = data["call_id"] ?: return
        val video = data["kind"] == "video"
        val name = data["caller_name"].orEmpty().ifBlank { "?" }
        val avatar = data["caller_avatar"]?.takeIf { it.isNotBlank() }
        scope.launch { beginIncoming(id, video, name, avatar) }
        // Tell the caller this phone got the ring ("Calling" -> "Ringing"). It is done HERE, on the push thread:
        // while this method runs Android keeps the app awake and online; once it returns a closed app can be frozen
        // before the request leaves. (Only the messaging service calls this, never the main thread.)
        runBlocking { withTimeoutOrNull(9_000) { confirmDelivered(id) } }
    }

    private suspend fun confirmDelivered(id: String) {
        repeat(12) {
            try {
                repository.delivered(id)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(700) // the saved sign-in may still be loading when the app was just started by the push
            }
        }
    }

    /**
     * The call screen opened from the ringing notification after the app's process was closed: show the incoming
     * screen at once from what the notification carried; watchIncoming asks the server if it still rings.
     */
    fun restoreIncoming(id: String, video: Boolean, name: String, avatar: String?) {
        if (_ui.value.phase != CallPhase.IDLE) return
        beginIncoming(id, video, name.ifBlank { "?" }, avatar, uiOpen = true)
    }

    /** "Reject" of the notification: works even when the call state was lost (the server is told by the call id). */
    fun declineCall(callId: String?) {
        val s = _ui.value
        if (s.phase == CallPhase.INCOMING && (callId == null || s.callId == callId)) {
            decline()
            return
        }
        CallNotifications.cancelIncoming(appContext)
        if (callId == null) return
        scope.launch {
            try {
                repository.decline(callId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /** The "Cancel" button after the caller heard the reject / no-answer sound: stops the sound and closes the screen. */
    fun dismissEnded() {
        resetJob?.cancel()
        sounds.stop()
        _ui.value = CallUi()
    }

    /** Opening the app: a call may be ringing for me even if its push never arrived. */
    fun checkPending() {
        if (_ui.value.phase != CallPhase.IDLE) return
        scope.launch {
            try {
                val id = repository.pending() ?: return@launch
                val info = repository.info(id) ?: return@launch
                if (info.status == "ringing") {
                    beginIncoming(id, info.kind == "video", info.callerName, info.callerAvatar)
                    confirmDelivered(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // not signed in / offline: nothing to ring
            }
        }
    }

    private fun beginIncoming(id: String, video: Boolean, name: String, avatar: String?, uiOpen: Boolean = false) {
        val s = _ui.value
        if (s.callId == id || s.phase != CallPhase.IDLE) return
        if (busyElsewhere()) return // in a group call: this 1-to-1 call rings out for the caller
        resetJob?.cancel()
        _ui.value = CallUi(
            callId = id, phase = CallPhase.INCOMING, video = video, outgoing = false,
            peerName = name, peerAvatar = avatar, speakerOn = video, cameraOn = video
        )
        if (uiOpen || appInForeground) {
            ringInApp()
            if (!uiOpen) openUi()
        } else {
            CallNotifications.showIncoming(appContext, id, name, avatar, video)
        }
        flowJob = scope.launch { watchIncoming(id) }
    }

    private fun ringInApp() {
        if (ringingInApp) return
        ringingInApp = true
        CallNotifications.cancelIncoming(appContext) // its sound would double the ring
        sounds.loopRing(R.raw.call_ring, ringtone = true)
    }

    /** The call screen is on screen: ring from the app (not from the notification). */
    fun onUiVisible() {
        if (_ui.value.phase == CallPhase.INCOMING) ringInApp()
    }

    private suspend fun watchIncoming(id: String) {
        val startedAt = SystemClock.elapsedRealtime()
        while (scope.isActive && _ui.value.phase == CallPhase.INCOMING && _ui.value.callId == id) {
            val info = try {
                repository.info(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (info != null && info.status != "ringing") {
                finish(CallEnd.MISSED, hold = 600)
                return
            }
            if (SystemClock.elapsedRealtime() - startedAt > 70_000) {
                finish(CallEnd.MISSED, hold = 600)
                return
            }
            delay(1000)
        }
    }

    /** A push message "call_stop": the caller gave up, someone answered, or it timed out. */
    fun onStop(callId: String?) {
        scope.launch {
            val s = _ui.value
            if (callId != null && s.callId == callId && s.phase == CallPhase.INCOMING) {
                finish(CallEnd.MISSED, hold = 600)
            } else if (s.phase == CallPhase.IDLE) {
                CallNotifications.cancelIncoming(appContext)
            }
        }
    }

    /** Green button. The screen has already made sure the microphone (and camera) permissions are granted. */
    fun accept() {
        scope.launch {
            val s = _ui.value
            val id = s.callId
            if (s.phase != CallPhase.INCOMING || id == null) return@launch
            flowJob?.cancel()
            sounds.stop()
            ringingInApp = false
            CallNotifications.cancelIncoming(appContext)
            _ui.update { it.copy(phase = CallPhase.CONNECTING) }
            try {
                repository.answer(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                finish(CallEnd.FAILED, note = "Wicitaanku wuu dhammaaday")
                return@launch
            }
            connect(id)
        }
    }

    /** Red button on the incoming screen (or the notification). */
    fun decline() {
        scope.launch {
            val s = _ui.value
            val id = s.callId
            if (s.phase != CallPhase.INCOMING || id == null) {
                CallNotifications.cancelIncoming(appContext)
                return@launch
            }
            flowJob?.cancel()
            try {
                repository.decline(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            finish(CallEnd.CANCELLED, soundOnce = R.raw.call_callee_rejected)
        }
    }

    // ---------------------------------------------------------------- in the call

    private suspend fun connect(id: String) {
        val video = _ui.value.video
        _ui.update { it.copy(phase = CallPhase.CONNECTING) }
        startService()
        try {
            val t = repository.token(id)
            val r = LiveKit.create(appContext)
            currentRoom = r
            eventsJob = scope.launch { r.events.events.collect { onRoomEvent(it) } }
            r.connect(t.url, t.token, ConnectOptions(autoSubscribe = true))
            r.localParticipant.setMicrophoneEnabled(true)
            if (video) r.localParticipant.setCameraEnabled(true)
            applySpeaker(_ui.value.speakerOn)
            activeSince = SystemClock.elapsedRealtime()
            _ui.update { it.copy(phase = CallPhase.ACTIVE, micOn = true, cameraOn = video, seconds = 0) }
            loopJob = scope.launch { activeLoop(id, r, video) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            try {
                repository.end(id)
            } catch (_: Exception) {
            }
            finish(CallEnd.FAILED, note = "Wicitaanka ma xirmin")
        }
    }

    private suspend fun activeLoop(id: String, r: Room, video: Boolean) {
        var tick = 0
        var sawRemote = false
        while (scope.isActive && _ui.value.phase == CallPhase.ACTIVE) {
            val elapsed = SystemClock.elapsedRealtime() - activeSince
            _ui.update { it.copy(seconds = (elapsed / 1000).toInt()) }

            if (r.remoteParticipants.isNotEmpty()) sawRemote = true
            _remoteVideo.value = r.remoteParticipants.values.firstNotNullOfOrNull { p ->
                p.videoTrackPublications.firstNotNullOfOrNull { (_, track) -> track as? VideoTrack }
            }
            _localVideo.value = if (video && _ui.value.cameraOn) {
                r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
            } else {
                null
            }

            // the other person never came into the room
            if (!sawRemote && elapsed > 40_000) {
                endActive(id)
                return
            }
            // every 3 s: did the other side end the call on the server?
            if (tick % 3 == 0) {
                val info = try {
                    repository.info(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (info != null && info.status != "accepted") {
                    finish(CallEnd.ENDED, soundOnce = R.raw.call_callee_rejected)
                    return
                }
            }
            tick++
            delay(1000)
        }
    }

    private fun onRoomEvent(event: RoomEvent) {
        val phase = _ui.value.phase
        if (phase != CallPhase.ACTIVE && phase != CallPhase.CONNECTING) return
        when (event) {
            is RoomEvent.ParticipantDisconnected,
            is RoomEvent.Disconnected -> {
                val id = _ui.value.callId ?: return
                if (phase == CallPhase.ACTIVE) scope.launch { endActive(id) }
            }
            else -> Unit
        }
    }

    private suspend fun endActive(id: String) {
        try {
            repository.end(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        // a connected call ended by either person: both phones play callee_rejection_sound once
        finish(CallEnd.ENDED, soundOnce = R.raw.call_callee_rejected)
    }

    /** End button. */
    fun hangup() {
        scope.launch {
            val s = _ui.value
            val id = s.callId
            when (s.phase) {
                CallPhase.INCOMING -> decline()
                CallPhase.CALLING, CallPhase.RINGING -> {
                    flowJob?.cancel()
                    sounds.stop()
                    if (id != null) {
                        try {
                            repository.cancel(id, false)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                    finish(CallEnd.CANCELLED, hold = 400)
                }
                CallPhase.CONNECTING, CallPhase.ACTIVE -> {
                    loopJob?.cancel()
                    if (id != null) endActive(id) else finish(CallEnd.ENDED, hold = 800)
                }
                else -> Unit
            }
        }
    }

    fun toggleMic() {
        val r = currentRoom ?: return
        val on = !_ui.value.micOn
        _ui.update { it.copy(micOn = on) }
        scope.launch {
            try {
                r.localParticipant.setMicrophoneEnabled(on)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _ui.update { it.copy(micOn = !on) }
            }
        }
    }

    fun toggleSpeaker() {
        val on = !_ui.value.speakerOn
        _ui.update { it.copy(speakerOn = on) }
        applySpeaker(on)
    }

    fun toggleCamera() {
        val r = currentRoom ?: return
        val on = !_ui.value.cameraOn
        _ui.update { it.copy(cameraOn = on) }
        scope.launch {
            try {
                r.localParticipant.setCameraEnabled(on)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _ui.update { it.copy(cameraOn = !on) }
            }
        }
    }

    fun flipCamera() {
        val r = currentRoom ?: return
        try {
            (r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack)?.switchCamera()
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun applySpeaker(on: Boolean) {
        try {
            appContext.getSystemService(AudioManager::class.java).isSpeakerphoneOn = on
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------------- finishing

    /**
     * Stops everything and shows why the call ended. Rules (docs/calling_sounds_system.txt):
     *  - the old sound always stops before the new one starts, so sounds never overlap;
     *  - [soundOnce] plays once (callee_rejection_sound); [soundWindow] repeats for at most 15 s (rejection / no answer);
     *  - a second "ended" notice for the same call is ignored, so a sound never restarts.
     * The sound belongs to the call, not to the screen: it keeps playing after the screen closes.
     */
    private fun finish(
        end: CallEnd,
        soundOnce: Int? = null,
        soundWindow: Int? = null,
        note: String? = null,
        hold: Long = 1500
    ) {
        val phase = _ui.value.phase
        if (phase == CallPhase.IDLE || phase == CallPhase.ENDED) return

        flowJob?.cancel()
        loopJob?.cancel()
        eventsJob?.cancel()
        flowJob = null
        loopJob = null
        eventsJob = null
        sounds.stop()
        ringingInApp = false
        CallNotifications.cancelIncoming(appContext)
        try {
            currentRoom?.disconnect()
            currentRoom?.release()
        } catch (_: Exception) {
        }
        currentRoom = null
        _remoteVideo.value = null
        _localVideo.value = null
        applySpeaker(false)
        try {
            appContext.stopService(Intent(appContext, CallService::class.java))
        } catch (_: Exception) {
        }

        _ui.update { it.copy(phase = CallPhase.ENDED, end = end, note = note) }
        val show = when {
            soundOnce != null -> {
                sounds.playOnce(soundOnce)
                3300L
            }
            soundWindow != null -> {
                sounds.playWindow(soundWindow, 15_000L)
                15_000L // the screen stays while it plays; the Cancel button stops it earlier
            }
            else -> hold
        }
        resetJob?.cancel()
        resetJob = scope.launch {
            delay(show)
            _ui.value = CallUi()
        }
    }

    private fun startService() {
        // Android closes the app if a microphone service starts without the permission
        if (ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        try {
            val s = _ui.value
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, CallService::class.java)
                    .putExtra(CallService.EXTRA_VIDEO, s.video)
                    .putExtra(CallService.EXTRA_NAME, s.peerName)
            )
        } catch (_: Exception) {
        }
    }

    private fun openUi() {
        try {
            appContext.startActivity(
                Intent(appContext, CallActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: Exception) {
            // started from the background: the notification (full-screen) opens it
        }
    }
}
