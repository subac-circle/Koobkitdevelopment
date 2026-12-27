package com.egerony.app.feature.live

import com.egerony.app.core.ui.REFRESH_MS
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGoldSoft
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkCircleButton
import com.egerony.app.core.ui.KkSectionHeader
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.KkStatusPill
import com.egerony.app.core.ui.RefreshBox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.egerony.app.core.ui.LiveBadge
import com.egerony.app.core.ui.thumbRes
import com.egerony.app.data.model.LiveGameMatch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LiveChip
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.SearchBar
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.model.Game
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow

class LiveGamesViewModel(
    private val repo: LiveRepository,
    private val tournamentRepo: com.egerony.app.data.tournament.TournamentRepository,
    private val duelRepo: com.egerony.app.data.duel.DuelRepository
) : ViewModel() {
    /** Open / running tournaments that start in the future, soonest first (the "Live Events" section). */
    private val _events = MutableStateFlow<List<com.egerony.app.data.model.Tournament>>(emptyList())
    val events: StateFlow<List<com.egerony.app.data.model.Tournament>> = _events.asStateFlow()

    fun refreshEvents() {
        viewModelScope.launch {
            try {
                val now = java.time.Instant.now()
                _events.value = tournamentRepo.list(null)
                    .filter { !it.isPrivate && it.status == com.egerony.app.data.model.TournamentStatus.OPEN }
                    .mapNotNull { t ->
                        val at = try { java.time.OffsetDateTime.parse(t.startsAt).toInstant() } catch (_: Exception) { null }
                        if (at != null && at.isAfter(now)) at to t else null
                    }
                    .sortedBy { it.first }
                    .map { it.second }
                    .take(3)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    /** Quick Match duels whose players are screen-sharing right now (own section of the Live tab). */
    private val _duels = MutableStateFlow<List<LiveGameMatch>>(emptyList())
    val duels: StateFlow<List<LiveGameMatch>> = _duels.asStateFlow()

    fun refreshDuels() {
        viewModelScope.launch {
            try {
                _duels.value = duelRepo.liveDuels().mapNotNull { d ->
                    Game.fromId(d.game)?.let {
                        LiveGameMatch(
                            id = d.matchId, tournamentName = "Quick Match", game = it, round = 1,
                            homeName = d.homeName, awayName = d.awayName, sharing = true,
                            homePhoto = d.homePhoto, awayPhoto = d.awayPhoto, isDuel = true
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // keep the last list
            }
        }
    }

    private val _state = MutableStateFlow(Loadable<List<LiveGameMatch>>(loading = true))
    val state: StateFlow<Loadable<List<LiveGameMatch>>> = _state.asStateFlow()

    /** Viewers watching each LIVE match right now (matchId -> number); a match is missing when unknown. */
    private val _viewers = MutableStateFlow<Map<String, Int>>(emptyMap())
    val viewers: StateFlow<Map<String, Int>> = _viewers.asStateFlow()

    fun refreshViewers() {
        val ids = _state.value.data.orEmpty().map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch { _viewers.value = repo.viewerCounts(ids) }
    }

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.liveGames() }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                LiveGamesViewModel(app.container.liveRepository, app.container.tournamentRepository, app.container.duelRepository)
            }
        }
    }
}

/** Live tab: a thumbnail ("A VS B") for every LIVE match you may see; tap one to open it. */
@Composable
fun LiveGamesScreen(
    onOpenMenu: () -> Unit,
    onOpenLive: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** A tournament with 2 or more LIVE matches opens a page that lists them (A vs B, C vs D...). */
    onOpenTournament: (String) -> Unit = {},
    onOpenTournaments: () -> Unit = {},
    onOpenTournamentDetail: (String) -> Unit = {},
    onOpenLiveSports: () -> Unit = {},
    viewModel: LiveGamesViewModel = viewModel(factory = LiveGamesViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val viewers by viewModel.viewers.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val duels by viewModel.duels.collectAsStateWithLifecycle()
    PollEffect(intervalMs = REFRESH_MS) { viewModel.refresh() }
    PollEffect(intervalMs = REFRESH_MS) { viewModel.refreshDuels() }
    PollEffect(intervalMs = 15_000L) { viewModel.refreshViewers() }
    PollEffect(intervalMs = 60_000L) { viewModel.refreshEvents() }

    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val data = state.data?.filter {
        q.isEmpty() || it.tournamentName.lowercase().contains(q) ||
            (it.homeName?.lowercase()?.contains(q) == true) || (it.awayName?.lowercase()?.contains(q) == true)
    }
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Live", color = EgTextPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .background(EgGoldSoft)
                    .border(1.dp, EgGoldBorder, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(EgGreen))
                Spacer(Modifier.width(6.dp))
                Text("Live", color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            KkCircleButton(Icons.Filled.Menu, "Menu", onClick = onOpenMenu)
        }
        RefreshBox(onRefresh = { viewModel.refresh(); viewModel.refreshEvents() }) {
LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SearchBar(value = query, onValueChange = { query = it }, placeholder = "Raadi tartan ama ciyaartoy...") }
            if (duels.isNotEmpty()) {
                item { KkSectionHeader("\u26A1 Quick Match LIVE") }
                items(duels, key = { d -> "duel-" + d.id }) { d ->
                    LiveMatchThumbnail(match = d, onClick = { onOpenLive(d.id) })
                }
            }
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (data.isEmpty() && duels.isEmpty()) {
                item { LiveEmptyHero(onOpenTournaments) }
            } else if (data.isNotEmpty()) {
                if (duels.isNotEmpty()) item { KkSectionHeader("\uD83C\uDFC6 Tartamada LIVE") }
                // one card per tournament: a single LIVE match opens straight away, several open a list
                val groups = data.groupBy { m -> m.tournamentId.ifEmpty { m.id } }.values.toList()
                items(groups, key = { g -> g.first().tournamentId.ifEmpty { g.first().id } }) { g ->
                    if (g.size == 1) {
                        LiveMatchThumbnail(match = g[0], onClick = { onOpenLive(g[0].id) }, viewers = viewers[g[0].id])
                    } else {
                        LiveTournamentCard(matches = g, onClick = { onOpenTournament(g[0].tournamentId) }, viewers = g.mapNotNull { viewers[it.id] }.takeIf { it.isNotEmpty() }?.sum())
                    }
                }
            }
            item { KkSectionHeader("\uD83D\uDD25 Live Events", action = "Dhammaan", onAction = onOpenTournaments) }
            if (events.isEmpty()) {
                item { Text("Weli ma jiro tartan LIVE ah oo la qorsheeyay.", color = EgTextMuted, fontSize = 14.sp) }
            } else {
                items(events, key = { t -> "ev-" + t.id }) { t -> LiveEventCard(t, onClick = { onOpenTournamentDetail(t.id) }) }
            }
            item { LiveSportsRow(onOpenLiveSports) }
        }
}
    }
}


