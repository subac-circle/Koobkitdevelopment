package com.egerony.app.feature.follow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.data.follow.Follow
import com.egerony.app.data.follow.FollowsStore
import kotlinx.coroutines.flow.StateFlow

class FollowsViewModel(private val store: FollowsStore) : ViewModel() {
    val items: StateFlow<List<Follow>> = store.items
    val error: StateFlow<String?> = store.error

    fun refresh() = store.refresh()
    fun toggle(type: String, refId: String, name: String, logo: String?) =
        store.toggle(type, refId, name, logo)
    fun remove(type: String, refId: String) = store.remove(type, refId)

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                FollowsViewModel(app.container.followsStore)
            }
        }
    }
}
