package com.egerony.app.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.model.ChatUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NewChatUi(
    val query: String = "",
    val results: List<ChatUser> = emptyList(),
    val searching: Boolean = false,
    /** True once a search finished, so "no one found" is not shown before the first answer. */
    val searched: Boolean = false,
    val opening: Boolean = false,
    val error: String? = null
)

class NewChatViewModel(private val repo: ChatRepository) : ViewModel() {
    private val _ui = MutableStateFlow(NewChatUi())
    val ui: StateFlow<NewChatUi> = _ui.asStateFlow()
    private var searchJob: Job? = null

    /** The username as typed, cleaned: no "@", lower case, no spaces around. */
    private fun clean(q: String) = q.trim().removePrefix("@").trim().lowercase()

    fun setQuery(v: String) {
        _ui.update { it.copy(query = v.take(40), error = null) }
        searchJob?.cancel()
        val q = clean(v)
        if (q.length < 2) {
            _ui.update { it.copy(results = emptyList(), searching = false, searched = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300) // wait until the typing pauses
            _ui.update { it.copy(searching = true) }
            try {
                val found = repo.findUsers(q)
                _ui.update { it.copy(results = found, searching = false, searched = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(searching = false, error = e.toUserMessage()) }
            }
        }
    }

    fun open(user: ChatUser, onOpened: (String) -> Unit) {
        if (_ui.value.opening) return
        viewModelScope.launch {
            _ui.update { it.copy(opening = true, error = null) }
            try {
                val conv = repo.openDm(user.username)
                _ui.update { it.copy(opening = false) }
                onOpened(conv)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message.orEmpty()
                val text = when {
                    "user unavailable" in m -> "Qofkan lama heli karo."
                    "user not found" in m -> "Username-kaas lama helin."
                    "cannot chat with yourself" in m -> "Naftaada chat uma furi kartid."
                    else -> e.toUserMessage()
                }
                _ui.update { it.copy(opening = false, error = text) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                NewChatViewModel(app.container.chatRepository)
            }
        }
    }
}

/** "Chat cusub": type a username (2+ letters), tap the person, the private chat opens. */
@Composable
fun NewChatScreen(
    onBack: () -> Unit,
    onOpened: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNewGroup: () -> Unit = {},
    onNewContact: () -> Unit = {},
    onNewStatus: () -> Unit = {},
    viewModel: NewChatViewModel = viewModel(factory = NewChatViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Chat cusub", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            EgTextField(
                value = ui.query,
                onValueChange = viewModel::setQuery,
                label = "Raadi username (ugu yaraan 2 xaraf)",
                imeAction = androidx.compose.ui.text.input.ImeAction.Search
            )
            FormMessage(ui.error, null)
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (ui.query.isBlank()) {
                item { ActionRow("\uD83D\uDC65", "Koox cusub (New group)", onNewGroup) }
                item { ActionRow("\uD83D\uDC64", "Contact cusub (New contact)", onNewContact) }
                item { ActionRow("\u25CE", "Status cusub (New status)", onNewStatus) }
            }
            items(ui.results, key = { it.userId }) { u ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !ui.opening) { viewModel.open(u, onOpened) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AvatarImage(url = u.avatarUrl, name = u.displayName, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = u.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "@${u.username}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
            }
            item {
                val hint = when {
                    ui.opening -> "Chat-ka waa la furayaa..."
                    ui.searching -> "Waa la raadinayaa..."
                    ui.searched && ui.results.isEmpty() -> "Qof lama helin. Hubi username-ka."
                    ui.query.isBlank() -> "Qor username-ka qofka aad rabto inaad la hadasho."
                    else -> ""
                }
                if (hint.isNotEmpty()) {
                    Text(
                        text = hint,
                        color = EgTextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionRow(icon: String, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(46.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(com.egerony.app.core.theme.EgGreen),
            contentAlignment = Alignment.Center
        ) { Text(icon, fontSize = 20.sp, color = com.egerony.app.core.theme.EgBackground) }
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
    }
}