/** One tournament with several matches LIVE together: game picture, red LIVE mark, name and the number of matches. */
@Composable
private fun LiveTournamentCard(matches: List<LiveGameMatch>, onClick: () -> Unit, viewers: Int? = null) {
    val first = matches.first()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(first.game.thumbRes()),
            contentDescription = first.tournamentName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
        )
        LiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp), viewers = viewers)
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(
                text = first.tournamentName,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${matches.size} kulan ayaa LIVE ah \u2022 taabo si aad u doorato",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp
            )
        }
    }
}

/** Page of ONE tournament with several LIVE matches: a thumbnail for every match (A vs B, C vs D...). */
@Composable
fun LiveTournamentScreen(
    tournamentId: String,
    onBack: () -> Unit,
    onOpenLive: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveGamesViewModel = viewModel(factory = LiveGamesViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val viewers by viewModel.viewers.collectAsStateWithLifecycle()
    PollEffect(intervalMs = REFRESH_MS) { viewModel.refresh() }
    PollEffect(intervalMs = 15_000L) { viewModel.refreshViewers() }
    val matches = state.data?.filter { it.tournamentId == tournamentId }
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = matches?.firstOrNull()?.tournamentName ?: "Live", onBack = onBack)
        RefreshBox(onRefresh = { viewModel.refresh() }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (matches == null) {
                    item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
                } else if (matches.isEmpty()) {
                    item { EmptyHint("Kulamada tartankan LIVE-ka way dhammaadeen.") }
                } else {
                    items(matches, key = { m -> m.id }) { m ->
                        LiveMatchThumbnail(match = m, onClick = { onOpenLive(m.id) }, viewers = viewers[m.id])
                    }
                }
            }
        }
    }
}


/** Empty state: the arena picture and a card that sends people to the tournaments. */
@Composable
private fun LiveEmptyHero(onOpenTournaments: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(
            painter = painterResource(com.egerony.app.R.drawable.live_empty_hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                .border(1.dp, EgGoldBorder, shape)
        )
        KkCard(glow = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("\uD83D\uDCE1  Hadda LIVE ma jiro", color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Arena-ku weli wuu sugayaa ciyaarta xigta. Raadi tartanaha kale ama sug LIVE cusub.",
                    color = EgTextMuted,
                    fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                GoldButton("Eeg Tartanada  \u203A", onClick = onOpenTournaments, leading = { Text("\uD83C\uDFC6", fontSize = 18.sp) })
            }
        }
    }
}

/** An upcoming tournament: trophy picture, NEXT LIVE mark, name and start time. */
@Composable
private fun LiveEventCard(t: com.egerony.app.data.model.Tournament, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(com.egerony.app.R.drawable.live_event_trophy),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(84.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KkStatusPill(KkStatus.LIVE, label = "NEXT LIVE")
            Text(t.name, color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("\uD83D\uDCC5 " + com.egerony.app.core.util.formatDateTime(t.startsAt), color = EgTextMuted, fontSize = 13.sp, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        DarkButton("View", onClick = onClick, height = 40.dp)
    }
}

/** Live Sports shortcut (the football live scores screen). */
@Composable
private fun LiveSportsRow(onOpen: () -> Unit) {
    KkCard(glow = true, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(EgGreen),
                contentAlignment = Alignment.Center
            ) { Text("\u25B6", color = com.egerony.app.core.theme.EgOnGreen, fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Live Sports", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("Daawo ciyaaraha tooska ah KoobKit", color = EgTextMuted, fontSize = 13.sp)
            }
            DarkButton("Daawo Hadda \u203A", onClick = onOpen, height = 40.dp)
        }
    }
}
