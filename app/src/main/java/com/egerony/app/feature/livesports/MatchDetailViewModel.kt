package com.egerony.app.feature.livesports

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
import com.egerony.app.data.livesports.LiveSportsRepository
import com.egerony.app.data.model.MatchDetail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MatchDetailViewModel(
    /** Route value like "eng.1_401879268"; the server id uses ':' instead of '_'. */
    matchKey: String,
    private val repo: LiveSportsRepository
) : ViewModel() {

    private val matchId = matchKey.replaceFirst('_', ':')

    private val _state = MutableStateFlow(Loadable<MatchDetail>(loading = true))
    val state: StateFlow<Loadable<MatchDetail>> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.matchDetail(matchId) }
    }

    companion object {
        const val ARG = "matchKey"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                MatchDetailViewModel(handle.get<String>(ARG).orEmpty(), app.container.liveSportsRepository)
            }
        }
    }
}
