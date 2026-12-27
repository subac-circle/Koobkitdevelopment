package com.egerony.app.feature.creator

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.ui.thumbRes
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.chat.ChatRepository
import com.egerony.app.data.creator.CreatorProfile
import com.egerony.app.data.creator.CreatorRepository
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorUi(
    val loading: Boolean = true,
    val error: String? = null,
    val profile: CreatorProfile? = null,
    val tournaments: List<Tournament> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
    val openChat: String? = null
)

class CreatorViewModel(
    private val userId: String,
    private val repo: CreatorRepository,
    private val tournamentRepo: TournamentRepository,
    private val chatRepo: ChatRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(CreatorUi())
    val ui: StateFlow<CreatorUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.profile == null, error = null) }
            try {
                val (p, t) = coroutineScope {
                    val p = async { repo.profile(userId) }
                    val t = async { tournamentRepo.byCreator(userId) }
                    p.await() to t.await()
                }
                _ui.update { it.copy(loading = false, profile = p, tournaments = t) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun toggleFollow() {
        val p = _ui.value.profile ?: return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            try {
                if (p.iFollow) repo.unfollow(userId) else repo.follow(userId)
                _ui.update { it.copy(busy = false) }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(busy = false, message = ex.toUserMessage()) }
            }
        }
    }

    fun message() {
        val username = _ui.value.profile?.username ?: return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            try {
                val conv = chatRepo.openDm(username)
                _ui.update { it.copy(busy = false, openChat = conv) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(busy = false, message = ex.toUserMessage()) }
            }
        }
    }

    fun consumeChat() = _ui.update { it.copy(openChat = null) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                val handle: SavedStateHandle = createSavedStateHandle()
                CreatorViewModel(
                    userId = handle.get<String>("creatorId").orEmpty(),
                    repo = app.container.creatorRepository,
                    tournamentRepo = app.container.tournamentRepository,
                    chatRepo = app.container.chatRepository
                )
            }
        }
    }
}

@Composable
fun CreatorProfileScreen(
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFollows: (String, String) -> Unit = { _, _ -> },
    onOpenLeaderboard: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: CreatorViewModel = viewModel(factory = CreatorViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(ui.openChat) {
        ui.openChat?.let { viewModel.consumeChat(); onOpenChat(it) }
    }
    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = ui.profile?.username?.let { "@$it" } ?: "Profile", onBack = onBack)
        val p = ui.profile
        if (p == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = { viewModel.refresh() })
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(span = { GridItemSpan(3) }) { Header(p, ui, viewModel, onOpenFollows) }
            item(span = { GridItemSpan(3) }) {
                com.egerony.app.feature.progress.ProgressSection(
                    userId = p.id,
                    onOpenLeaderboard = onOpenLeaderboard,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            item(span = { GridItemSpan(3) }) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    com.egerony.app.feature.stats.HeadToHeadCard(otherId = p.id)
                    com.egerony.app.feature.stats.AchievementsSection(userId = p.id)
                }
            }
            if (ui.tournaments.isEmpty()) {
                item(span = { GridItemSpan(3) }) { EmptyHint("Wali tartan ma samayn.") }
            } else {
                items(ui.tournaments, key = { it.id }) { t -> VideoTile(t) { onOpenTournament(t.id) } }
            }
        }
    }
}

@Composable
private fun Header(p: CreatorProfile, ui: CreatorUi, vm: CreatorViewModel, onOpenFollows: (String, String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AvatarImage(p.avatarUrl, p.name, 96.dp)
        Spacer(Modifier.height(10.dp))
        Text(p.name, style = MaterialTheme.typography.titleLarge, color = EgTextPrimary, fontWeight = FontWeight.Bold)
        if (p.username != null) Text("@${p.username}", style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat(p.following, "Following") { onOpenFollows(p.id, "following") }
            Stat(p.followers, "Followers") { onOpenFollows(p.id, "followers") }
            Stat(p.tournaments, "Tartamo")
        }
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                if (p.iFollow) {
                    WideOutlinedButton(text = "Following", onClick = { if (!ui.busy) vm.toggleFollow() })
                } else {
                    WideButton(
                        text = if (p.followsMe) "Follow back" else "Follow",
                        onClick = { vm.toggleFollow() }, loading = ui.busy
                    )
                }
            }
            if (p.username != null) {
                Box(Modifier.weight(1f)) {
                    WideOutlinedButton(text = "Message", onClick = { if (!ui.busy) vm.message() })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        var showChallenge by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        var challengeSent by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        WideOutlinedButton(text = "\u2694\uFE0F Challenge", onClick = { showChallenge = true })
        if (challengeSent) {
            Spacer(Modifier.height(8.dp))
            FormMessage(error = null, info = "Challenge waa la diray. Waxaad ka heli doontaa jawaab Quick Match (Menu).")
        }
        if (showChallenge) {
            com.egerony.app.feature.duel.ChallengeDialog(
                userId = p.id, name = p.name,
                onDismiss = { showChallenge = false },
                onSent = { showChallenge = false; challengeSent = true }
            )
        }
        if (ui.message != null) {
            Spacer(Modifier.height(8.dp))
            FormMessage(error = ui.message, info = null)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Tartamada",
            style = MaterialTheme.typography.titleSmall, color = EgGreen, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp).background(EgGreen))
    }
}

@Composable
internal fun Stat(n: Int, label: String, onClick: (() -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp) else Modifier
    ) {
        Text(n.toString(), style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = EgTextMuted)
    }
}

@Composable
internal fun VideoTile(t: Tournament, onClick: () -> Unit) {
    Box(modifier = Modifier.aspectRatio(3f / 4f).clickable(onClick = onClick)) {
        Image(
            painter = painterResource(t.game.thumbRes()),
            contentDescription = t.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)) {
            Text(
                t.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text("▶ ${t.participantCount}", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        }
    }
}
