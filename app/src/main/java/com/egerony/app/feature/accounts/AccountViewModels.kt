package com.egerony.app.feature.accounts

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.ImageUtil
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.account.GameAccountRepository
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.GameAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All my game accounts (used by the Profile tab and the game screens). */
class GameAccountsViewModel(private val repo: GameAccountRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<GameAccount>>(loading = true))
    val state: StateFlow<Loadable<List<GameAccount>>> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.myAccounts() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                GameAccountsViewModel(app.container.gameAccountRepository)
            }
        }
    }
}

data class GameAccountFormUi(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val existing: GameAccount? = null,
    val error: String? = null,
    val done: Boolean = false
)

/** Create / edit the account for one game. The game comes from the `gameId` route argument. */
class GameAccountFormViewModel(
    val game: Game?,
    private val repo: GameAccountRepository,
    private val resolver: ContentResolver
) : ViewModel() {

    private val _ui = MutableStateFlow(GameAccountFormUi())
    val ui: StateFlow<GameAccountFormUi> = _ui.asStateFlow()

    init {
        load()
    }

    private fun load() {
        val g = game
        if (g == null) {
            _ui.update { it.copy(loading = false, error = "Ciyaar aan la aqoon.") }
            return
        }
        viewModelScope.launch {
            try {
                val existing = repo.myAccounts().firstOrNull { it.game == g }
                _ui.update { it.copy(loading = false, existing = existing) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun save(name: String, phone: String, photoUri: Uri?) {
        val g = game ?: return
        val n = name.trim()
        val p = phone.trim().ifEmpty { null }
        if (n.length !in 2..40) {
            _ui.update { it.copy(error = "Magaca ${g.title} waa inuu noqdaa 2 ilaa 40 xaraf.") }
            return
        }
        if (p != null && p.length !in 5..20) {
            _ui.update { it.copy(error = "Lambarka waa inuu noqdaa 5 ilaa 20 xaraf.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            try {
                val bytes = photoUri?.let {
                    withContext(Dispatchers.IO) { ImageUtil.prepareJpeg(resolver, it) }
                }
                repo.save(g, n, p, bytes)
                _ui.update { it.copy(saving = false, done = true) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        const val ARG = "gameId"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                GameAccountFormViewModel(
                    game = Game.fromId(handle.get<String>(ARG)),
                    repo = app.container.gameAccountRepository,
                    resolver = app.contentResolver
                )
            }
        }
    }
}
