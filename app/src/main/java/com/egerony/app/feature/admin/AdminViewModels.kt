package com.egerony.app.feature.admin

import com.egerony.app.data.model.TournamentDetailsInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.admin.AdminRepository
import com.egerony.app.data.model.AdminTeam
import com.egerony.app.data.model.AdminUser
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.profile.AppRole
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminTournamentUi(
    val loading: Boolean = true,
    val acting: Boolean = false,
    val tournament: Tournament? = null,
    val bracket: List<BracketMatch> = emptyList(),
    val referees: List<AdminUser> = emptyList(),
    val error: String? = null,
    val info: String? = null,
    val deleted: Boolean = false
)

class AdminTournamentViewModel(
    private val tournamentId: String,
    private val tournaments: TournamentRepository,
    private val admin: AdminRepository,
    private val stats: com.egerony.app.data.stats.StatsRepository
) : ViewModel() {

    private val _ui = MutableStateFlow(AdminTournamentUi())
    val ui: StateFlow<AdminTournamentUi> = _ui.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.tournament == null, error = null) }
            try {
                val loaded = coroutineScope {
                    val t = async { tournaments.get(tournamentId) }
                    val b = async { tournaments.bracket(tournamentId) }
                    val r = async { admin.referees() }
                    Triple(t.await(), b.await(), r.await())
                }
                _ui.update {
                    it.copy(
                        loading = false,
                        tournament = loaded.first,
                        bracket = loaded.second,
                        referees = loaded.third
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun generateBracket() = act("Bracket-ka waa la sameeyay.") { admin.generateBracket(tournamentId) }

    /** One tap: the match is LIVE and both players get the "share your screen" notification. */
    fun startMatchNow(matchId: String) =
        act("Ciyaarta waa LIVE hadda. Labada ciyaartoy waa la ogeysiiyay inay wadaagaan shaashadda.") {
            admin.startMatchNow(matchId)
        }

    fun stopLive(matchId: String, reason: String) =
        act("LIVE-ka waa la joojiyay, ciyaartoygana waa la ogeysiiyay.") { stats.stopLive(matchId, reason) }

    fun startTournamentNow() =
        act("Tartanka waa bilaabmay. Labada ciyaartoy waa la ogeysiiyay inay wadaagaan shaashadda.") {
            admin.startTournamentNow(tournamentId)
        }

    /** Stop a running tournament: matches are cancelled and every player is notified. */
    fun cancel(reason: String) = act("Tartanka waa la joojiyay, ciyaartoygana waa la ogeysiiyay.") {
        admin.cancelTournament(tournamentId, reason)
    }

    fun edit(name: String, maxText: String, details: TournamentDetailsInput) {
        val n = name.trim()
        val max = maxText.trim().toIntOrNull()
        if (n.length !in 2..80 || max == null || max !in 2..1024) {
            _ui.update { it.copy(error = "Magaca (2-80 xaraf) iyo tirada (2-1024) hubi.", info = null) }
            return
        }
        act("Waa la kaydiyay.") { admin.updateTournament(tournamentId, n, max, details) }
    }

    fun schedule(matchId: String, isoTime: String, refereeId: String) =
        act("Ciyaarta waa la qorshaystay.") { admin.scheduleMatch(matchId, isoTime, refereeId) }

    fun delete() {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                admin.deleteTournament(tournamentId)
                _ui.update { it.copy(acting = false, deleted = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = ex.toUserMessage()) }
            }
        }
    }

    private fun act(successMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(acting = true, error = null, info = null) }
            try {
                block()
                _ui.update { it.copy(acting = false, info = successMessage) }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(acting = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        const val ARG = "tournamentId"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                AdminTournamentViewModel(
                    tournamentId = handle.get<String>(ARG).orEmpty(),
                    tournaments = app.container.tournamentRepository,
                    admin = app.container.adminRepository,
                    stats = app.container.statsRepository
                )
            }
        }
    }
}

class AdminUsersViewModel(private val admin: AdminRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<AdminUser>>(loading = true))
    val state: StateFlow<Loadable<List<AdminUser>>> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { admin.users() }
    }

    fun setBan(user: AdminUser, banned: Boolean, reason: String) {
        viewModelScope.launch {
            _message.value = null
            try {
                admin.setBan(user.id, banned, reason)
                _message.value = if (banned) "${user.name}: akoonka waa la xiray." else "${user.name}: akoonka waa la furay."
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _message.value = ex.toUserMessage()
            }
        }
    }

    fun setRole(user: AdminUser, role: AppRole) {
        viewModelScope.launch {
            _message.value = null
            try {
                admin.setRole(user.id, role)
                _message.value = "${user.name}: role waa la beddelay."
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _message.value = ex.toUserMessage()
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                AdminUsersViewModel(app.container.adminRepository)
            }
        }
    }
}

class AdminTeamsViewModel(private val admin: AdminRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<AdminTeam>>(loading = true))
    val state: StateFlow<Loadable<List<AdminTeam>>> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { admin.teams() }
    }

    fun update(team: AdminTeam, name: String, coachName: String, coachPhone: String) =
        run("${team.name}: waa la kaydiyay, tababaruhuna waa la ogeysiiyay.") {
            admin.updateTeam(team.id, name, coachName, coachPhone)
        }

    fun delete(team: AdminTeam, reason: String) =
        run("${team.name}: waa la tirtiray, xubnaha waa la ogeysiiyay.") {
            admin.deleteTeam(team.id, reason)
        }

    private fun run(success: String, block: suspend () -> Unit) {
        viewModelScope.launch {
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
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                AdminTeamsViewModel(app.container.adminRepository)
            }
        }
    }
}
