package com.egerony.app.feature.livesports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.livesports.LiveSportsRepository
import com.egerony.app.data.model.LiveSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LiveSportsViewModel(private val repo: LiveSportsRepository) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<LiveSnapshot>(loading = true))
    val state: StateFlow<Loadable<LiveSnapshot>> = _state.asStateFlow()

    /** Fetches ALL leagues once; the league chips filter locally (fewer requests). */
    fun refresh() {
        viewModelScope.loadInto(_state) { repo.snapshot("all") }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                LiveSportsViewModel(app.container.liveSportsRepository)
            }
        }
    }
}
