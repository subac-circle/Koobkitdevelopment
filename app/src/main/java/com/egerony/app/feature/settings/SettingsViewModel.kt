package com.egerony.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.data.notification.NotificationPrefs
import com.egerony.app.data.notification.NotificationPrefsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(private val repo: NotificationPrefsRepository) : ViewModel() {

    private val _prefs = MutableStateFlow(NotificationPrefs())
    val prefs: StateFlow<NotificationPrefs> = _prefs.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                _prefs.value = repo.load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "Dejinta lama soo qaadi karin. Hubi internet-ka."
            } finally {
                _loaded.value = true
            }
        }
    }

    /** Shows the change at once, saves it, and puts the old value back if saving fails. */
    fun change(update: (NotificationPrefs) -> NotificationPrefs) {
        val before = _prefs.value
        val after = update(before)
        _prefs.value = after
        _error.value = null
        viewModelScope.launch {
            try {
                repo.save(after)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _prefs.value = before
                _error.value = "Lama kaydin karin. Isku day mar kale."
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                SettingsViewModel(app.container.notificationPrefsRepository)
            }
        }
    }
}
