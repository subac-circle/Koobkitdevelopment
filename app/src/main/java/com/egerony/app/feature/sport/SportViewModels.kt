package com.egerony.app.feature.sport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.PlayerInput
import com.egerony.app.data.model.SportTeam
import com.egerony.app.data.sport.SportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------------- My teams ----------------

class MyTeamsViewModel(private val repo: SportRepository) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<List<SportTeam>>(loading = true))
    val state: StateFlow<Loadable<List<SportTeam>>> = _state.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _member = MutableStateFlow<List<SportTeam>>(emptyList())
    val memberTeams: StateFlow<List<SportTeam>> = _member.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.myTeams() }
        viewModelScope.launch {
            try {
                _member.value = repo.memberTeams()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // keep what we have; the main list shows its own error
            }
        }
    }

    fun delete(teamId: String) {
        viewModelScope.launch {
            _message.value = null
            try {
                repo.deleteTeam(teamId)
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
                MyTeamsViewModel(app.container.sportRepository)
            }
        }
    }
}

// ---------------- Register team form ----------------

data class PlayerRow(val name: String = "", val position: String = "CM", val username: String = "")

data class RegisterTeamForm(
    val teamName: String = "",
    val coachName: String = "",
    val coachPhone: String = "",
    val players: List<PlayerRow> = defaultPlayers(),
    val captainIndex: Int = 0
) {
    companion object {
        const val MIN_PLAYERS = 11
        const val MAX_PLAYERS = 18

        // GK + 4 defenders + 4 midfielders + 2 forwards (a sensible 11 to start from)
        fun defaultPlayers(): List<PlayerRow> = listOf(
            "GK", "RB", "CB", "CB", "LB", "CM", "CM", "RM", "LM", "ST", "ST"
        ).map { PlayerRow(position = it) }
    }
}

data class RegisterTeamUi(
    val form: RegisterTeamForm = RegisterTeamForm(),
    val submitting: Boolean = false,
    val error: String? = null,
    val done: Boolean = false
)

class RegisterTeamViewModel(private val repo: SportRepository) : ViewModel() {

    private val _ui = MutableStateFlow(RegisterTeamUi())
    val ui: StateFlow<RegisterTeamUi> = _ui.asStateFlow()

    private fun editForm(block: (RegisterTeamForm) -> RegisterTeamForm) {
        _ui.update { it.copy(form = block(it.form), error = null) }
    }

    fun setTeamName(v: String) = editForm { it.copy(teamName = v) }
    fun setCoachName(v: String) = editForm { it.copy(coachName = v) }
    fun setCoachPhone(v: String) = editForm { it.copy(coachPhone = v) }

    fun setPlayerName(index: Int, v: String) = editForm { f ->
        f.copy(players = f.players.mapIndexed { i, p -> if (i == index) p.copy(name = v) else p })
    }

    fun setPlayerUsername(index: Int, v: String) = editForm { f ->
        val clean = v.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(20)
        f.copy(players = f.players.mapIndexed { i, p -> if (i == index) p.copy(username = clean) else p })
    }

    fun setPlayerPosition(index: Int, v: String) = editForm { f ->
        f.copy(players = f.players.mapIndexed { i, p -> if (i == index) p.copy(position = v) else p })
    }

    fun setCaptain(index: Int) = editForm { it.copy(captainIndex = index) }

    fun addPlayer() = editForm { f ->
        if (f.players.size >= RegisterTeamForm.MAX_PLAYERS) f
        else f.copy(players = f.players + PlayerRow())
    }

    fun removePlayer(index: Int) = editForm { f ->
        if (f.players.size <= RegisterTeamForm.MIN_PLAYERS) {
            f
        } else {
            val captain = when {
                f.captainIndex == index -> 0
                f.captainIndex > index -> f.captainIndex - 1
                else -> f.captainIndex
            }
            f.copy(players = f.players.filterIndexed { i, _ -> i != index }, captainIndex = captain)
        }
    }

    fun submit() {
        val f = _ui.value.form
        val error = validate(f)
        if (error != null) {
            _ui.update { it.copy(error = error) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(submitting = true, error = null) }
            try {
                repo.registerTeam(
                    name = f.teamName.trim(),
                    coachName = f.coachName.trim(),
                    coachPhone = f.coachPhone.trim(),
                    players = f.players.mapIndexed { i, p ->
                        PlayerInput(p.name.trim(), p.position, i == f.captainIndex, p.username.trim())
                    }
                )
                _ui.update { it.copy(submitting = false, done = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(submitting = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun consumeDone() {
        _ui.value = RegisterTeamUi()
    }

    private fun validate(f: RegisterTeamForm): String? {
        if (f.teamName.trim().length !in 2..60) return "Magaca kooxda waa inuu noqdaa 2 ilaa 60 xaraf."
        if (f.players.size < RegisterTeamForm.MIN_PLAYERS) return "Koox waa inay lahaato ugu yaraan 11 ciyaartoy."
        f.players.forEachIndexed { i, p ->
            if (p.name.trim().length !in 2..60) return "Ciyaartoyga ${i + 1}: geli magac sax ah (2-60 xaraf)."
        }
        f.players.forEachIndexed { i, p ->
            val u = p.username.trim()
            if (u.isNotEmpty() && !Regex("^[a-z0-9_]{3,20}$").matches(u)) {
                return "Ciyaartoyga ${i + 1}: username-ku waa inuu ahaadaa 3-20 xaraf (a-z, 0-9, _)."
            }
        }
        val used = f.players.map { it.username.trim() }.filter { it.isNotEmpty() }
        if (used.size != used.toSet().size) return "Username isku mid ah laba jeer lama geli karo."
        if (f.captainIndex !in f.players.indices) return "Dooro kabtanka."
        if (f.coachName.trim().length !in 2..60) return "Geli magaca tababaraha."
        val phone = f.coachPhone.trim()
        if (phone.length !in 5..20 || !phone.all { it.isDigit() || it == '+' || it == ' ' }) {
            return "Geli lambar taleefan sax ah (tusaale +252 61 234 5678)."
        }
        return null
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                RegisterTeamViewModel(app.container.sportRepository)
            }
        }
    }
}
