package com.egerony.app.feature.chat

import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import android.widget.Toast
import com.egerony.app.data.chat.ChatRepository
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.PrimaryButton
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.core.util.timeAgoSo
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ImagePrep
import com.egerony.app.data.status.StatusItem
import com.egerony.app.data.status.StatusPerson
import com.egerony.app.data.status.StatusRepository
import com.egerony.app.data.status.StatusViewer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** How long one status stays on screen in the viewer. */
private const val STATUS_SECONDS = 5

/** Background colours of a text status (hex, as stored in the database). */
private val StatusColors = listOf("#14663A", "#0B2A6B", "#6B1E8A", "#8A2B1E", "#1E6B6B", "#3B3B3B")

private fun statusColor(hex: String?): Color =
    try {
        Color(AndroidColor.parseColor(hex ?: StatusColors.first()))
    } catch (_: Exception) {
        Color(0xFF3A2A05)
    }

// ================================================================== tab list

class StatusViewModel(private val repo: StatusRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<StatusPerson>>(loading = true))
    val state: StateFlow<Loadable<List<StatusPerson>>> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.loadInto(_state) { StatusRepository.group(repo.feed()) }
    }

    fun setMuted(userId: String, muted: Boolean) {
        viewModelScope.launch {
            try {
                repo.setMuted(userId, muted)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            refresh()
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                StatusViewModel(app.container.statusRepository)
            }
        }
    }
}

/** A ring around a picture: green when there is something new to see, grey when everything was seen. */
@Composable
private fun StatusAvatar(url: String?, name: String, unseen: Boolean, size: androidx.compose.ui.unit.Dp = 54.dp) {
    val ring = if (unseen) EgGreen else EgOutline
    Box(
        modifier = Modifier
            .border(3.dp, ring, CircleShape)
            .padding(4.dp)
    ) {
        AvatarImage(url = url, name = name, size = size)
    }
}

