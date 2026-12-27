package com.egerony.app.feature.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateTournamentUi(
    val submitting: Boolean = false,
    val error: String? = null,
    val done: Boolean = false
)

class CreateTournamentViewModel(private val repo: TournamentRepository) : ViewModel() {

    private val _ui = MutableStateFlow(CreateTournamentUi())
    val ui: StateFlow<CreateTournamentUi> = _ui.asStateFlow()

    fun create(game: Game, name: String, countText: String, details: TournamentDetailsInput) {
        val n = name.trim()
        val count = countText.trim().toIntOrNull()
        if (n.length !in 2..80) {
            _ui.update { it.copy(error = "Magaca tartanka waa inuu noqdaa 2 ilaa 80 xaraf.") }
            return
        }
        val noun = if (game == Game.SPORT) "kooxaha" else "ciyaartoyda"
        if (count == null || count !in 1..1024) {
            _ui.update { it.copy(error = "Tirada $noun waa inay noqotaa 1 ilaa 1024.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(submitting = true, error = null) }
            try {
                repo.create(game, n, count, details)
                _ui.update { it.copy(submitting = false, done = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(submitting = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                CreateTournamentViewModel(app.container.tournamentRepository)
            }
        }
    }
}
