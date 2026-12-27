package com.egerony.app.feature.chat

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.chat.ImagePrep
import com.egerony.app.data.chat.VoiceRecorder
import com.egerony.app.data.model.ChatMember
import com.egerony.app.data.model.ChatMessage
import com.egerony.app.data.sport.SportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

const val MAX_VOICE_SECS = 120

data class RecState(
    val active: Boolean = false,
    val locked: Boolean = false,
    val secs: Int = 0,
    /** The finger slid far enough to the left: releasing now throws the recording away. */
    val willCancel: Boolean = false
)

data class ChatUi(
    val loading: Boolean = true,
    val error: String? = null,
    val title: String = "",
    /** Private chat: "@username" of the other person. */
    val subtitle: String = "",
    val isDm: Boolean = false,
    /** A group chat (several people, no team). */
    val isGroup: Boolean = false,
    /** Group where only owner / admins can send (everyone else sees a notice instead of the input). */
    val adminsOnlySend: Boolean = false,
    val isCoach: Boolean = false,
    val myId: String = "",
    val convId: String? = null,
    val noChat: Boolean = false,
    /** Newest first. */
    val messages: List<ChatMessage> = emptyList(),
    val members: List<ChatMember> = emptyList(),
    val hasMore: Boolean = false,
    val draft: String = "",
    val sending: Boolean = false,
    val creating: Boolean = false,
    val rec: RecState = RecState(),
    val playingId: Long? = null,
    val playPos: Int = 0,
    val playDur: Int = 0,
    val info: String? = null,
    val blocked: List<ChatMember> = emptyList(),
    val replyTo: ChatMessage? = null,
    val starred: Set<Long> = emptySet(),
    val pins: List<com.egerony.app.data.chat.ChatPin> = emptyList(),
    val forwardTargets: List<com.egerony.app.data.model.ChatListItem>? = null
)

