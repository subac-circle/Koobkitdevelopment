package com.egerony.app.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.AppNotification
import com.egerony.app.data.notification.NotificationsStore
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** State of an action started from a notification (Block, Start now). */
data class NotificationAction(
    val busy: Boolean = false,
    val info: String? = null,
    val error: String? = null,
    /** Set when "Start now" worked: the LIVE match to open. */
    val startedMatchId: String? = null
)

class NotificationsViewModel(
    private val store: NotificationsStore,
    private val tournaments: TournamentRepository
) : ViewModel() {
    val items: StateFlow<List<AppNotification>> = store.items
    val loaded: StateFlow<Boolean> = store.loaded
    val error: StateFlow<String?> = store.error

    fun refresh() = store.refresh()
    fun markAllRead() = store.markAllRead()
    fun markRead(id: String) = store.markRead(id)
    fun setArchived(id: String, archived: Boolean) = store.setArchived(id, archived)
    fun delete(id: String) = store.delete(id)

    val message: StateFlow<String?> = store.message
    fun clearMessage() = store.clearMessage()
    fun markReadMany(ids: Set<String>) = store.markReadMany(ids)
    fun setArchivedMany(ids: Set<String>, archived: Boolean) = store.setArchivedMany(ids, archived)
    fun deleteMany(ids: Set<String>) = store.deleteMany(ids)

    private val _action = MutableStateFlow(NotificationAction())
    val action: StateFlow<NotificationAction> = _action.asStateFlow()

    /** Owner / Referee: remove this participant and block them from the tournament. */
    fun block(participantId: String) {
        viewModelScope.launch {
            _action.value = NotificationAction(busy = true)
            try {
                tournaments.blockParticipant(participantId)
                _action.value = NotificationAction(info = "Waa la xannibay oo tartanka waa laga saaray.")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _action.value = NotificationAction(error = ex.toUserMessage())
            }
        }
    }

    /** Owner / Referee: start the full tournament now; the LIVE match id comes back in [action]. */
    fun startNow(tournamentId: String) {
        viewModelScope.launch {
            _action.value = NotificationAction(busy = true)
            try {
                val matchId = tournaments.startNow(tournamentId)
                _action.value = NotificationAction(startedMatchId = matchId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _action.value = NotificationAction(error = ex.toUserMessage())
            }
        }
    }

    /** Organizer: accept / reject a join request straight from the notification. */
    fun respond(requestId: String, accept: Boolean) {
        viewModelScope.launch {
            _action.value = NotificationAction(busy = true)
            try {
                tournaments.respondRequest(requestId, accept)
                _action.value = NotificationAction(info = if (accept) "Waa la aqbalay. Ciyaartoygu wuu ogaysiisan yahay." else "Waa la diiday. Ciyaartoygu wuu ogaysiisan yahay.")
                store.refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _action.value = NotificationAction(error = ex.toUserMessage())
            }
        }
    }

    fun clearAction() {
        _action.update { NotificationAction() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                NotificationsViewModel(app.container.notificationsStore, app.container.tournamentRepository)
            }
        }
    }
}
