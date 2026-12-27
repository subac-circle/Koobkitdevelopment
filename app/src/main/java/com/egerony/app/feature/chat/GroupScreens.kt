package com.egerony.app.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.model.ChatMember
import com.egerony.app.data.model.ChatUser
import com.egerony.app.data.sport.SportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Short Somali text for the errors the group functions can return. */
private fun groupError(e: Throwable): String {
    val m = e.message.orEmpty()
    return when {
        "no valid members" in m -> "Dadka la doortay lama ku dari karo kooxda."
        "too many groups" in m -> "Maanta kooxo badan ayaad samaysay. Isku day berri."
        "invalid title" in m -> "Magaca kooxda waa inuu ahaadaa 1 ilaa 80 xaraf."
        "forbidden" in m -> "Kaliya maamulaha (owner/admin) ayaa taas samayn kara."
        else -> e.toUserMessage()
    }
}

private fun cleanQuery(q: String) = q.trim().removePrefix("@").trim().lowercase()

// ================================================================== New group

data class NewGroupUi(
    val title: String = "",
    val query: String = "",
    val results: List<ChatUser> = emptyList(),
    val selected: List<ChatUser> = emptyList(),
    /** The people I already chat with (the main list to pick from). */
    val contacts: List<ChatUser> = emptyList(),
    val contactsLoading: Boolean = true,
    /** Only the creator and admins can send messages in this group. */
    val adminsOnly: Boolean = false,
    val searching: Boolean = false,
    val creating: Boolean = false,
    val error: String? = null
)

