package com.egerony.app.data.live

import com.egerony.app.core.util.appExceptionHandler
import com.egerony.app.core.util.ErrorLog
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.room.participant.AudioTrackPublishDefaults
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.LocalVideoTrackOptions
import io.livekit.android.room.track.VideoCaptureParameter
import io.livekit.android.room.track.VideoEncoding
import io.livekit.android.room.participant.VideoTrackPublishDefaults
import io.livekit.android.audio.ScreenAudioCapturer
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LiveState(
    val connected: Boolean = false,
    val sharing: Boolean = false,
    val micOn: Boolean = false,
    /** Viewer / referee: hearing the room (the players' game sound, the referee). false = muted by me. */
    val listening: Boolean = true,
    /** Player: the game sound is being sent. */
    val gameAudio: Boolean = false,
    /** People connected to the room besides me (camera person: how many are watching). */
    val viewers: Int = 0,
    /** The referee / admin microphone is open right now (everyone in the room hears him). */
    val refereeSpeaking: Boolean = false,
    /** Watcher: a screen is on but no game sound has arrived for a few seconds (game blocks capture, or the player's sound is off). */
    val soundMissing: Boolean = false
)

/** State of the connection to the live room (what the UI shows as a banner). */
enum class Link { IDLE, ONLINE, RECONNECTING, LOST }

/** A screen-share video coming from a player. */
data class RemoteVideo(val id: String, val name: String, val track: VideoTrack)

/**
 * Picture: ONE sharp 720p / 30 fps layer (no simulcast: the low simulcast layers were the blur) at a fixed ~2 Mbps.
 * Sound: the game sound travels on the microphone track, so every voice filter is OFF (echo cancel / noise
 * suppression / auto gain / high-pass treat game sound as noise and make it crackle), and DTX is off (it cut the
 * sound during quiet parts), with a higher bitrate.
 */
private val ROOM_OPTIONS = RoomOptions(
    audioTrackCaptureDefaults = LocalAudioTrackOptions(
        noiseSuppression = false, echoCancellation = false, autoGainControl = false,
        highPassFilter = false, typingNoiseDetection = false
    ),
    audioTrackPublishDefaults = AudioTrackPublishDefaults(audioBitrate = 96_000, dtx = false),
    screenShareTrackCaptureDefaults = LocalVideoTrackOptions(
        isScreencast = true,
        captureParams = VideoCaptureParameter(width = 1280, height = 720, maxFps = 30)
    ),
    screenShareTrackPublishDefaults = VideoTrackPublishDefaults(
        videoEncoding = VideoEncoding(maxBitrate = 2_000_000, maxFps = 30),
        simulcast = false
    )
)

/**
 * Owns the single LiveKit [Room]. Lives in AppContainer (not in a screen) so a player can leave
 * the app, play the game, and keep sharing; LiveKit's own foreground service keeps it alive.
 */
class LiveController(private val appContext: Context) {

