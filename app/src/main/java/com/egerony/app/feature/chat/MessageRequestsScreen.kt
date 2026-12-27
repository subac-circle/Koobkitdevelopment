package com.egerony.app.feature.chat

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
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.chat.MessageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MessageRequestsUi(
    val loading: Boolean = true,
    val error: String? = null,
    val items: List<MessageRequest> = emptyList(),
    val busyId: String? = null
)

class MessageRequestsViewModel(private val repo: ChatRepository) : ViewModel() {
    private val _ui = MutableStateFlow(MessageRequestsUi())
    val ui: StateFlow<MessageRequestsUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                val list = repo.requests()
                _ui.update { it.copy(loading = false, error = null, items = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    private fun act(convId: String, onDone: () -> Unit = {}, block: suspend () -> Unit) {
        if (_ui.value.busyId != null) return
        _ui.update { it.copy(busyId = convId, error = null) }
        viewModelScope.launch {
            try {
                block()
                _ui.update { s -> s.copy(busyId = null, items = s.items.filterNot { it.convId == convId }) }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busyId = null, error = e.toUserMessage()) }
            }
        }
    }

    private val _msgs = MutableStateFlow<List<com.egerony.app.data.chat.RequestMessage>>(emptyList())
    val msgs: StateFlow<List<com.egerony.app.data.chat.RequestMessage>> = _msgs.asStateFlow()

    /** Loads the (max 5) messages of one request for the detail dialog. */
    fun loadMessages(convId: String) {
        _msgs.value = emptyList()
        viewModelScope.launch {
            try {
                _msgs.value = repo.requestMessages(convId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // the first message of the row stays visible
            }
        }
    }

    /** "Add": saves my own name for him, accepts the request and opens the chat. */
    fun add(r: MessageRequest, first: String, last: String, onDone: () -> Unit) =
        act(r.convId, onDone) {
            repo.saveContact(r.username, first.trim(), last.trim())
            repo.acceptRequest(r.convId)
        }

    fun accept(convId: String, onDone: () -> Unit) = act(convId, onDone) { repo.acceptRequest(convId) }
    fun ignore(convId: String) = act(convId) { repo.ignoreRequest(convId) }
    fun block(convId: String) = act(convId) { repo.blockRequest(convId) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                MessageRequestsViewModel(app.container.chatRepository)
            }
        }
    }
}

/** Menu > Chat > "Codsiyada fariimaha": first messages from people who are not friends. Accept / Ignore / Block. */
@Composable
fun MessageRequestsScreen(
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MessageRequestsViewModel = viewModel(factory = MessageRequestsViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val msgs by viewModel.msgs.collectAsStateWithLifecycle()
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<MessageRequest?>(null) }
    var adding by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var first by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var last by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    open?.let { r ->
        val name = r.displayName?.takeIf { it.isNotBlank() } ?: r.username
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = null; adding = false },
            title = { Text(name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val list = msgs.ifEmpty { listOf(com.egerony.app.data.chat.RequestMessage(body = r.firstBody, kind = r.firstKind)) }
                    list.forEach { m ->
                        Text(
                            text = if (m.kind != null && m.kind != "text") "Wuxuu ku soo diray fayl" else m.body.orEmpty(),
                            color = EgTextPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )
                    }
                    if (adding) {
                        androidx.compose.material3.OutlinedTextField(
                            value = first, onValueChange = { first = it.take(40) }, label = { Text("Magac") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        androidx.compose.material3.OutlinedTextField(
                            value = last, onValueChange = { last = it.take(40) }, label = { Text("Last name") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                if (!adding) {
                    androidx.compose.material3.TextButton(onClick = { adding = true }) { Text("Add") }
                } else {
                    androidx.compose.material3.TextButton(
                        enabled = first.isNotBlank() && ui.busyId == null,
                        onClick = {
                            viewModel.add(r, first, last) { onOpenConversation(r.convId) }
                            open = null; adding = false; first = ""; last = ""
                        }
                    ) { Text("Save") }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.block(r.convId); open = null; adding = false }) { Text("Block") }
            }
        )
    }
    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Codsiyada fariimaha", onBack = onBack)
        FormMessage(error = ui.error, info = null)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (ui.loading) {
                item { LoadingOrError(true, null, onRetry = viewModel::refresh) }
            } else if (ui.items.isEmpty()) {
                item { EmptyHint("Codsi fariin ma jiro.") }
            } else {
                items(ui.items, key = { it.convId }) { r ->
                    val name = r.displayName?.takeIf { it.isNotBlank() } ?: r.username
                    val busy = ui.busyId == r.convId
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { open = r; adding = false; viewModel.loadMessages(r.convId) }
                        ) {
                            AvatarImage(url = r.avatarUrl, name = name, size = 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        r.firstKind != null && r.firstKind != "text" -> "Wuxuu ku soo diray fayl"
                                        else -> r.firstBody.orEmpty()
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.accept(r.convId) { onOpenConversation(r.convId) } },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text("Aqbal") }
                            OutlinedButton(
                                onClick = { viewModel.ignore(r.convId) },
                                enabled = !busy && r.status == "pending",
                                modifier = Modifier.weight(1f)
                            ) { Text("Iska dhaaf") }
                            OutlinedButton(
                                onClick = { viewModel.block(r.convId) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text("Block") }
                        }
                    }
                }
            }
        }
    }
}
