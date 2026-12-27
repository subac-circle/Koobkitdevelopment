package com.egerony.app.feature.creator

import com.egerony.app.core.ui.RefreshBox
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCircleButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.egerony.app.core.ui.LiveBadge
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.data.model.TournamentStatus
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.creator.CreatorProfile
import com.egerony.app.data.creator.CreatorRepository
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MyProfileUi(
    val loading: Boolean = true,
    val error: String? = null,
    val profile: CreatorProfile? = null,
    val tournaments: List<Tournament> = emptyList(),
    /** Tournaments (of mine) that have a match LIVE right now. */
    val liveIds: Set<String> = emptySet(),
    val liveViewers: Map<String, Int?> = emptyMap(),
    /** KoobKit ID (890...) and my record: real data from my finished matches. */
    val koobId: String = "",
    val played: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val recent: List<com.egerony.app.data.model.FinishedMatch> = emptyList()
) {
    val winRate: Int get() = if (wins + losses == 0) 0 else wins * 100 / (wins + losses)
}

class MyProfileViewModel(
    private val myId: () -> String?,
    private val repo: CreatorRepository,
    private val tournamentRepo: TournamentRepository,
    private val liveRepo: com.egerony.app.data.live.LiveRepository,
    private val profileRepo: com.egerony.app.data.profile.ProfileRepository,
    private val matchRepo: com.egerony.app.data.match.MatchRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(MyProfileUi())
    val ui: StateFlow<MyProfileUi> = _ui.asStateFlow()

    fun refresh() {
        val id = myId() ?: return
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.profile == null, error = null) }
            try {
                val (p, t, live) = coroutineScope {
                    val p = async { repo.profile(id) }
                    val t = async { tournamentRepo.organized() }
                    val l = async { liveRepo.liveTournaments() }
                    Triple(p.await(), t.await(), l.await())
                }
                _ui.update { it.copy(loading = false, profile = p, tournaments = t, liveIds = live.keys, liveViewers = live) }
                try {
                    val kid = profileRepo.getMyProfile().koobId
                    _ui.update { it.copy(koobId = kid) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                try {
                    val mine = matchRepo.matchHistory().filter { it.isMine }
                    _ui.update {
                        it.copy(
                            played = mine.size,
                            wins = mine.count { m -> m.iWon },
                            losses = mine.count { m -> !m.iWon && m.winnerName != null },
                            recent = mine.take(3)
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                MyProfileViewModel(
                    myId = app.container.currentUserId,
                    repo = app.container.creatorRepository,
                    tournamentRepo = app.container.tournamentRepository,
                    liveRepo = app.container.liveRepository,
                    profileRepo = app.container.profileRepository,
                    matchRepo = app.container.matchRepository
                )
            }
        }
    }
}

/** The Profile tab: like a TikTok profile. Tartamo = the tournaments I made (where TikTok shows Likes). */
@Composable
fun MyProfileScreen(
    onOpenMenu: () -> Unit,
    onEdit: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onOpenFollows: (String, String) -> Unit,
    onCreateTournament: () -> Unit,
    onOpenLeaderboard: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: MyProfileViewModel = viewModel(factory = MyProfileViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // 0 = Aan bilaaban (open for joining), 1 = Socdo (started)
    var tab by remember { mutableStateOf(0) }
    PollEffect(intervalMs = 20_000L) { viewModel.refresh() }
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(modifier = modifier.fillMaxSize()) {
        val p = ui.profile
        if (p == null) {
            MainTopBar(title = "Profile", onMenu = onOpenMenu)
            LoadingOrError(ui.loading, ui.error, onRetry = { viewModel.refresh() })
            return@Column
        }
        RefreshBox(onRefresh = { viewModel.refresh() }) {
LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(span = { GridItemSpan(3) }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.egerony.app.R.drawable.profile_bg_crown),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                KkCircleButton(Icons.Filled.Menu, "Menu", onClick = onOpenMenu)
                                Text(
                                    "Profile", color = EgTextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                                )
                                KkCircleButton(Icons.Filled.Settings, "Beddel profile", onClick = onEdit)
                            }
                            Spacer(Modifier.height(10.dp))
                            Box {
                                AvatarImage(p.avatarUrl, p.name, 128.dp)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(38.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(EgBackground)
                                        .border(1.dp, EgGoldBorder, androidx.compose.foundation.shape.CircleShape)
                                        .clickable(onClick = onEdit),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("\uD83D\uDCF7", fontSize = 18.sp)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(p.name, color = EgTextPrimary, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                            if (p.username != null) Text("@${p.username}", color = EgTextMuted, fontSize = 17.sp)
                            if (ui.koobId.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "ID  ${ui.koobId}  \u2022  koobiyee",
                                    color = EgGreen,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .border(1.dp, EgGreen, RoundedCornerShape(22.dp))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(ui.koobId))
                                            android.widget.Toast.makeText(context, "ID-ga waa la koobiyeeyay.", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ProfileStat("\uD83D\uDC65", p.following, "Following", Modifier.weight(1f)) { onOpenFollows(p.id, "following") }
                            ProfileStat("\uD83D\uDC65", p.followers, "Followers", Modifier.weight(1f)) { onOpenFollows(p.id, "followers") }
                            ProfileStat("\uD83C\uDFC6", ui.tournaments.size, "Tournaments", Modifier.weight(1f), null)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DarkButton("Edit Profile", onClick = onEdit, modifier = Modifier.weight(1f), height = 52.dp)
                            GoldButton(
                                "Share Profile",
                                onClick = {
                                    val text = "KoobKit: ${p.name}" + (p.username?.let { " (@$it)" } ?: "") +
                                        (if (ui.koobId.isNotBlank()) " - ID ${ui.koobId}" else "")
                                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(
                                        android.content.Intent.createChooser(send, "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                height = 52.dp
                            )
                        }
                        com.egerony.app.feature.progress.ProgressSection(userId = null, onOpenLeaderboard = onOpenLeaderboard)
                        com.egerony.app.feature.stats.AchievementsSection(userId = null)
                        if (ui.played > 0) {
                            ProfileBox {
                                Text("\uD83D\uDCCA  Your Stats", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    StatCell("\uD83C\uDFC6", ui.wins.toString(), "Wins", Modifier.weight(1f))
                                    StatCell("\u2694\uFE0F", ui.losses.toString(), "Losses", Modifier.weight(1f))
                                    StatCell("\uD83C\uDFAF", "${ui.winRate}%", "Win Rate", Modifier.weight(1f))
                                }
                            }
                        }
                        if (ui.recent.isNotEmpty()) {
                            Text("\uD83D\uDD52  Recent Matches", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            ui.recent.forEach { m ->
                                ProfileBox {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            m.homeName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, modifier = Modifier.weight(1f)
                                        )
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
                                            Text("${m.homeScore ?: 0} - ${m.awayScore ?: 0}", color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                            Text(
                                                if (m.iWon) "Win" else if (m.winnerName != null) "Loss" else "-",
                                                color = if (m.iWon) EgSuccess else EgTextMuted,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Text(
                                            m.awayName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                    val openList = ui.tournaments.filter { it.status == TournamentStatus.OPEN }
                    val ongoingList = ui.tournaments.filter { it.status == TournamentStatus.ONGOING }
                    PillTabs(
                        items = listOf("Aan bilaaban (${openList.size})", "Socdo (${ongoingList.size})"),
                        selected = tab,
                        onSelect = { tab = it }
                    )
                    }
                }
            }
            val shown = ui.tournaments.filter {
                it.status == if (tab == 0) TournamentStatus.OPEN else TournamentStatus.ONGOING
            }
            if (shown.isEmpty()) {
                item(span = { GridItemSpan(3) }) {
                    Text(
                        if (tab == 0) "Tartan aan bilaaban ma jiro. Menu > Samee tartan." else "Tartan socda ma jiro hadda.",
                        color = EgTextMuted, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp)
                    )
                }
            } else {
                items(shown, key = { it.id }) { t ->
                    Box {
                        VideoTile(t) { onOpenTournament(t.id) }
                        if (t.id in ui.liveIds) LiveBadge(Modifier.align(Alignment.TopStart).padding(6.dp), viewers = ui.liveViewers[t.id])
                    }
                }
            }
        }
}
    }
}

@Composable
private fun ProfileBox(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, EgGoldBorder, RoundedCornerShape(20.dp))
            .background(EgSurface)
            .padding(14.dp),
        content = content
    )
}

@Composable
private fun ProfileStat(emoji: String, value: Int, label: String, modifier: Modifier, onClick: (() -> Unit)?) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, EgGoldBorder, RoundedCornerShape(18.dp))
            .background(EgSurface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(emoji, fontSize = 22.sp)
        Text(value.toString(), color = EgTextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun StatCell(emoji: String, value: String, label: String, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 22.sp)
        Text(value, color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 13.sp)
    }
}
