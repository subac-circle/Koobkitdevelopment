package com.egerony.app.data.call

import com.egerony.app.core.util.appExceptionHandler
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.model.ChatMember
import com.egerony.app.data.sport.SportRepository
import com.egerony.app.feature.call.GroupCallActivity
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.Track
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

enum class GroupPhase { IDLE, CONNECTING, ACTIVE, ENDED }

/** One person in the group call: the picture is drawn with a small animated ring while [speaking]. */
data class GroupTile(
    val userId: String,
    val name: String,
    val avatarUrl: String?,
    val speaking: Boolean,
    val micOn: Boolean,
    val isMe: Boolean
)

data class GroupCallUi(
    val callId: String? = null,
    val convId: String? = null,
    val title: String = "",
    val phase: GroupPhase = GroupPhase.IDLE,
    val tiles: List<GroupTile> = emptyList(),
    val micOn: Boolean = true,
    val speakerOn: Boolean = true,
    val seconds: Int = 0,
    val note: String? = null
)

/**
 * The group voice call this phone is in (one call at a time, and not while a 1-to-1 call is going on).
 * Everybody in the group can join with a tap; the server knows who is inside through join / heartbeat / leave,
 * and the audio goes through one LiveKit room per call.
 */
class GroupCallManager(
    private val appContext: Context,
    private val repository: GroupCallRepository,
    private val chat: ChatRepository,
    private val sport: SportRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + appExceptionHandler)
    private val _ui = MutableStateFlow(GroupCallUi())
    val ui: StateFlow<GroupCallUi> = _ui.asStateFlow()

    /** Set by the container: is a 1-to-1 call going on? */
    var busyElsewhere: () -> Boolean = { false }

    val isActive: Boolean get() = _ui.value.phase != GroupPhase.IDLE

    private var room: Room? = null
    private var job: Job? = null
    private var members: Map<String, ChatMember> = emptyMap()
    private var myId: String = ""
    private var activeSince = 0L

    private fun toast(text: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(appContext, text, Toast.LENGTH_LONG).show() }
    }

    /** Starts the call of this group (or joins the one that is already open). */
    fun start(convId: String, title: String) = begin(convId, title, callId = null)

    /** Joins the call that is already running. */
    fun join(convId: String, callId: String, title: String) = begin(convId, title, callId)

    private fun begin(convId: String, title: String, callId: String?) {
        if (_ui.value.phase != GroupPhase.IDLE) {
            // already in a group call: just bring the screen back
            openUi()
            return
        }
        if (busyElsewhere()) {
            toast("Hadda wicitaan kale ayaad ku jirtaa.")
            return
        }
        _ui.value = GroupCallUi(convId = convId, title = title, phase = GroupPhase.CONNECTING, callId = callId)
        openUi()
        job = scope.launch {
            try {
                val id = callId ?: repository.start(convId)
                repository.join(id)
                _ui.update { it.copy(callId = id) }
                connect(id, convId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message.orEmpty()
                end(
                    when {
                        "call ended" in m -> "Wicitaanku wuu dhammaaday."
                        "call full" in m -> "Wicitaanku waa buuxaa (50 qof)."
                        "too many calls" in m -> "Wicitaan badan ayaad bilowday, sug."
                        else -> "Wicitaanka kooxda ma bilaaban."
                    }
                )
            }
        }
    }

    private suspend fun connect(callId: String, convId: String) {
        myId = sport.currentUserId().orEmpty()
        members = try {
            chat.members(convId, refreshProfiles = true).associateBy { it.userId }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
        val t = repository.token(callId)
        val r = LiveKit.create(appContext)
        room = r
        startService()
        scope.launch {
            r.events.events.collect { e ->
                if (e is RoomEvent.Disconnected && _ui.value.phase == GroupPhase.ACTIVE) end("Xiriirkii wuu go'ay.")
            }
        }
        r.connect(t.url, t.token, ConnectOptions(autoSubscribe = true))
        r.localParticipant.setMicrophoneEnabled(true)
        applySpeaker(true)
        activeSince = SystemClock.elapsedRealtime()
        _ui.update { it.copy(phase = GroupPhase.ACTIVE, micOn = true, speakerOn = true) }
        job = scope.launch { loop(callId, r) }
    }

    /** Every 400 ms: who is in the room, who is speaking; every 20 s: tell the server "I am still here". */
    private suspend fun loop(callId: String, r: Room) {
        var tick = 0
        while (scope.isActive && _ui.value.phase == GroupPhase.ACTIVE) {
            _ui.update {
                it.copy(
                    tiles = buildTiles(r),
                    seconds = ((SystemClock.elapsedRealtime() - activeSince) / 1000).toInt()
                )
            }
            if (tick % 50 == 49) {
                try {
                    repository.heartbeat(callId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if ("not in the call" in e.message.orEmpty()) {
                        try {
                            repository.join(callId) // the server forgot me (e.g. a long network break): come back in
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            tick++
            delay(400)
        }
    }

    private fun buildTiles(r: Room): List<GroupTile> {
        val all = listOf<Participant>(r.localParticipant) + r.remoteParticipants.values
        return all.map { p ->
            val id = p.identity?.value.orEmpty()
            val m = members[id]
            val mic = p.getTrackPublication(Track.Source.MICROPHONE)
            GroupTile(
                userId = id,
                name = m?.name?.ifBlank { m.username } ?: p.name.orEmpty().ifBlank { "?" },
                avatarUrl = m?.avatarUrl,
                speaking = p.isSpeaking,
                micOn = mic != null && !mic.muted,
                isMe = id == myId
            )
        }.sortedWith(compareByDescending<GroupTile> { it.isMe }.thenBy { it.name.lowercase() })
    }

    fun toggleMic() {
        val r = room ?: return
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

    @Suppress("DEPRECATION")
    private fun applySpeaker(on: Boolean) {
        try {
            appContext.getSystemService(AudioManager::class.java).isSpeakerphoneOn = on
        } catch (_: Exception) {
        }
    }

    /** Leave the call (the others keep talking). */
    fun leave() {
        val id = _ui.value.callId
        job?.cancel()
        scope.launch {
            if (id != null) {
                try {
                    repository.leave(id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            end(null)
        }
    }

    private fun end(note: String?) {
        val phase = _ui.value.phase
        if (phase == GroupPhase.IDLE || phase == GroupPhase.ENDED) return
        job?.cancel()
        job = null
        try {
            room?.disconnect()
            room?.release()
        } catch (_: Exception) {
        }
        room = null
        applySpeaker(false)
        try {
            appContext.stopService(Intent(appContext, CallService::class.java))
        } catch (_: Exception) {
        }
        _ui.update { it.copy(phase = GroupPhase.ENDED, note = note ?: "Waad ka baxday wicitaanka.") }
        scope.launch {
            delay(if (note != null) 2500 else 900)
            _ui.value = GroupCallUi()
        }
    }

    private fun startService() {
        // Android closes the app if a microphone service starts without the permission
        if (ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        try {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, CallService::class.java)
                    .putExtra(CallService.EXTRA_VIDEO, false)
                    .putExtra(CallService.EXTRA_NAME, _ui.value.title)
                    .putExtra(CallService.EXTRA_GROUP, true)
            )
        } catch (_: Exception) {
        }
    }

    private fun openUi() {
        try {
            appContext.startActivity(
                Intent(appContext, GroupCallActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: Exception) {
        }
    }

    /** Bring the call screen back (from the chat banner or the notification). */
    fun showScreen() = openUi()
}
