package com.egerony.app.feature.creator

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.SearchBar
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.creator.CreatorProfile
import com.egerony.app.data.creator.CreatorRepository
import com.egerony.app.data.creator.FollowPerson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FollowListUi(
    val loading: Boolean = true,
    val error: String? = null,
    val owner: CreatorProfile? = null,
    val following: List<FollowPerson> = emptyList(),
    val followers: List<FollowPerson> = emptyList(),
    val friends: List<FollowPerson> = emptyList(),
    val busyId: String? = null
)

class FollowListViewModel(
    private val userId: String,
    val myId: String?,
    val startTab: Int,
    private val repo: CreatorRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(FollowListUi())
    val ui: StateFlow<FollowListUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                val r = coroutineScope {
                    val p = async { repo.profile(userId) }
                    val a = async { repo.list(userId, "following") }
                    val b = async { repo.list(userId, "followers") }
                    val c = async { repo.list(userId, "friends") }
                    listOf(p.await(), a.await(), b.await(), c.await())
                }
                @Suppress("UNCHECKED_CAST")
                _ui.update {
                    it.copy(
                        loading = false, error = null, owner = r[0] as CreatorProfile,
                        following = r[1] as List<FollowPerson>, followers = r[2] as List<FollowPerson>,
                        friends = r[3] as List<FollowPerson>
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** Follow / Follow back, or unfollow (a "Friends" / "Following" button). */
    fun toggle(p: FollowPerson) {
        viewModelScope.launch {
            _ui.update { it.copy(busyId = p.id) }
            try {
                if (p.iFollow) repo.unfollow(p.id) else repo.follow(p.id)
                _ui.update { it.copy(busyId = null) }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(busyId = null, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                FollowListViewModel(
                    userId = handle.get<String>("creatorId").orEmpty(),
                    myId = app.container.currentUserId(),
                    startTab = when (handle.get<String>("tab")) { "followers" -> 1; "friends" -> 2; else -> 0 },
                    repo = app.container.creatorRepository
                )
            }
        }
    }
}

@Composable
fun FollowListScreen(
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FollowListViewModel = viewModel(factory = FollowListViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(viewModel.startTab) }
    var query by rememberSaveable { mutableStateOf("") }
    val owner = ui.owner

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = owner?.username ?: owner?.name ?: "", onBack = onBack)
        if (owner == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = { viewModel.refresh() })
            return@Column
        }
        val labels = listOf("Following ${owner.following}", "Followers ${owner.followers}", "Friends ${owner.friends}")
        val current = tab
        PillTabs(items = labels, selected = current, onSelect = { tab = it })
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            SearchBar(value = query, onValueChange = { query = it }, placeholder = "Raadi...")
            FormMessage(ui.error, null)
        }
        val all = when (current) { 0 -> ui.following; 1 -> ui.followers; else -> ui.friends }
        val q = query.trim().lowercase()
        val list = all.filter { q.isEmpty() || it.name.lowercase().contains(q) || (it.username?.lowercase()?.contains(q) == true) }
        if (list.isEmpty()) {
            EmptyHint(if (all.isEmpty()) "Cidna kuma jirto." else "Lama helin.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(list, key = { it.id }) { p ->
                    PersonRow(p, isMe = p.id == viewModel.myId, busy = ui.busyId == p.id,
                        onOpen = { onOpenUser(p.id) }, onToggle = { viewModel.toggle(p) })
                }
            }
        }
    }
}

@Composable
private fun PersonRow(p: FollowPerson, isMe: Boolean, busy: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(p.avatarUrl, p.name, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, color = EgTextPrimary, maxLines = 1)
            if (p.username != null) Text(p.username, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
        }
        if (!isMe) {
            val friends = p.iFollow && p.followsMe
            when {
                friends -> OutlinedButton(onClick = onToggle, enabled = !busy) { Text("Friends") }
                p.iFollow -> OutlinedButton(onClick = onToggle, enabled = !busy) { Text("Following") }
                p.followsMe -> Button(onClick = onToggle, enabled = !busy) { Text("Follow back") }
                else -> Button(onClick = onToggle, enabled = !busy) { Text("Follow") }
            }
        }
    }
}
