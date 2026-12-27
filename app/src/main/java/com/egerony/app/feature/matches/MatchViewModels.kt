package com.egerony.app.feature.matches

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.match.MatchRepository
import com.egerony.app.data.model.FinishedMatch
import com.egerony.app.data.model.MyMatch
import com.egerony.app.data.model.RefereeMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MyMatchesViewModel(private val repo: MatchRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<MyMatch>>(loading = true))
    val state: StateFlow<Loadable<List<MyMatch>>> = _state.asStateFlow()

    /** My finished matches (History tab). */
    private val _history = MutableStateFlow(Loadable<List<FinishedMatch>>(loading = true))
    val history: StateFlow<Loadable<List<FinishedMatch>>> = _history.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.myMatches() }
        viewModelScope.loadInto(_history) { repo.matchHistory().filter { it.isMine } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                MyMatchesViewModel(app.container.matchRepository)
            }
        }
    }
}

class RefereeViewModel(private val repo: MatchRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<RefereeMatch>>(loading = true))
    val state: StateFlow<Loadable<List<RefereeMatch>>> = _state.asStateFlow()

    private val _acting = MutableStateFlow(false)
    val acting: StateFlow<Boolean> = _acting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.refereeMatches() }
    }

    /** Goals written so far in the match whose result dialog is open (home, away); null = unknown. */
    private val _goals = MutableStateFlow<Pair<Int, Int>?>(null)
    val goals: StateFlow<Pair<Int, Int>?> = _goals.asStateFlow()

    fun loadGoals(matchId: String) {
        _goals.value = null
        viewModelScope.launch {
            try {
                _goals.value = repo.liveGoals(matchId)
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
            }
        }
    }

    fun start(matchId: String) = act("Ciyaarta waa bilaabatay (LIVE).") { repo.startMatch(matchId) }

    /** One tap: the player with more goals wins. A tie asks the referee to pick the winner. */
    fun finishByGoals(matchId: String) {
        viewModelScope.launch {
            _acting.value = true
            _message.value = null
            try {
                repo.finishByGoals(matchId)
                _message.value = "Ciyaarta waa dhammaatay: guuleystaha waa kan goolasha badan."
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _message.value = if (ex.message.orEmpty().contains("tie")) {
                    "Goalasha waa sinaa: dooro guuleystaha gacanta."
                } else {
                    ex.toUserMessage()
                }
            }
            _acting.value = false
        }
    }

    /** Remove a player (forfeit): the other one wins. */
    fun forfeit(matchId: String, loserId: String) =
        act("Ciyaartoygii waa laga saaray; kan kale wuu guuleystay.") { repo.forfeit(matchId, loserId) }

    fun publish(matchId: String, winnerId: String, home: Int?, away: Int?) =
        act("Natiijada waa la daabacay.") { repo.publishResult(matchId, winnerId, home, away) }

    private fun act(success: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _acting.value = true
            _message.value = null
            try {
                block()
                _message.value = success
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _message.value = ex.toUserMessage()
            }
            _acting.value = false
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                RefereeViewModel(app.container.matchRepository)
            }
        }
    }
}
