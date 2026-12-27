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

data class LineupUi(
    val loading: Boolean = true,
    val error: String? = null,
    val team: SportTeam? = null,
    val formation: String = "4-4-2",
    /** player id -> spot on the pitch. Players not in this map are on the bench. */
    val pos: Map<String, Pt> = emptyMap(),
    val isCoach: Boolean = false,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val message: String? = null
)

class TeamLineupViewModel(
    private val repo: SportRepository,
    private val teamId: String
) : ViewModel() {

    private val _ui = MutableStateFlow(LineupUi())
    val ui: StateFlow<LineupUi> = _ui.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.team == null, error = null) }
            try {
                val team = repo.teamById(teamId)
                if (team == null) {
                    _ui.update { it.copy(loading = false, error = "Kooxda lama helin.") }
                    return@launch
                }
                val current = _ui.value
                if (current.team != null && current.dirty) {
                    // Keep the coach's unsaved edits; only refresh the roster data.
                    _ui.update { it.copy(loading = false, team = team, isCoach = team.ownerId == repo.currentUserId()) }
                    return@launch
                }
                val saved = team.players.filter { it.x != null && it.y != null }
                val pos: Map<String, Pt> = if (saved.isNotEmpty()) {
                    saved.associate { it.id to Pt(it.x!!, it.y!!) }
                } else {
                    autoLayout(defaultStarters(team.players), team.formation)
                }
                _ui.update {
                    it.copy(
                        loading = false,
                        team = team,
                        formation = team.formation,
                        pos = pos,
                        isCoach = team.ownerId == repo.currentUserId()
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun move(id: String, dx: Float, dy: Float) {
        _ui.update { s ->
            if (!s.isCoach) return@update s
            val p = s.pos[id] ?: return@update s
            val np = Pt((p.x + dx).coerceIn(0.06f, 0.94f), (p.y + dy).coerceIn(0.05f, 0.95f))
            s.copy(pos = s.pos + (id to np), dirty = true, message = null)
        }
    }

    fun setFormation(formation: String) {
        _ui.update { s ->
            if (!s.isCoach) return@update s
            val team = s.team ?: return@update s
            val starters = team.players.filter { s.pos.containsKey(it.id) }
            s.copy(formation = formation, pos = autoLayout(starters, formation), dirty = true, message = null)
        }
    }

    fun toBench(id: String) {
        _ui.update { s -> if (!s.isCoach) s else s.copy(pos = s.pos - id, dirty = true, message = null) }
    }

    /** Brings a bench player on; if [replaceId] is given they take that player's spot. */
    fun bringOn(id: String, replaceId: String?) {
        _ui.update { s ->
            if (!s.isCoach) return@update s
            val team = s.team ?: return@update s
            val player = team.players.firstOrNull { it.id == id } ?: return@update s
            val spot = replaceId?.let { s.pos[it] }
            when {
                replaceId != null && spot != null ->
                    s.copy(pos = (s.pos - replaceId) + (id to spot), dirty = true, message = null)
                s.pos.size < MAX_STARTERS ->
                    s.copy(pos = s.pos + (id to Pt(0.5f, defaultY(player.position))), dirty = true, message = null)
                else -> s
            }
        }
    }

    fun save() {
        val s = _ui.value
        val team = s.team ?: return
        if (!s.isCoach) return
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, message = null) }
            try {
                repo.saveLineup(
                    teamId = team.id,
                    formation = s.formation,
                    placements = team.players.map { p -> Triple(p.id, s.pos[p.id]?.x, s.pos[p.id]?.y) }
                )
                _ui.update { it.copy(saving = false, dirty = false, message = "Lineup-ka waa la kaydiyay.") }
                // Refresh the cached copy so the saved lineup shows next time (also offline).
                val fresh = try {
                    repo.teamById(teamId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (fresh != null) _ui.update { it.copy(team = fresh) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        fun factory(teamId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                TeamLineupViewModel(app.container.sportRepository, teamId)
            }
        }
    }
}
