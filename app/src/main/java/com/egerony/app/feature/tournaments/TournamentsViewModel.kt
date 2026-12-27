package com.egerony.app.feature.tournaments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.match.MatchRepository
import com.egerony.app.data.model.FinishedMatch
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.tournament.TournamentRepository
import com.egerony.app.feature.organizer.organizerError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TournamentsViewModel(
    private val repo: TournamentRepository,
    private val matchRepo: MatchRepository,
    private val liveRepo: com.egerony.app.data.live.LiveRepository
) : ViewModel() {

    /** Ids of the tournaments that have a match LIVE now (card state "LIVE"). Empty on any error. */
    private val _liveIds = MutableStateFlow<Set<String>>(emptySet())
    val liveIds: StateFlow<Set<String>> = _liveIds.asStateFlow()

    fun refreshLive() {
        viewModelScope.launch {
            try {
                _liveIds.value = liveRepo.liveTournamentIds()
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
            }
        }
    }


    private val _state = MutableStateFlow(Loadable<List<Tournament>>(loading = true))
    val state: StateFlow<Loadable<List<Tournament>>> = _state.asStateFlow()

    /** Finished matches of everybody (Dhammaaday view). */
    private val _history = MutableStateFlow(Loadable<List<FinishedMatch>>(loading = true))
    val history: StateFlow<Loadable<List<FinishedMatch>>> = _history.asStateFlow()

    /** Tournaments I organize (Tartamadayda). */
    private val _mine = MutableStateFlow(Loadable<List<Tournament>>(loading = true))
    val mine: StateFlow<Loadable<List<Tournament>>> = _mine.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun refreshMine() {
        viewModelScope.loadInto(_mine) { repo.organized() }
    }

    /** Stop my own tournament, then reload both lists. */
    fun cancelMine(id: String) {
        viewModelScope.launch {
            _actionError.value = null
            try {
                repo.organizerCancel(id)
                refreshMine()
                refresh(null)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _actionError.value = organizerError(ex)
            }
        }
    }

    /** Organizer: switch my tournament between public and private (link only). */
    fun setPrivate(id: String, makePrivate: Boolean) = runAction { repo.setVisibility(id, makePrivate) }

    /** "Delete for me": hidden from my lists only. */
    fun hideForMe(id: String) = runAction { repo.hideForMe(id) }

    /** "Delete anyone": the organizer removes it for everybody (an ongoing one is stopped first). */
    fun deleteForAll(id: String) = runAction { repo.deleteForAll(id) }

    private fun runAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            _actionError.value = null
            try {
                block()
                refreshMine()
                refresh(null)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _actionError.value = organizerError(ex)
            }
        }
    }

    fun clearActionError() { _actionError.value = null }

    fun refreshHistory() {
        viewModelScope.loadInto(_history) { matchRepo.matchHistory() }
    }

    /** [game] null = all games. */
    fun refresh(game: Game?) {
        viewModelScope.loadInto(_state) { repo.list(game) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                TournamentsViewModel(app.container.tournamentRepository, app.container.matchRepository, app.container.liveRepository)
            }
        }
    }
}