class NewGroupViewModel(private val repo: ChatRepository) : ViewModel() {
    private val _ui = MutableStateFlow(NewGroupUi())
    val ui: StateFlow<NewGroupUi> = _ui.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                val list = repo.contacts()
                _ui.update { it.copy(contacts = list, contactsLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _ui.update { it.copy(contactsLoading = false) }
            }
        }
    }

    fun setAdminsOnly(v: Boolean) = _ui.update { it.copy(adminsOnly = v) }

    fun setTitle(v: String) = _ui.update { it.copy(title = v.take(80), error = null) }

    fun setQuery(v: String) {
        _ui.update { it.copy(query = v.take(40), error = null) }
        searchJob?.cancel()
        val q = cleanQuery(v)
        if (q.length < 2) {
            _ui.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _ui.update { it.copy(searching = true) }
            try {
                val found = repo.findUsers(q)
                _ui.update { it.copy(results = found, searching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(searching = false, error = e.toUserMessage()) }
            }
        }
    }

    fun toggle(user: ChatUser) = _ui.update { s ->
        val has = s.selected.any { it.userId == user.userId }
        s.copy(selected = if (has) s.selected.filter { it.userId != user.userId } else s.selected + user, error = null)
    }

    fun create(onCreated: (String) -> Unit) {
        val s = _ui.value
        if (s.creating) return
        if (s.title.isBlank()) {
            _ui.update { it.copy(error = "Qor magaca kooxda.") }
            return
        }
        if (s.selected.isEmpty()) {
            _ui.update { it.copy(error = "Dooro ugu yaraan hal xubin.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(creating = true, error = null) }
            try {
                val conv = repo.createGroup(s.title.trim(), s.selected.map { it.userId }, s.adminsOnly)
                _ui.update { it.copy(creating = false) }
                onCreated(conv)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(creating = false, error = groupError(e)) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                NewGroupViewModel(app.container.chatRepository)
            }
        }
    }
}

/** "New group": the name, pick people from my contacts (one or many) or by username, optional "admins only", then Create. */
@Composable
fun NewGroupScreen(
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NewGroupViewModel = viewModel(factory = NewGroupViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val q = cleanQuery(ui.query)
    val shownContacts = remember(ui.contacts, q) {
        if (q.isEmpty()) ui.contacts
        else ui.contacts.filter { it.displayName.lowercase().contains(q) || it.username.lowercase().contains(q) }
    }
    val contactIds = remember(ui.contacts) { ui.contacts.map { it.userId }.toSet() }
    val others = remember(ui.results, contactIds) { ui.results.filter { it.userId !in contactIds } }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Koox cusub", onBack = onBack)
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EgTextField(value = ui.title, onValueChange = viewModel::setTitle, label = "Magaca kooxda")
                    SwitchRow(
                        title = "Kaliya admins ayaa fariin diri kara",
                        subtitle = "Qof kasta wuu akhrin karaa; kuwa kale ma diri karaan.",
                        checked = ui.adminsOnly,
                        onChange = viewModel::setAdminsOnly
                    )
                    if (ui.selected.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ui.selected, key = { it.userId }) { u ->
                                Text(
                                    text = "${u.displayName.ifBlank { u.username }}  \u2715",
                                    color = EgTextPrimary,
                                    fontSize = 14.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(EgSurfaceHigh)
                                        .clickable { viewModel.toggle(u) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    EgTextField(
                        value = ui.query,
                        onValueChange = viewModel::setQuery,
                        label = "Raadi contacts ama username",
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    )
                    FormMessage(ui.error, null)
                }
            }
            if (shownContacts.isNotEmpty()) {
                item { SectionLabel("Contacts-kaaga") }
                items(shownContacts, key = { "c_" + it.userId }) { u ->
                    val picked = ui.selected.any { it.userId == u.userId }
                    PersonRow(u.displayName, u.username, u.avatarUrl, onClick = { viewModel.toggle(u) }) {
                        if (picked) Icon(Icons.Filled.Check, "Waa la doortay", tint = EgGreen)
                    }
                }
            }
            if (others.isNotEmpty()) {
                item { SectionLabel("Qof kale (username)") }
                items(others, key = { "u_" + it.userId }) { u ->
                    val picked = ui.selected.any { it.userId == u.userId }
                    PersonRow(u.displayName, u.username, u.avatarUrl, onClick = { viewModel.toggle(u) }) {
                        if (picked) Icon(Icons.Filled.Check, "Waa la doortay", tint = EgGreen)
                    }
                }
            }
            if (!ui.contactsLoading && ui.contacts.isEmpty() && q.length < 2) {
                item {
                    Text(
                        text = "Weli contacts ma lihid. Qor username-ka qofka si aad u raadiso.",
                        color = EgTextMuted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        Box(modifier = Modifier.padding(16.dp)) {
            WideButton(
                text = "Samee kooxda (${ui.selected.size + 1} xubnood)",
                onClick = { viewModel.create(onCreated) },
                loading = ui.creating,
                enabled = ui.title.isNotBlank() && ui.selected.isNotEmpty()
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = EgTextMuted,
        fontSize = 14.sp,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp)
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = EgTextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = EgTextMuted, fontSize = 13.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PersonRow(
    name: String,
    username: String,
    avatar: String?,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(url = avatar, name = name.ifBlank { username }, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name.ifBlank { username },
                color = EgTextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text("@$username", color = EgTextMuted, fontSize = 13.sp, maxLines = 1)
        }
        trailing()
    }
}

// ================================================================== Group info

data class GroupInfoUi(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val title: String = "",
    val myId: String = "",
    val members: List<ChatMember> = emptyList(),
    val query: String = "",
    val results: List<ChatUser> = emptyList(),
    val contacts: List<ChatUser> = emptyList(),
    val sendMode: String = "all",
    val error: String? = null
) {
    val myRole: String get() = members.firstOrNull { it.userId == myId }?.role ?: "member"
    val canManage: Boolean get() = myRole == "owner" || myRole == "admin"
}

class GroupInfoViewModel(
    private val repo: ChatRepository,
    private val sport: SportRepository,
    private val convId: String
) : ViewModel() {
    private val _ui = MutableStateFlow(GroupInfoUi())
    val ui: StateFlow<GroupInfoUi> = _ui.asStateFlow()
    private var searchJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                val info = repo.convInfo(convId)
                val members = repo.members(convId, refreshProfiles = true)
                val contacts = try {
                    repo.contacts()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _ui.value.contacts
                }
                _ui.update {
                    it.copy(
                        loading = false,
                        title = info?.title ?: it.title,
                        sendMode = info?.sendMode ?: it.sendMode,
                        contacts = contacts,
                        myId = sport.currentUserId().orEmpty(),
                        members = members.sortedWith(compareBy<ChatMember>({ roleOrder(it.role) }, { it.name.lowercase() })),
                        error = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    private fun roleOrder(role: String) = when (role) {
        "owner" -> 0
        "admin" -> 1
        else -> 2
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                block()
                _ui.update { it.copy(busy = false) }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, error = groupError(e)) }
            }
        }
    }

    fun rename(title: String) = run { repo.groupRename(convId, title.trim()) }
    fun setAdmin(userId: String, admin: Boolean) = run { repo.groupSetAdmin(convId, userId, admin) }
    fun setAdminsOnly(on: Boolean) = run { repo.groupSetSendMode(convId, if (on) "admins" else "all") }
    fun remove(userId: String) = run { repo.groupRemove(convId, userId) }
    fun add(user: ChatUser) {
        _ui.update { it.copy(query = "", results = emptyList()) }
        run { repo.groupAdd(convId, listOf(user.userId)) }
    }

    fun leave(onLeft: () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                repo.groupLeave(convId)
                onLeft()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, error = groupError(e)) }
            }
        }
    }

    fun setQuery(v: String) {
        _ui.update { it.copy(query = v.take(40)) }
        searchJob?.cancel()
        val q = cleanQuery(v)
        if (q.length < 2) {
            _ui.update { it.copy(results = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            try {
                val have = _ui.value.members.map { it.userId }.toSet()
                val found = repo.findUsers(q).filter { it.userId !in have }
                _ui.update { it.copy(results = found) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            }
        }
    }

    companion object {
        fun factory(convId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                GroupInfoViewModel(app.container.chatRepository, app.container.sportRepository, convId)
            }
        }
    }
}

/** Group info: name (owner / admin can change it), members, add people, remove people, leave. */
@Composable
fun GroupInfoScreen(
    convId: String,
    onBack: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupInfoViewModel = viewModel(key = "group_$convId", factory = GroupInfoViewModel.factory(convId))
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ChatMember?>(null) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(convId) { viewModel.load() }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Macluumaadka kooxda", onBack = onBack)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AvatarImage(url = null, name = ui.title, size = 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ui.title.ifBlank { "Koox" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = EgTextPrimary
                        )
                        Text("${ui.members.size} xubnood", color = EgTextMuted)
                    }
                    if (ui.canManage) {
                        IconButton(onClick = { renaming = true }) {
                            Icon(Icons.Filled.Edit, "Magac beddel", tint = EgTextPrimary)
                        }
                    }
                }
            }
            item { Box(Modifier.padding(horizontal = 16.dp)) { FormMessage(ui.error, null) } }
            if (ui.canManage) {
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        SwitchRow(
                            title = "Kaliya admins ayaa fariin diri kara",
                            subtitle = "Xubnaha kale way akhrin karaan, ma diri karaan.",
                            checked = ui.sendMode == "admins",
                            onChange = viewModel::setAdminsOnly
                        )
                    }
                }
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        EgTextField(
                            value = ui.query,
                            onValueChange = viewModel::setQuery,
                            label = "Ku dar xubin: raadi contacts ama username",
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        )
                    }
                }
                // contacts that are not in the group yet (filtered by what is typed), then people found by username
                val q = cleanQuery(ui.query)
                val have = ui.members.map { it.userId }.toSet()
                val addable = ui.contacts.filter { c ->
                    c.userId !in have && (q.isEmpty() || c.displayName.lowercase().contains(q) || c.username.lowercase().contains(q))
                }
                val contactIds = ui.contacts.map { it.userId }.toSet()
                items(addable, key = { "addc_" + it.userId }) { u ->
                    PersonRow(u.displayName, u.username, u.avatarUrl, onClick = { viewModel.add(u) }) {
                        Icon(Icons.Filled.Add, "Ku dar", tint = EgGreen)
                    }
                }
                items(ui.results.filter { it.userId !in contactIds }, key = { "add_" + it.userId }) { u ->
                    PersonRow(u.displayName, u.username, u.avatarUrl, onClick = { viewModel.add(u) }) {
                        Icon(Icons.Filled.Add, "Ku dar", tint = EgGreen)
                    }
                }
            }
            item {
                Text(
                    text = "Xubnaha",
                    color = EgTextMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                )
            }
            items(ui.members, key = { it.userId }) { m ->
                val me = m.userId == ui.myId
                val canRemove = ui.canManage && !me && m.role != "owner" && !(ui.myRole == "admin" && m.role == "admin")
                PersonRow(
                    name = if (me) "${m.name} (adiga)" else m.name,
                    username = m.username,
                    avatar = m.avatarUrl,
                    onClick = {}
                ) {
                    if (m.role == "owner" || m.role == "admin") {
                        Text(
                            text = if (m.role == "owner") "Owner" else "Admin",
                            color = EgGreen,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(EgGreen.copy(alpha = 0.15f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (ui.myRole == "owner" && !me && m.role != "owner") {
                        TextButton(onClick = { viewModel.setAdmin(m.userId, m.role != "admin") }) {
                            Text(if (m.role == "admin") "Ka saar admin" else "Admin ka dhig", fontSize = 13.sp)
                        }
                    }
                    if (canRemove) {
                        TextButton(onClick = { removing = m }) { Text("Ka saar", color = EgLiveRed) }
                    }
                }
            }
            item {
                Box(modifier = Modifier.padding(16.dp)) {
                    WideOutlinedButton(text = "Ka bax kooxda", onClick = { leaving = true }, contentColor = EgLiveRed)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(ui.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Magaca kooxda") },
            text = { EgTextField(value = text, onValueChange = { text = it.take(80) }, label = "Magac") },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        renaming = false
                        viewModel.rename(text)
                    }
                ) { Text("Kaydi") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Jooji") } }
        )
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Ka saar ${m.name}?") },
            text = { Text("Kooxda ma arki doono fariimaha cusub.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    viewModel.remove(m.userId)
                }) { Text("Ka saar", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Jooji") } }
        )
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Ka bax kooxda?") },
            text = { Text("Ma arki doontid fariimaha kooxda. Haddii aad tahay owner, xubin kale ayaa noqonaysa owner.") },
            confirmButton = {
                TextButton(onClick = {
                    leaving = false
                    viewModel.leave(onLeft)
                }) { Text("Ka bax", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text("Jooji") } }
        )
    }
}