@Composable
private fun PersonRow(person: StatusPerson, onOpen: () -> Unit, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusAvatar(person.avatarUrl, person.name, unseen = !person.allSeen && !person.isMuted)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                person.name,
                color = EgTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeAgoSo(person.latestAt) +
                    if (person.items.size > 1) "  \u2022  ${person.items.size} status" else "",
                color = EgTextMuted,
                fontSize = 13.sp
            )
        }
        Text(
            text = actionLabel,
            color = EgTextMuted,
            fontSize = 13.sp,
            modifier = Modifier
                .clickable(onClick = onAction)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
fun StatusTab(
    onBack: () -> Unit,
    onCompose: () -> Unit,
    onOpen: (String) -> Unit,
    viewModel: StatusViewModel = viewModel(factory = StatusViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val me by produceMyProfile()
    PollEffect(intervalMs = 45_000L) { viewModel.refresh() }

    val people = state.data.orEmpty()
    val mine = people.firstOrNull { it.isMine }
    val others = people.filter { !it.isMine && !it.isMuted }
    val mutedPeople = people.filter { !it.isMine && it.isMuted }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item { TabHeader("Status", onBack) }

            // my status
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(EgSurface)
                        .border(1.dp, EgOutline, RoundedCornerShape(16.dp))
                        .clickable { if (mine != null) onOpen(mine.userId) else onCompose() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        if (mine != null) {
                            StatusAvatar(mine.avatarUrl ?: me?.avatarUrl, mine.name, unseen = true)
                        } else {
                            AvatarImage(url = me?.avatarUrl, name = me?.displayName.orEmpty(), size = 58.dp)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(EgGreen)
                                .clickable(onClick = onCompose),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Add, "Ku dar status", tint = EgOnGreen, modifier = Modifier.size(17.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Status-kayga", color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (mine == null) {
                                "Ku dar status - wuxuu libdhayaa 24 saac kadib"
                            } else {
                                val seen = mine.items.sumOf { it.viewCount }
                                "${mine.items.size} status  \u2022  $seen daawasho  \u2022  " + timeAgoSo(mine.latestAt)
                            },
                            color = EgTextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Cusboonaysiinta dadka",
                    color = EgTextMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)
                )
            }

            if (state.data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (others.isEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        EmptyHint("Weli cidna status ma dhigin. Waxaad arkaysaa status-ka dadka aad la sheekaysato (chat gaar ah).")
                    }
                }
            } else {
                items(others, key = { it.userId }) { person ->
                    PersonRow(person, onOpen = { onOpen(person.userId) }, actionLabel = "Aamusi") {
                        viewModel.setMuted(person.userId, true)
                    }
                }
            }
            if (mutedPeople.isNotEmpty()) {
                item {
                    Text(
                        text = "Aamusan",
                        color = EgTextMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)
                    )
                }
                items(mutedPeople, key = { "m_" + it.userId }) { person ->
                    PersonRow(person, onOpen = { onOpen(person.userId) }, actionLabel = "Dib u fur") {
                        viewModel.setMuted(person.userId, false)
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        FloatingActionButton(
            onClick = onCompose,
            containerColor = EgGreen,
            contentColor = EgOnGreen,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) {
            Icon(Icons.Filled.Edit, contentDescription = "Status cusub")
        }
    }
}

// ================================================================== compose a status

class StatusComposeUi(
    /** 0 = text on a colour, 1 = photo */
    val mode: Int = 0,
    val text: String = "",
    val colorIndex: Int = 0,
    val photo: Uri? = null,
    val caption: String = "",
    val posting: Boolean = false,
    val error: String? = null
)

class StatusComposeViewModel(private val repo: StatusRepository) : ViewModel() {
    private val _ui = MutableStateFlow(StatusComposeUi())
    val ui: StateFlow<StatusComposeUi> = _ui.asStateFlow()

    private fun edit(f: (StatusComposeUi) -> StatusComposeUi) = _ui.update(f)

    private fun StatusComposeUi.copyWith(
        mode: Int = this.mode, text: String = this.text, colorIndex: Int = this.colorIndex,
        photo: Uri? = this.photo, caption: String = this.caption, posting: Boolean = this.posting,
        error: String? = null
    ) = StatusComposeUi(mode, text, colorIndex, photo, caption, posting, error)

    fun setMode(m: Int) = edit { it.copyWith(mode = m) }
    fun setText(v: String) = edit { it.copyWith(text = v.take(700)) }
    fun setColor(i: Int) = edit { it.copyWith(colorIndex = i) }
    fun setPhoto(uri: Uri?) = edit { it.copyWith(photo = uri) }
    fun setCaption(v: String) = edit { it.copyWith(caption = v.take(300)) }

    fun post(appContext: Context, onDone: () -> Unit) {
        val s = _ui.value
        if (s.posting) return
        if (s.mode == 0 && s.text.isBlank()) {
            edit { it.copyWith(error = "Qor wax status-ka ku jira.") }
            return
        }
        if (s.mode == 1 && s.photo == null) {
            edit { it.copyWith(error = "Dooro sawir marka hore.") }
            return
        }
        edit { it.copyWith(posting = true) }
        viewModelScope.launch {
            try {
                if (s.mode == 0) {
                    repo.postText(s.text.trim(), StatusColors[s.colorIndex.coerceIn(0, StatusColors.lastIndex)])
                } else {
                    val img = ImagePrep.prepare(appContext, s.photo!!)
                    repo.postImage(img.bytes, img.width, img.height, s.caption.trim())
                }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit { it.copyWith(posting = false, error = e.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                StatusComposeViewModel(app.container.statusRepository)
            }
        }
    }
}

@Composable
fun StatusComposeScreen(
    onBack: () -> Unit,
    onPosted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatusComposeViewModel = viewModel(factory = StatusComposeViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The system photo picker: no storage permission is needed, it works on Android 10 up to 17.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) viewModel.setPhoto(uri)
    }
    val openPicker = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(modifier = modifier.fillMaxSize().background(EgBackground)) {
        // top bar: close, Qoraal / Sawir, Dir
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.Close, "Xir", tint = EgTextPrimary)
            }
            ModeChip("Qoraal", ui.mode == 0) { viewModel.setMode(0) }
            Spacer(Modifier.width(8.dp))
            ModeChip("Sawir", ui.mode == 1) { viewModel.setMode(1) }
            Spacer(Modifier.weight(1f))
            PrimaryButton(
                text = if (ui.posting) "Waa la dirayaa..." else "Dir",
                onClick = { if (!ui.posting) viewModel.post(context.applicationContext, onPosted) }
            )
            Spacer(Modifier.width(12.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (ui.mode == 0) {
                Box(
                    modifier = Modifier.fillMaxSize().background(statusColor(StatusColors[ui.colorIndex])),
                    contentAlignment = Alignment.Center
                ) {
                    BasicTextField(
                        value = ui.text,
                        onValueChange = viewModel::setText,
                        textStyle = TextStyle(
                            color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (ui.text.isEmpty()) {
                                    Text(
                                        "Qor status-kaaga...",
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
            } else if (ui.photo == null) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Dooro sawir gallery-gaaga", color = EgTextMuted, fontSize = 15.sp)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(text = "Fur sawirada", onClick = { openPicker() })
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    AsyncImage(
                        model = ui.photo,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                            .padding(16.dp)
                    ) {
                        BasicTextField(
                            value = ui.caption,
                            onValueChange = viewModel::setCaption,
                            textStyle = TextStyle(color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center),
                            cursorBrush = SolidColor(Color.White),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                                    if (ui.caption.isEmpty()) {
                                        Text("Ku dar qoraal (ikhtiyaari)", color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp)
                                    }
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Beddel sawirka",
                            color = EgGreen,
                            fontSize = 14.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally).clickable { openPicker() }.padding(6.dp)
                        )
                    }
                }
            }
        }

        if (ui.error != null) FormMessage(ui.error, null, modifier = Modifier.padding(8.dp))
        if (ui.mode == 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
            ) {
                StatusColors.forEachIndexed { i, hex ->
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(statusColor(hex))
                            .border(if (i == ui.colorIndex) 3.dp else 1.dp, if (i == ui.colorIndex) Color.White else EgOutline, CircleShape)
                            .clickable { viewModel.setColor(i) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) EgGreen else EgSurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) EgOnGreen else EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ================================================================== viewer

class StatusViewerUi(
    val loading: Boolean = true,
    val person: StatusPerson? = null,
    /** index of the first status I have not seen yet (0 when all were seen) */
    val startIndex: Int = 0,
    val error: String? = null
)

class StatusViewerViewModel(
    private val repo: StatusRepository,
    private val chat: ChatRepository,
    private val userId: String
) : ViewModel() {
    private var dmId: String? = null

    private val _ui = MutableStateFlow(StatusViewerUi())
    val ui: StateFlow<StatusViewerUi> = _ui.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                val person = StatusRepository.group(repo.feed()).firstOrNull { it.userId == userId }
                val first = person?.items?.indexOfFirst { !it.seen } ?: -1
                _ui.value = StatusViewerUi(loading = false, person = person, startIndex = if (first >= 0) first else 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = StatusViewerUi(loading = false, error = e.toUserMessage())
            }
        }
    }

    fun markSeen(item: StatusItem) {
        if (item.isMine || item.seen) return
        viewModelScope.launch {
            try {
                repo.markSeen(item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun delete(item: StatusItem, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repo.delete(item.id)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private val _viewers = MutableStateFlow<List<StatusViewer>?>(null)
    /** null = the list is closed; otherwise the people who saw the status that was tapped. */
    val viewers: StateFlow<List<StatusViewer>?> = _viewers.asStateFlow()

    fun showViewers(item: StatusItem) {
        _viewers.value = emptyList()
        viewModelScope.launch {
            try {
                _viewers.value = repo.viewers(item.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _viewers.value = emptyList()
            }
        }
    }

    fun closeViewers() {
        _viewers.value = null
    }

    /** The first line of the chat message that tells the owner which status this answers. */
    private fun quote(item: StatusItem): String {
        val text = item.body.orEmpty().replace('\n', ' ').trim().let { if (it.length > 60) it.take(60) + "\u2026" else it }
        return if (item.kind == "image") {
            "\u21A9\uFE0F Status-kaaga: \uD83D\uDCF7 Sawir" + if (text.isNotEmpty()) ": $text" else ""
        } else {
            "\u21A9\uFE0F Status-kaaga: \u201C$text\u201D"
        }
    }

    /**
     * Answers a status in the private chat with its owner (the chat is created if it does not exist yet).
     * [onResult] gets null when it was sent, otherwise the error text.
     */
    fun reply(item: StatusItem, text: String, onResult: (String?) -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            try {
                val username = item.username ?: error("Lama helin magaca isticmaalaha.")
                val conv = dmId ?: chat.openDm(username).also { dmId = it }
                chat.send(conv, quote(item) + "\n" + clean.take(500))
                onResult(null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(e.toUserMessage())
            }
        }
    }

    suspend fun mediaFile(path: String): File = repo.mediaFile(path)
}

@Composable
fun StatusViewerScreen(userId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: StatusViewerViewModel = viewModel(
        key = "status_viewer_$userId",
        factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                StatusViewerViewModel(app.container.statusRepository, app.container.chatRepository, userId)
            }
        }
    )
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val person = ui.person
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        when {
            ui.loading -> Text("...", color = EgTextMuted, modifier = Modifier.align(Alignment.Center))
            person == null || person.items.isEmpty() -> Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(ui.error ?: "Status-kan wuu dhacay ama waa la tirtiray.", color = EgTextMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                PrimaryButton(text = "Dib u noqo", onClick = onBack)
            }
            else -> StatusPlayer(person, ui.startIndex, viewModel, onBack)
        }
    }
}

private sealed interface MediaState {
    data object Loading : MediaState
    class Ready(val file: File) : MediaState
    data object Failed : MediaState
}

@Composable
private fun StatusPlayer(person: StatusPerson, startIndex: Int, viewModel: StatusViewerViewModel, onBack: () -> Unit) {
    val statuses = person.items
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, statuses.lastIndex)) }
    val item = statuses[index.coerceIn(0, statuses.lastIndex)]

    // a photo is downloaded first; the 5 seconds start when it is ready
    val media by produceState<MediaState>(
        initialValue = if (item.kind == "image") MediaState.Loading else MediaState.Ready(File("")),
        key1 = item.id
    ) {
        val path = item.mediaPath
        value = if (item.kind != "image" || path == null) {
            MediaState.Ready(File(""))
        } else {
            try {
                MediaState.Ready(viewModel.mediaFile(path))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                MediaState.Failed
            }
        }
    }

    // hold a finger on the screen (or open the "who saw it" list) to pause
    var held by remember { mutableStateOf(false) }
    val viewers by viewModel.viewers.collectAsStateWithLifecycle()
    var replyFocused by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val paused = held || viewers != null || replyFocused

    val progress = remember(index) { Animatable(0f) }
    LaunchedEffect(index) { viewModel.markSeen(item) }
    LaunchedEffect(index, media, paused) {
        if (media is MediaState.Loading || paused) return@LaunchedEffect
        val remaining = ((1f - progress.value) * STATUS_SECONDS * 1000).toInt().coerceAtLeast(1)
        progress.animateTo(1f, tween(durationMillis = remaining, easing = LinearEasing))
        if (index < statuses.lastIndex) index += 1 else onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(index) {
                detectTapGestures(onPress = {
                    held = true
                    tryAwaitRelease()
                    held = false
                }, onTap = { offset ->
                    if (offset.x < size.width / 3f) {
                        if (index > 0) index -= 1
                    } else {
                        if (index < statuses.lastIndex) index += 1 else onBack()
                    }
                })
            }
    ) {
        // the status itself
        if (item.kind == "text") {
            Box(Modifier.fillMaxSize().background(statusColor(item.bgColor)), contentAlignment = Alignment.Center) {
                Text(
                    text = item.body.orEmpty(),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(28.dp)
                )
            }
        } else {
            when (val m = media) {
                is MediaState.Ready -> AsyncImage(
                    model = m.file,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                MediaState.Loading -> Text("...", color = EgTextMuted, modifier = Modifier.align(Alignment.Center))
                MediaState.Failed -> Text(
                    "Sawirka lama soo dejin karo.",
                    color = EgTextMuted,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            if (!item.body.isNullOrBlank()) {
                Text(
                    text = item.body,
                    color = Color.White,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (item.isMine) 0.dp else 112.dp)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        .padding(horizontal = 20.dp, vertical = 28.dp)
                )
            }
        }

        // reply bar (other people's statuses): quick reactions + a text box, sent to the owner's private chat
        if (!item.isMine) {
            val send: (String) -> Unit = { text ->
                if (!sending && text.isNotBlank()) {
                    sending = true
                    viewModel.reply(item, text) { error ->
                        sending = false
                        if (error == null) {
                            replyText = ""
                            focusManager.clearFocus()
                            Toast.makeText(context, "Jawaabta waa la diray \u2713", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDC4D", "\uD83D\uDD25", "\uD83D\uDE2E").forEach { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 26.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { send(emoji) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = replyText,
                        onValueChange = { replyText = it.take(500) },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { replyFocused = it.isFocused }
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0x66FFFFFF))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            Box {
                                if (replyText.isEmpty()) {
                                    Text("Jawaab status-kan...", color = Color(0xCCFFFFFF), fontSize = 16.sp)
                                }
                                inner()
                            }
                        }
                    )
                    if (replyText.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { send(replyText) },
                            modifier = Modifier.size(46.dp).clip(CircleShape).background(EgGreen)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Dir", tint = EgOnGreen)
                        }
                    }
                }
            }
        }

        // top: progress bars + who + when
        Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                statuses.forEachIndexed { i, _ ->
                    val fraction = when {
                        i < index -> 1f
                        i == index -> progress.value
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x55FFFFFF))
                    ) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Color.White))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, "Xir", tint = Color.White)
                }
                AvatarImage(url = person.avatarUrl, name = person.name, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (item.isMine) "Status-kayga" else person.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(timeAgoSo(item.createdAt), color = Color(0xCCFFFFFF), fontSize = 12.sp)
                }
                if (item.isMine) {
                    Text(
                        "\uD83D\uDC41 ${item.viewCount}",
                        color = Color.White,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clickable { viewModel.showViewers(item) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                    Text(
                        "Tir",
                        color = Color(0xFFFF7B7B),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { viewModel.delete(item, onBack) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    val list = viewers
    if (list != null) {
        AlertDialog(
            onDismissRequest = { viewModel.closeViewers() },
            title = { Text("Daawadayaasha (${list.size})") },
            text = {
                if (list.isEmpty()) {
                    Text("Weli cidna ma daawan.")
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(list, key = { it.userId }) { v ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarImage(url = v.avatarUrl, name = v.name, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(timeAgoSo(v.viewedAt), fontSize = 12.sp, color = EgTextMuted)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Text(
                    "Xir",
                    color = EgGreen,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { viewModel.closeViewers() }.padding(10.dp)
                )
            }
        )
    }
}
