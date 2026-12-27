package com.egerony.app.feature.profile

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.util.ImageUtil
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.media.MediaRepository
import com.egerony.app.data.profile.Profile
import com.egerony.app.data.profile.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfileUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val uploadingAvatar: Boolean = false,
    val profile: Profile? = null,
    val error: String? = null,
    val info: String? = null
)

class ProfileViewModel(
    private val repo: ProfileRepository,
    private val media: MediaRepository,
    private val resolver: ContentResolver
) : ViewModel() {

    private val _ui = MutableStateFlow(ProfileUiState())
    val ui: StateFlow<ProfileUiState> = _ui.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.profile == null, error = null) }
            try {
                val p = repo.getMyProfile()
                _ui.update { it.copy(loading = false, profile = p) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun save(displayName: String, phone: String) {
        val name = displayName.trim()
        val phoneValue = phone.trim().ifEmpty { null }
        if (name.length < 2 || name.length > 60) {
            _ui.update { it.copy(error = "Magacu waa inuu u dhexeeyaa 2 ilaa 60 xaraf.", info = null) }
            return
        }
        if (phoneValue != null && phoneValue.length > 20) {
            _ui.update { it.copy(error = "Lambarka taleefanka aad buu u dheer yahay.", info = null) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.updateMyProfile(name, phoneValue)
                val p = repo.getMyProfile()
                _ui.update { it.copy(saving = false, profile = p, info = "Waa la kaydiyay.") }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun setUsername(raw: String) {
        val u = raw.trim().lowercase()
        if (!Regex("^[a-z0-9_]{3,20}$").matches(u)) {
            _ui.update { it.copy(error = "Username-ku waa inuu ahaadaa 3 ilaa 20 xaraf: a-z, 0-9 iyo _ kaliya.", info = null) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.setUsername(u)
                val p = repo.getMyProfile()
                _ui.update { it.copy(saving = false, profile = p, info = "Username-ka waa la beddelay.") }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun showInfo(message: String) {
        _ui.update { it.copy(info = message, error = null) }
    }

    fun uploadAvatar(uri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(uploadingAvatar = true, error = null, info = null) }
            try {
                val bytes = withContext(Dispatchers.IO) { ImageUtil.prepareJpeg(resolver, uri) }
                val url = media.upload("avatar.jpg", bytes)
                repo.updateAvatar(url)
                val p = repo.getMyProfile()
                _ui.update { it.copy(uploadingAvatar = false, profile = p, info = "Sawirka waa la beddelay.") }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(uploadingAvatar = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                ProfileViewModel(
                    app.container.profileRepository,
                    app.container.mediaRepository,
                    app.contentResolver
                )
            }
        }
    }
}