    private var room: Room? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + appExceptionHandler)
    private var eventsJob: Job? = null
    private var scanJob: Job? = null
    private var gameAudioCapturer: ScreenAudioCapturer? = null

    /** Player connections hear ONLY the referee (they do not download the other screens). */
    private var playerMode = false

    /** Audio publications already looked at, so each one is subscribed / muted once. */
    private val audioHandled = HashSet<String>()

    /** Since when a watcher sees a screen without any player sound (0 = not silent). */
    private var silentSinceMs = 0L

    private val _state = MutableStateFlow(LiveState())
    val state: StateFlow<LiveState> = _state.asStateFlow()

    private val _videos = MutableStateFlow<List<RemoteVideo>>(emptyList())
    val videos: StateFlow<List<RemoteVideo>> = _videos.asStateFlow()

    /** The camera person's OWN camera picture (what the viewers get), for the preview on his screen. */
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    /** Remote video publications already asked to subscribe (once each). */
    private val videoHandled = HashSet<String>()

    private val _link = MutableStateFlow(Link.IDLE)
    val link: StateFlow<Link> = _link.asStateFlow()

    /** One short message for watchers ("X wuu ka baxay ..."). The screen clears it after a few seconds. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()
    fun clearNotice() { _notice.value = null }

    val currentRoom: Room? get() = room

    /**
     * [playerMode]: a player. He subscribes to nothing automatically and only listens to the referee's
     * microphone (so a match does not cost him the opponent's video).
     */
    suspend fun connect(url: String, token: String, playerMode: Boolean = false) {
        disconnect()
        silentSinceMs = 0L
        _state.update { it.copy(refereeSpeaking = false, soundMissing = false) }
        this.playerMode = playerMode
        val r = LiveKit.create(appContext, options = ROOM_OPTIONS)
        room = r
        eventsJob = scope.launch { r.events.events.collect { handle(it) } }
        r.connect(url, token, ConnectOptions(autoSubscribe = !playerMode))
        // Players that were already sharing before we joined.
        r.remoteParticipants.values.forEach { p ->
            p.videoTrackPublications.forEach { (_, track) ->
                (track as? VideoTrack)?.let { addVideo(p, it) }
            }
        }
        _state.update { it.copy(connected = true) }
        _link.value = Link.ONLINE
        // MatchSquater-style safety net: look at the room every second, so a screen that is already
        // being shared (or whose event we missed) always shows up, whatever the timing of the events.
        scanJob?.cancel()
        scanJob = scope.launch {
            while (isActive && room === r) {
                rescan(r)
                delay(1000)
            }
        }
    }

    /** Referee microphone for players; mute state for viewers. Runs every second with [rescan]. */
    private fun handleAudio(r: Room) {
        r.remoteParticipants.values.forEach { p ->
            val isReferee = p.metadata?.contains("referee") == true
            p.audioTrackPublications.forEach { (pub, _) ->
                val remote = pub as? RemoteTrackPublication ?: return@forEach
                if (!audioHandled.add(remote.sid)) return@forEach
                if (playerMode) {
                    if (isReferee) remote.setSubscribed(true)
                } else if (!_state.value.listening) {
                    remote.setSubscribed(false)
                }
            }
        }
    }

    /** Viewer / referee: hear (true) or mute (false) the room's sound. Stays muted until switched back. */
    fun setListening(on: Boolean) {
        _state.update { it.copy(listening = on) }
        val r = room ?: return
        r.remoteParticipants.values.forEach { p ->
            p.audioTrackPublications.forEach { (pub, _) ->
                (pub as? RemoteTrackPublication)?.setSubscribed(on)
            }
        }
    }

    /**
     * Two hints for the screen, refreshed every second: is the referee / admin microphone open, and is a
     * watched screen silent (no player sound for 8 s). A muted track counts as silent.
     */
    private fun updateAudioHints(r: Room) {
        var refereeLive = false
        var playerAudio = false
        r.remoteParticipants.values.forEach { p ->
            val live = p.audioTrackPublications.any { (pub, _) -> !pub.muted }
            if (p.metadata?.contains("referee") == true) {
                if (live) refereeLive = true
            } else if (live) {
                playerAudio = true
            }
        }
        val now = System.currentTimeMillis()
        val watchingScreens = !playerMode && _videos.value.isNotEmpty()
        if (!watchingScreens || playerAudio) silentSinceMs = 0L else if (silentSinceMs == 0L) silentSinceMs = now
        val missing = silentSinceMs != 0L && now - silentSinceMs > 8_000L
        val s = _state.value
        if (s.refereeSpeaking != refereeLive || s.soundMissing != missing) {
            _state.update { it.copy(refereeSpeaking = refereeLive, soundMissing = missing) }
        }
    }

    private fun rescan(r: Room) {
        handleAudio(r)
        updateAudioHints(r)
        val people = r.remoteParticipants.size
        if (_state.value.viewers != people) _state.update { it.copy(viewers = people) }
        val cam = r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        if (_localVideo.value !== cam) _localVideo.value = cam
        if (!playerMode) subscribeVideos(r)
        val found = LinkedHashMap<String, Pair<Participant, VideoTrack>>()
        r.remoteParticipants.values.forEach { p ->
            p.videoTrackPublications.forEach { (_, track) ->
                (track as? VideoTrack)?.let { found[idOf(p)] = p to it }
            }
        }
        val current = _videos.value
        val next = found.map { (id, pt) ->
            current.firstOrNull { it.id == id && it.track === pt.second }
                ?: RemoteVideo(id, pt.first.name ?: "Player", pt.second)
        }
        val same = next.size == current.size &&
            next.indices.all { next[it].id == current[it].id && next[it].track === current[it].track }
        if (!same) _videos.value = next
    }

    /**
     * Safety net for watchers: a video that is published but not subscribed (the automatic subscribe was missed)
     * is asked for once, so the picture of the camera / screen always arrives.
     */
    private fun subscribeVideos(r: Room) {
        r.remoteParticipants.values.forEach { p ->
            p.videoTrackPublications.forEach { (pub, track) ->
                val remote = pub as? RemoteTrackPublication ?: return@forEach
                if (track == null && videoHandled.add(remote.sid)) remote.setSubscribed(true)
            }
        }
    }

    private fun handle(event: RoomEvent) {
        when (event) {
            is RoomEvent.TrackSubscribed -> (event.track as? VideoTrack)?.let { addVideo(event.participant, it) }
            is RoomEvent.TrackUnsubscribed -> {
                removeVideo(event.participant)
                // still in the room but no video = he stopped sharing (a participant who left is reported below)
                val id = idOf(event.participant)
                if (room?.remoteParticipants?.values?.any { idOf(it) == id } == true) {
                    _notice.value = "${event.participant.name ?: "Ciyaartoy"} wuu joojiyay wadaagista shaashadda"
                }
            }
            is RoomEvent.ParticipantDisconnected -> {
                removeVideo(event.participant)
                _notice.value = "${event.participant.name ?: "Ciyaartoy"} wuu ka baxay ciyaarta"
            }
            is RoomEvent.Reconnecting -> _link.value = Link.RECONNECTING
            is RoomEvent.Reconnected -> _link.value = Link.ONLINE
            // LiveKit gave up reconnecting: everything is gone, the UI offers to reconnect / restart.
            is RoomEvent.Disconnected -> {
                _videos.value = emptyList()
                silentSinceMs = 0L
                _state.update { it.copy(connected = false, sharing = false, micOn = false, refereeSpeaking = false, soundMissing = false) }
                _link.value = Link.LOST
            }
            else -> Unit
        }
    }

    private fun idOf(p: Participant): String = p.identity?.value ?: ""

    private fun addVideo(p: Participant, track: VideoTrack) {
        val id = idOf(p)
        _videos.update { list ->
            list.filterNot { it.id == id } + RemoteVideo(id, p.name ?: "Player", track)
        }
    }

    private fun removeVideo(p: Participant) {
        val id = idOf(p)
        _videos.update { list -> list.filterNot { it.id == id } }
    }

    /**
     * [projectionData] is the result Intent of MediaProjectionManager.createScreenCaptureIntent().
     * Returns null when the picture AND the game sound are going out, else a short reason why the
     * sound is not (the picture is still shared).
     */
    suspend fun startScreenShare(projectionData: Intent): String? {
        val r = room ?: error("Not connected")
        r.localParticipant.setScreenShareEnabled(true, ScreenCaptureParams(projectionData))
        _state.update { it.copy(sharing = true) }
        return startGameAudio(r)
    }

    /**
     * Game sound: Android "playback capture" of the shared screen (Android 10+), mixed into the
     * microphone track. The real microphone is switched off so only the game is heard, not the room.
     * Games that forbid playback capture stay silent (that is the game's choice, not ours).
     */
    private suspend fun startGameAudio(r: Room): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Codka ciyaarta wuxuu u baahan yahay Android 10+."
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Codka ciyaarta: ogolaanshaha makarafoonka lama bixin."
        }
        return try {
            ContextCompat.startForegroundService(appContext, Intent(appContext, GameAudioService::class.java))
            val screenTrack = r.localParticipant.getTrackPublication(Track.Source.SCREEN_SHARE)?.track as? LocalVideoTrack
            // real microphone OFF (reflection: the SDK keeps this object internal); if it fails the room sound is mixed in too
            try {
                val lk = r.javaClass.getMethod("getLkObjects").invoke(r)
                val adm = lk?.javaClass?.getMethod("getAudioDeviceModule")?.invoke(lk)
                adm?.javaClass?.getMethod("setAudioRecordEnabled", java.lang.Boolean.TYPE)?.invoke(adm, false)
            } catch (_: Exception) {
            }
            r.localParticipant.setMicrophoneEnabled(true)
            val capturer = ScreenAudioCapturer.createFromScreenShareTrack(screenTrack)
            if (capturer == null) {
                stopGameAudio()
                "Codka ciyaarta lama qabsan karo."
            } else {
                capturer.gain = 1.0f
                gameAudioCapturer = capturer
                // the game sound only goes out once the capturer is attached to the microphone track
                val micTrack = r.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track
                if (!setMicCallback(micTrack, capturer)) {
                    stopGameAudio()
                    "Codka ciyaarta lama xiri karo makarafoonka track-ga."
                } else {
                    _state.update { it.copy(gameAudio = true) }
                    null
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            stopGameAudio()
            ErrorLog.record(e)
            "Codka ciyaarta lama qabsan karin. Shaashaddu way sii socotaa, laakiin codka ma jiro."
        }
    }

    /**
     * Attaches (or with null detaches) the game-sound mixer on the microphone track. Done by name
     * (reflection) because the exact signature differs between SDK versions; false = not possible.
     */
    private fun setMicCallback(micTrack: Any?, capturer: Any?): Boolean = try {
        val m = micTrack?.javaClass?.methods?.firstOrNull { it.name == "setAudioBufferCallback" && it.parameterTypes.size == 1 }
        if (m == null) {
            false
        } else {
            m.invoke(micTrack, *arrayOf<Any?>(capturer))
            true
        }
    } catch (_: Exception) {
        false
    }

    /** ScreenAudioCapturer is not managed by LiveKit: its resources must be released by hand. */
    private fun releaseCapturer(capturer: Any?) {
        try {
            capturer?.javaClass?.getMethod("releaseAudioResources")?.invoke(capturer)
        } catch (_: Exception) {
        }
    }

    private suspend fun stopGameAudio() {
        try {
            setMicCallback(room?.localParticipant?.getTrackPublication(Track.Source.MICROPHONE)?.track, null)
            releaseCapturer(gameAudioCapturer)
        } catch (_: Exception) {
        }
        gameAudioCapturer = null
        try {
            appContext.stopService(Intent(appContext, GameAudioService::class.java))
        } catch (_: Exception) {
        }
        if (_state.value.gameAudio) {
            try {
                room?.localParticipant?.setMicrophoneEnabled(false)
            } catch (_: Exception) {
            }
        }
        _state.update { it.copy(gameAudio = false) }
    }

    suspend fun stopScreenShare() {
        try {
            stopGameAudio()
            room?.localParticipant?.setScreenShareEnabled(false)
        } finally {
            _state.update { it.copy(sharing = false) }
        }
    }

    /**
     * Camera person of a physical-sport match: publish the phone camera. Needs the CAMERA permission.
     * Returns null when the camera picture is REALLY going out (the track exists), else a short reason.
     * (Before, a camera that failed to open still counted as "live" and the viewers saw nothing.)
     */
    suspend fun startCamera(): String? {
        val r = room ?: error("Not connected")
        try {
            r.localParticipant.setCameraEnabled(true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorLog.record(e)
            return "Kaamarada lama furi karin. Hubi ogolaanshaha kaamarada, kadibna isku day mar kale."
        }
        var track: VideoTrack? = null
        var tries = 0
        while (track == null && tries < 20) {
            track = r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
            if (track == null) delay(150)
            tries++
        }
        if (track == null) {
            try {
                r.localParticipant.setCameraEnabled(false)
            } catch (_: Exception) {
            }
            return "Kaamarada ma bilaabanin. Hubi in app kale uusan isticmaalayn kaamarada, kadibna isku day mar kale."
        }
        _localVideo.value = track
        startCameraService()
        _state.update { it.copy(sharing = true) }
        return null
    }

    suspend fun stopCamera() {
        try {
            room?.localParticipant?.setCameraEnabled(false)
        } finally {
            _localVideo.value = null
            stopCameraService()
            _state.update { it.copy(sharing = false) }
        }
    }

    /** Front / back camera. */
    fun flipCamera() {
        try {
            (room?.localParticipant?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack)?.switchCamera()
        } catch (_: Exception) {
        }
    }

    /** Keeps the camera (and microphone) working if the screen turns off or the app is left for a moment. */
    private fun startCameraService() {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        try {
            val mic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, LiveCameraService::class.java).putExtra(LiveCameraService.EXTRA_MIC, mic)
            )
        } catch (_: Exception) {
        }
    }

    private fun stopCameraService() {
        try {
            appContext.stopService(Intent(appContext, LiveCameraService::class.java))
        } catch (_: Exception) {
        }
    }

    /** Referee microphone (off by default). Needs the RECORD_AUDIO permission. */
    suspend fun setMicrophone(enabled: Boolean) {
        val r = room ?: return
        r.localParticipant.setMicrophoneEnabled(enabled)
        _state.update { it.copy(micOn = enabled) }
    }

    fun disconnect() {
        try {
            releaseCapturer(gameAudioCapturer)
        } catch (_: Exception) {
        }
        gameAudioCapturer = null
        try {
            appContext.stopService(Intent(appContext, GameAudioService::class.java))
        } catch (_: Exception) {
        }
        audioHandled.clear()
        videoHandled.clear()
        stopCameraService()
        _localVideo.value = null
        eventsJob?.cancel()
        eventsJob = null
        scanJob?.cancel()
        scanJob = null
        room?.disconnect()
        room?.release()
        room = null
        _videos.value = emptyList()
        _state.value = LiveState()
        _link.value = Link.IDLE
        _notice.value = null
    }
}
