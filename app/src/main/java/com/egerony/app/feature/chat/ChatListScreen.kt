package com.egerony.app.feature.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.MoreVert
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkCircleButton
import com.egerony.app.core.ui.SearchBar
import com.egerony.app.core.ui.RefreshBox
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import com.egerony.app.R
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.model.ChatListItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class ChatListViewModel(private val repo: ChatRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<ChatListItem>>(loading = true))
    val state: StateFlow<Loadable<List<ChatListItem>>> = _state.asStateFlow()

    init {
        // paint the saved list at once; refresh() brings the fresh one
        viewModelScope.launch {
            repo.cachedChatList()?.let { saved ->
                if (_state.value.data == null) _state.value = Loadable(loading = true, data = saved)
            }
        }
    }

    private val _people = MutableStateFlow<List<com.egerony.app.data.model.ChatUser>>(emptyList())
    val people: StateFlow<List<com.egerony.app.data.model.ChatUser>> = _people.asStateFlow()

    /** Search box of the Chats tab: also finds people by username (2+ letters). */
    fun searchPeople(q: String) {
        val c = q.trim().removePrefix("@").lowercase()
        if (c.length < 2) {
            _people.value = emptyList()
            return
        }
        viewModelScope.launch {
            try {
                _people.value = repo.findUsers(c)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    suspend fun openDm(username: String): String = repo.openDm(username)

    suspend fun findAccount(q: String) = repo.findAccount(q)

    private val _requests = MutableStateFlow(0)
    val requests: StateFlow<Int> = _requests.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.chatList() }
        viewModelScope.launch {
            try {
                _requests.value = repo.requestsCount()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /** Menu "Mark all as read": every chat with unread messages. The badges clear at once, then the server is told. */
    fun markAllRead() {
        val rows = _state.value.data.orEmpty().filter { it.unread > 0 }
        if (rows.isEmpty()) return
        _state.value = _state.value.copy(data = _state.value.data?.map { it.copy(unread = 0) })
        viewModelScope.launch {
            rows.forEach {
                try {
                    repo.markRead(it.convId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            refresh()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                ChatListViewModel(app.container.chatRepository)
            }
        }
    }
}

/** The "Chats" tab: my private chats and team chats, newest first. Search, All / Unread / Groups, and the 3-dot menu. */
@Composable
fun ChatsTab(
    viewModel: ChatListViewModel,
    onBack: () -> Unit,
    onOpenChat: (ChatListItem) -> Unit,
    onNewChat: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRequests: () -> Unit = {},
    onOpenConversation: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requestCount by viewModel.requests.collectAsStateWithLifecycle()
    val people by viewModel.people.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current
    // refresh when the tab opens (also when coming back from a chat) and every 15 s while it is open
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refresh()
            delay(15_000)
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 unread, 2 groups
    var menuOpen by remember { mutableStateOf(false) }
    val data = state.data
    val shown = remember(data, query, filter) {
        val q = query.trim().lowercase()
        data?.filter { r ->
            (filter != 1 || r.unread > 0) &&
                (filter != 2 || r.kind == "team") &&
                (q.isEmpty() || r.title.lowercase().contains(q) || r.lastBody.orEmpty().lowercase().contains(q))
        }
    }
    val searching = query.isNotBlank()
    LaunchedEffect(query) {
        if (searching) {
            delay(300)
            viewModel.searchPeople(query)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ---- header (logo + KoobKit + 3-dot menu) ----
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.chat_logo_bubble),
                    contentDescription = "KoobKit",
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = EgTextPrimary)) { append("Koob") }
                        withStyle(androidx.compose.ui.text.SpanStyle(color = EgGreen)) { append("Kit") }
                    },
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                if (requestCount > 0) {
                    // incoming message requests: small icon at the top right with the count
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(com.egerony.app.core.theme.EgSurface)
                            .border(1.dp, com.egerony.app.core.theme.EgGoldBorder, CircleShape)
                            .clickable(onClick = onOpenRequests),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("\u2709\uFE0F", fontSize = 18.sp)
                        Text(
                            text = requestCount.toString(),
                            color = Color.Black,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(EgGreen)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Box {
                    KkCircleButton(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "Menu",
                        onClick = { menuOpen = true }
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("New group") }, onClick = {
                            menuOpen = false
                            onNewGroup()
                        })
                        DropdownMenuItem(text = { Text("Starred") }, onClick = {
                            menuOpen = false
                            Toast.makeText(context, "Fariimaha xiddigta (starred) dhawaan ayaa la furayaa", Toast.LENGTH_SHORT).show()
                        })
                        DropdownMenuItem(text = { Text("Mark all as read") }, onClick = {
                            menuOpen = false
                            viewModel.markAllRead()
                        })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = {
                            menuOpen = false
                            onOpenSettings()
                        })
                    }
                }
            }
            // ---- search (always visible) ----
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SearchBar(value = query, onValueChange = { query = it }, placeholder = "Raadi contact, fariin ama ID (890...)")
            }
            // ---- filters ----
            val unreadCount = data.orEmpty().count { it.unread > 0 }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "Unread", "Groups").forEachIndexed { i, label ->
                    KkChip(
                        text = label,
                        selected = filter == i,
                        onClick = { filter = i },
                        leading = if (i == 1 && unreadCount > 0) ({
                            Text(
                                unreadCount.toString(),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(CircleShape).background(EgSuccess).padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }) else null
                    )
                }
            }
            // ---- list ----
            RefreshBox(onRefresh = { viewModel.refresh() }) {
LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (requestCount > 0) {
                    item(key = "requests", contentType = "requests") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenRequests)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Codsiyada fariimaha",
                                color = EgTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = requestCount.toString(),
                                color = EgBackground,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(EgGreen)
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                if (shown == null) {
                    item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
                } else if (data.orEmpty().isEmpty()) {
                    item { ChatEmptyFooter() }
                } else if (shown.isEmpty()) {
                    if (!com.egerony.app.core.ui.looksLikeKoobId(query)) {
                        item { Box(Modifier.padding(16.dp)) { EmptyHint("Wax lama helin.") } }
                    }
                } else {
                    items(shown, key = { it.convId }, contentType = { "chat" }) { row ->
                        ChatRow(row, onClick = { onOpenChat(row) })
                    }
                    if (filter == 0 && query.isBlank()) item(key = "footer") { ChatEmptyFooter() }
                }
                if (com.egerony.app.core.ui.looksLikeKoobId(query)) {
                    item(key = "id_lookup") {
                        com.egerony.app.core.ui.AccountLookup(
                            query = query,
                            find = { viewModel.findAccount(it) },
                            onPick = { hit ->
                                scope.launch {
                                    try {
                                        onOpenConversation(viewModel.openDm(hit.username))
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Qofkan lama heli karo.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            notFound = "Number kan ma jiro.",
                            actionLabel = "Save",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                if (searching && query.trim().length >= 2) {
                    val known = data.orEmpty().map { it.title.lowercase() }.toSet()
                    val others = people.filter { it.displayName.lowercase() !in known }
                    if (others.isNotEmpty()) {
                        item(key = "people_head") {
                            Text(
                                "Dadka kale",
                                color = EgTextMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        items(others, key = { "u_" + it.userId }) { u ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            try {
                                                onOpenConversation(viewModel.openDm(u.username))
                                            } catch (e: kotlinx.coroutines.CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Qofkan lama heli karo.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarImage(url = u.avatarUrl, name = u.displayName, size = 46.dp)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(u.displayName, color = EgTextPrimary, fontWeight = FontWeight.Medium)
                                    Text("@${u.username}", color = EgTextMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
}
        }
        FloatingActionButton(
            onClick = onNewChat,
            containerColor = EgGreen,
            contentColor = EgOnGreen,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Chat cusub")
        }
    }
}

@Composable
private fun ChatEmptyFooter() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.chat_logo_bubble),
            contentDescription = null,
            modifier = Modifier.size(96.dp)
        )
        Text("Ku bilow wada hadal", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("Dooro qof ama group si aad fariin u dirtid", color = EgTextMuted, fontSize = 14.sp)
    }
}

@Composable
private fun ChatRow(row: ChatListItem, onClick: () -> Unit) {
    val unread = row.unread > 0
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .padding(3.dp)
        ) { AvatarImage(url = row.avatarUrl, name = row.title, size = 50.dp) }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary,
                    fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = listTime(row.lastAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (unread) EgGreen else EgTextMuted
                )
                Text("  \u203A", color = EgTextMuted, fontSize = 18.sp)
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = previewOf(row),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread) EgTextPrimary else EgTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (unread) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(min = 24.dp)
                            .height(24.dp)
                            .background(EgSuccess, CircleShape)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (row.unread > 99) "99+" else row.unread.toString(),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private fun previewOf(r: ChatListItem): String = when {
    r.lastKind == "image" -> "\uD83D\uDCF7 Sawir"
    r.lastKind == "voice" -> "\uD83C\uDFA4 Fariin cod"
    r.lastKind == "call" -> "\uD83D\uDCDE Wicitaan"
    r.lastKind == "file" -> "Fayl"
    !r.lastBody.isNullOrBlank() -> r.lastBody
    r.kind == "team" -> "Chat-ka kooxda"
    else -> ""
}

private val clockFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
private val dayFmt: DateTimeFormatter by lazy { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }

/** Today: the time; yesterday: "Shalay"; older: "12 Oct". */
private fun listTime(at: Instant?): String {
    if (at == null) return ""
    val zone = ZoneId.systemDefault()
    val d = at.atZone(zone)
    val today = LocalDate.now(zone)
    return when (d.toLocalDate()) {
        today -> d.format(clockFmt)
        today.minusDays(1) -> "Shalay"
        else -> d.format(dayFmt)
    }
}
