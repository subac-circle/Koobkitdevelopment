package com.egerony.app.feature.sport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.SportTeam
import com.egerony.app.data.sport.SportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ManageUi(
    val loading: Boolean = true,
    val team: SportTeam? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class ManageTeamViewModel(
    private val repo: SportRepository,
    private val teamId: String
) : ViewModel() {

    private val _ui = MutableStateFlow(ManageUi())
    val ui: StateFlow<ManageUi> = _ui.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.team == null, error = null) }
            try {
                val team = repo.teamById(teamId)
                if (team == null || team.ownerId != repo.currentUserId()) {
                    _ui.update { it.copy(loading = false, team = null, error = "Kooxda lama helin, ama ma aha tababaraha.") }
                } else {
                    _ui.update { it.copy(loading = false, team = team) }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    private fun act(okMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null, message = null) }
            try {
                block()
                val fresh = repo.teamById(teamId)
                _ui.update { it.copy(busy = false, team = fresh ?: it.team, message = okMessage) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(busy = false, error = ex.toUserMessage()) }
            }
        }
    }

    private fun validName(name: String): Boolean = name.trim().length in 2..60

    private fun validUsername(u: String): Boolean = u.isBlank() || Regex("^[a-z0-9_]{3,20}$").matches(u.trim())

    private fun fail(msg: String) {
        _ui.update { it.copy(error = msg, message = null) }
    }

    fun rename(name: String) {
        if (!validName(name)) return fail("Magaca kooxda waa inuu noqdaa 2 ilaa 60 xaraf.")
        act("Magaca waa la beddelay.") { repo.renameTeam(teamId, name.trim()) }
    }

    fun addPlayer(name: String, position: String, username: String) {
        if (!validName(name)) return fail("Geli magac sax ah (2-60 xaraf).")
        if (!validUsername(username)) return fail("Username-ku waa inuu ahaadaa 3-20 xaraf (a-z, 0-9, _).")
        act("Ciyaartoyga waa lagu daray.") { repo.addMember(teamId, name.trim(), position, username.trim()) }
    }

    fun updatePlayer(playerId: String, name: String, position: String, username: String) {
        if (!validName(name)) return fail("Geli magac sax ah (2-60 xaraf).")
        if (!validUsername(username)) return fail("Username-ku waa inuu ahaadaa 3-20 xaraf (a-z, 0-9, _).")
        act("Isbeddelka waa la kaydiyay.") { repo.updatePlayer(playerId, name.trim(), position, username.trim()) }
    }

    fun removePlayer(playerId: String) {
        act("Ciyaartoyga waa laga saaray.") { repo.removePlayer(playerId) }
    }

    fun makeCaptain(playerId: String) {
        act("Kabtanka waa la beddelay.") { repo.setCaptain(playerId) }
    }

    companion object {
        fun factory(teamId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                ManageTeamViewModel(app.container.sportRepository, teamId)
            }
        }
    }
}