class ChatViewModel(
    private val app: Application,
    private val sport: SportRepository,
    private val chat: ChatRepository,
    /** Team chat: the team id (conversation found from it). null for a private chat. */
    private val teamId: String?,
    /** Private chat: the conversation id (from the chat list, a push, or "Chat cusub"). */
    private val dmConvId: String?
) : ViewModel() {

    private val _ui = MutableStateFlow(ChatUi())
    val ui: StateFlow<ChatUi> = _ui.asStateFlow()

    private var loadJob: Job? = null
    private var listenJob: Job? = null
    private var loadingOlder = false
    private var lastMarkedId = 0L
    private val recorder = VoiceRecorder(app)
    private var recJob: Job? = null
    private var player: MediaPlayer? = null
    private var playJob: Job? = null

    fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _ui.update { it.copy(loading = it.convId == null, error = null) }
            try {
                val tid = teamId
                if (tid == null) {
                    loadDm(dmConvId.orEmpty())
                    return@launch
                }
                val me0 = sport.currentUserId().orEmpty()
                // paint the saved chat at once; the fresh data follows below
                chat.cachedTeamChatId(tid)?.let { showSaved(it, me0) }
                val team = sport.teamById(tid)
                if (team == null) {
                    _ui.update { it.copy(loading = false, error = "Kooxda lama helin.") }
                    return@launch
                }
                val me = sport.currentUserId().orEmpty()
                _ui.update { it.copy(title = team.name, myId = me, isCoach = team.ownerId == me) }
                val conv = chat.teamChatId(tid)
                if (conv == null) {
                    _ui.update { it.copy(loading = false, noChat = true) }
                } else {
                    _ui.update { it.copy(loading = false, noChat = false, convId = conv) }
                    refresh(conv, refreshProfiles = true)
                    startListening(conv)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Private chat: no team lookup; the title is the other member, filled in by [refresh]. */
    private suspend fun loadDm(conv: String) {
        if (conv.isBlank()) {
            _ui.update { it.copy(loading = false, error = "Chat-ka lama helin.") }
            return
        }
        val me = sport.currentUserId().orEmpty()
        // a private chat or a group? (the saved answer is instant, the fresh one follows)
        val saved = chat.cachedConvInfo(conv)
        _ui.update {
            it.copy(
                loading = false, myId = me, noChat = false, convId = conv,
                isDm = saved?.kind != "group", isGroup = saved?.kind == "group",
                adminsOnlySend = saved?.adminsOnly == true,
                title = if (saved?.kind == "group") saved.title else it.title
            )
        }
        showSaved(conv, me) // instant: messages + photos from the phone, no waiting for the network
        val info = try {
            chat.convInfo(conv)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved
        }
        if (info != null) {
            _ui.update {
                it.copy(
                    isDm = info.kind != "group", isGroup = info.kind == "group",
                    adminsOnlySend = info.adminsOnly,
                    title = if (info.kind == "group") info.title else it.title
                )
            }
        }
        refresh(conv, refreshProfiles = true)
        startListening(conv)
    }

    /** Shows what the phone saved for this chat (messages, members, photos) before any network call. */
    private suspend fun showSaved(conv: String, me: String) {
        val msgs = chat.cachedLatest(conv)
        val members = chat.cachedMembers(conv)
        if (msgs.isEmpty() && members.isEmpty()) return
        _ui.update { s ->
            val other = if (s.isDm) members.firstOrNull { it.userId != me } else null
            s.copy(
                convId = conv,
                loading = false,
                noChat = false,
                myId = if (s.myId.isEmpty()) me else s.myId,
                messages = if (s.messages.isEmpty()) msgs else s.messages,
                members = if (s.members.isEmpty()) members else s.members,
                title = other?.name ?: s.title,
                subtitle = other?.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: s.subtitle
            )
        }
    }

    private fun startListening(conv: String) {
        if (listenJob?.isActive == true) return
        listenJob = viewModelScope.launch { chat.listen(conv) { refresh(conv) } }
    }

    private suspend fun refresh(conv: String, refreshProfiles: Boolean = false) {
        loadExtras(conv)
        try {
            // messages and members are fetched at the same time (was one after the other)
            val (latest, members) = coroutineScope {
                val l = async { chat.latest(conv) }
                val m = async {
                    try {
                        chat.members(conv, refreshProfiles)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _ui.value.members
                    }
                }
                l.await() to m.await()
            }
            _ui.update { s ->
                val minLatest = latest.minOfOrNull { it.id } ?: Long.MAX_VALUE
                val keptOlder = s.messages.filter { it.id < minLatest }
                val merged = (latest + keptOlder).distinctBy { it.id }.sortedByDescending { it.id }
                val other = if (s.isDm) members.firstOrNull { it.userId != s.myId } else null
                s.copy(
                    title = other?.name ?: s.title,
                    subtitle = if (s.isGroup) "${members.size} xubnood" else
                        other?.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: s.subtitle,
                    messages = if (merged == s.messages) s.messages else merged,
                    members = if (members == s.members) s.members else members,
                    hasMore = if (keptOlder.isNotEmpty()) s.hasMore else latest.size >= 50,
                    error = null
                )
            }
            markReadIfNeeded(conv)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _ui.update { it.copy(error = e.toUserMessage()) }
        }
    }

    private suspend fun markReadIfNeeded(conv: String) {
        val top = _ui.value.messages.firstOrNull() ?: return
        if (top.id <= lastMarkedId) return
        lastMarkedId = top.id
        try {
            chat.markRead(conv)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastMarkedId = 0L // try again on the next update
        }
    }

    fun loadOlder() {
        val s = _ui.value
        val conv = s.convId ?: return
        val oldest = s.messages.lastOrNull()?.id ?: return
        if (!s.hasMore || loadingOlder) return
        loadingOlder = true
        viewModelScope.launch {
            try {
                val page = chat.older(conv, oldest)
                _ui.update {
                    it.copy(
                        messages = (it.messages + page).distinctBy { m -> m.id }.sortedByDescending { m -> m.id },
                        hasMore = page.size >= 50
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // stay quiet; the next scroll to the top tries again
            } finally {
                loadingOlder = false
            }
        }
    }

    fun setDraft(v: String) {
        _ui.update { it.copy(draft = v.take(4000)) }
    }

    fun send() {
        val s = _ui.value
        val conv = s.convId ?: return
        val text = s.draft.trim()
        if (text.isEmpty() || s.sending) return
        viewModelScope.launch {
            _ui.update { it.copy(sending = true, error = null, info = null) }
            try {
                val sent = chat.send(conv, text, s.replyTo?.id)
                _ui.update {
                    it.copy(
                        sending = false,
                        draft = "",
                        replyTo = null,
                        messages = (listOf(sent) + it.messages).distinctBy { m -> m.id }.sortedByDescending { m -> m.id }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(sending = false, error = e.toUserMessage()) }
            }
        }
    }

    /** Coach only: creates the team chat (once) and opens it. */
    fun createChat() {
        val tid = teamId ?: return
        if (!_ui.value.isCoach || _ui.value.creating) return
        viewModelScope.launch {
            _ui.update { it.copy(creating = true, error = null) }
            try {
                val conv = chat.openTeamChat(tid)
                _ui.update { it.copy(creating = false, noChat = false, convId = conv) }
                refresh(conv)
                startListening(conv)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(creating = false, error = e.toUserMessage()) }
            }
        }
    }

    // ---------------------------------------------------------------- voice notes

    fun startRecording() {
        val s = _ui.value
        if (s.convId == null || s.rec.active || s.sending) return
        stopPlayback()
        if (!recorder.start()) {
            _ui.update { it.copy(error = "Makrafoonka lama furi karo. Hubi in app kale uusan isticmaalayn.") }
            return
        }
        _ui.update { it.copy(rec = RecState(active = true), error = null) }
        val t0 = SystemClock.elapsedRealtime()
        recJob = viewModelScope.launch {
            while (true) {
                delay(200)
                val secs = ((SystemClock.elapsedRealtime() - t0) / 1000).toInt()
                _ui.update { it.copy(rec = it.rec.copy(secs = secs)) }
                if (secs >= MAX_VOICE_SECS) {
                    finishRecording(send = true)
                    break
                }
            }
        }
    }

    fun setSlideCancel(cancel: Boolean) {
        _ui.update { if (it.rec.active && !it.rec.locked) it.copy(rec = it.rec.copy(willCancel = cancel)) else it }
    }

    fun lockRecording() {
        _ui.update { if (it.rec.active) it.copy(rec = it.rec.copy(locked = true, willCancel = false)) else it }
    }

    fun finishRecording(send: Boolean) {
        val r = _ui.value.rec
        if (!r.active) return
        recJob?.cancel()
        recJob = null
        _ui.update { it.copy(rec = RecState()) }
        val result = recorder.stop()
        if (!send || r.willCancel || result == null) {
            result?.first?.delete()
            return
        }
        val (file, ms) = result
        val secs = ((ms + 500) / 1000).toInt().coerceAtMost(MAX_VOICE_SECS)
        val conv = _ui.value.convId
        if (secs < 1 || conv == null) {
            file.delete()
            if (conv != null) _ui.update { it.copy(error = "Fariinta codka waa aad u gaaban tahay.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(sending = true, error = null) }
            try {
                val sent = chat.sendVoice(conv, file, secs)
                addMessage(sent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            } finally {
                file.delete()
                _ui.update { it.copy(sending = false) }
            }
        }
    }

    // ---------------------------------------------------------------- safety

    /** Stars and pins of this chat (a failure just leaves the old ones). */
    private fun loadExtras(conv: String) {
        viewModelScope.launch {
            try {
                val st = chat.starred(conv)
                val pn = chat.pins(conv)
                _ui.update { it.copy(starred = st, pins = pn) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setReply(m: ChatMessage?) = _ui.update { it.copy(replyTo = m) }

    fun toggleStar(m: ChatMessage) {
        val on = m.id !in _ui.value.starred
        _ui.update { it.copy(starred = if (on) it.starred + m.id else it.starred - m.id) }
        viewModelScope.launch {
            try {
                chat.star(m.id, on)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(starred = if (on) it.starred - m.id else it.starred + m.id, error = e.toUserMessage()) }
            }
        }
    }

    fun togglePin(m: ChatMessage) {
        val conv = _ui.value.convId ?: return
        val pinned = _ui.value.pins.any { it.messageId == m.id }
        viewModelScope.launch {
            try {
                if (pinned) chat.unpin(m.id) else chat.pin(m.id)
                _ui.update { it.copy(pins = chat.pins(conv), error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun unpin(messageId: Long) {
        val conv = _ui.value.convId ?: return
        viewModelScope.launch {
            try {
                chat.unpin(messageId)
                _ui.update { it.copy(pins = chat.pins(conv)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun loadForwardTargets() {
        viewModelScope.launch {
            try {
                val list = chat.chatList().filter { it.kind != "team" || it.teamId != null }
                _ui.update { it.copy(forwardTargets = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun closeForward() = _ui.update { it.copy(forwardTargets = null) }

    /** Sends a copy of the text of [m] to another chat. */
    fun forward(m: ChatMessage, target: com.egerony.app.data.model.ChatListItem) {
        val text = m.body?.takeIf { it.isNotBlank() } ?: return
        _ui.update { it.copy(forwardTargets = null) }
        act("Fariinta waa loo diray ${target.title}.") { chat.send(target.convId, text) }
    }

    private fun act(okMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(error = null, info = null) }
            try {
                block()
                _ui.update { it.copy(info = okMessage) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun report(m: ChatMessage, reason: String) {
        act("Mahadsanid. Fariinta waa la soo sheegay.") { chat.report(m.id, reason) }
    }

    /** Delete for everyone (sender, or the team chat owner). The other people lose it at once (realtime). */
    fun deleteMessage(m: ChatMessage) {
        val conv = _ui.value.convId ?: return
        act("Fariinta waa laga tirtiray qof walba.") {
            chat.deleteMessage(conv, m.id)
            _ui.update { s -> s.copy(messages = s.messages.filterNot { it.id == m.id }) }
        }
    }

    /** Delete for me: only this phone's owner stops seeing it. */
    fun hideMessage(m: ChatMessage) {
        val conv = _ui.value.convId ?: return
        act("Fariinta adiga ayaa laga tirtiray.") {
            chat.hideMessage(conv, m.id)
            _ui.update { s -> s.copy(messages = s.messages.filterNot { it.id == m.id }) }
        }
    }

    fun blockUser(userId: String) {
        act("Qofka waa la xiray. Fariimihiisa ma arki doontid.") {
            chat.block(userId)
            _ui.update { s -> s.copy(messages = s.messages.filterNot { it.senderId == userId }) }
        }
    }

    fun loadBlocked() {
        viewModelScope.launch {
            try {
                _ui.update { it.copy(blocked = chat.blocked()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    fun unblockUser(userId: String) {
        act("Qofka waa la furay.") {
            chat.unblock(userId)
            _ui.update { s -> s.copy(blocked = s.blocked.filterNot { it.userId == userId }, messages = emptyList()) }
            _ui.value.convId?.let { refresh(it) }
        }
    }

    // ---------------------------------------------------------------- images

    fun sendImage(uri: Uri) {
        val conv = _ui.value.convId ?: return
        if (_ui.value.sending) return
        viewModelScope.launch {
            _ui.update { it.copy(sending = true, error = null) }
            try {
                val img = ImagePrep.prepare(app, uri)
                addMessage(chat.sendImage(conv, img.bytes, img.width, img.height))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            } finally {
                _ui.update { it.copy(sending = false) }
            }
        }
    }

    private fun addMessage(sent: ChatMessage) {
        _ui.update {
            it.copy(messages = (listOf(sent) + it.messages).distinctBy { m -> m.id }.sortedByDescending { m -> m.id })
        }
    }

    suspend fun mediaFile(path: String): File = chat.mediaFile(path)

    fun showError(message: String) {
        _ui.update { it.copy(error = message) }
    }

    // ---------------------------------------------------------------- playback

    fun togglePlay(m: ChatMessage) {
        if (_ui.value.playingId == m.id) {
            stopPlayback()
            return
        }
        stopPlayback()
        val path = m.mediaPath ?: return
        playJob = viewModelScope.launch {
            try {
                val f = chat.mediaFile(path)
                val p = MediaPlayer()
                player = p
                p.setDataSource(f.absolutePath)
                p.prepare()
                p.setOnCompletionListener { stopPlayback() }
                _ui.update { it.copy(playingId = m.id, playPos = 0, playDur = p.duration) }
                p.start()
                while (isActive) {
                    delay(200)
                    val pos = try {
                        p.currentPosition
                    } catch (e: Exception) {
                        break
                    }
                    _ui.update { it.copy(playPos = pos) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stopPlayback()
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    private fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        player?.let {
            try {
                it.stop()
            } catch (_: Exception) {
            }
            it.release()
        }
        player = null
        _ui.update { it.copy(playingId = null, playPos = 0) }
    }

    override fun onCleared() {
        recorder.cancel()
        stopPlayback()
        super.onCleared()
    }

    companion object {
        fun factory(teamId: String?, convId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                ChatViewModel(app, app.container.sportRepository, app.container.chatRepository, teamId, convId)
            }
        }
    }
}
