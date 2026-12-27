package com.egerony.app.feature.tournaments

import com.egerony.app.core.ui.REFRESH_MS
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.feature.posters.PosterKind
import com.egerony.app.feature.posters.TournamentPoster
import com.egerony.app.feature.posters.posterKind
import com.egerony.app.feature.posters.rememberPosters
import com.egerony.app.core.ui.RefreshBox
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCircleButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkEmptyState
import com.egerony.app.core.ui.KkLogoRow
import com.egerony.app.core.ui.KkSectionHeader
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.iconRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LastUpdatedHint
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SearchBar
import com.egerony.app.core.ui.matchesQuery
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.rememberOffline
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.feature.matches.CompletedMatchCard

/** 0 = all tournaments held in the app, 1 = the ones I organize, 2 = finished matches. */
private val viewLabels = listOf("Tartamada", "Tartamadayda", "Dhammaaday")
private val filterLabels = listOf("All") + Game.entries.map { it.title }
private val statusLabels = listOf("All", "LIVE", "Open", "Ongoing", "Finished")

@Composable
fun TournamentsScreen(
    onOpenTournament: (String) -> Unit,
    onOpenMenu: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialView: Int = 0,
    viewModel: TournamentsViewModel = viewModel(factory = TournamentsViewModel.Factory)
) {
    var selected by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var view by rememberSaveable { mutableStateOf(initialView) }
    var statusFilter by rememberSaveable { mutableStateOf(0) }
    var stopping by remember { mutableStateOf<Tournament?>(null) }
    var managing by remember { mutableStateOf<Tournament?>(null) }
    var deleting by remember { mutableStateOf<Tournament?>(null) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game: Game? = if (selected == 0) null else Game.entries[selected - 1]

    val historyState by viewModel.history.collectAsStateWithLifecycle()
    val mineState by viewModel.mine.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val liveIds by viewModel.liveIds.collectAsStateWithLifecycle()
    val posters = rememberPosters()

    PollEffect(intervalMs = REFRESH_MS) {
        viewModel.refreshLive()
        when (view) { 0 -> viewModel.refresh(game); 1 -> viewModel.refreshMine(); else -> viewModel.refreshHistory() }
    }
    LaunchedEffect(selected, view) {
        viewModel.refreshLive()
        when (view) {
            0 -> viewModel.refresh(game)
            1 -> viewModel.refreshMine()
            else -> viewModel.refreshHistory()
        }
    }

    val offline = rememberOffline()
    // All = open + running tournaments (LIVE first); Finished only under its own chip (the owner keeps them out of "All").
    val data = state.data
        ?.filter { t ->
            val st = tournamentKkStatus(t, liveIds)
            val inFilter = when (statusFilter) {
                1 -> st == KkStatus.LIVE
                2 -> st == KkStatus.OPEN
                3 -> st == KkStatus.ONGOING || st == KkStatus.LIVE
                4 -> st == KkStatus.FINISHED
                else -> st == KkStatus.LIVE || st == KkStatus.OPEN || st == KkStatus.ONGOING
            }
            inFilter && t.matchesQuery(query)
        }
        ?.sortedByDescending { if (it.id in liveIds) 1 else 0 }
    val heroItems = if (statusFilter == 0 && query.isBlank()) {
        data.orEmpty().filter { !it.isPrivate && it.status != TournamentStatus.FINISHED }.sortedWith(
            compareByDescending<Tournament> { if (it.id in liveIds) 1 else 0 }.thenByDescending { it.participantCount }
        ).take(3)
    } else emptyList()
    val mine = mineState.data.orEmpty().filter { (game == null || it.game == game) && it.matchesQuery(query) }
    val completed = historyState.data.orEmpty().filter { game == null || it.game == game }

    stopping?.let { t ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text("Jooji tartanka?") },
            text = { Text("\"${t.name}\" waa la joojin doonaa, ciyaaraha furanna waa la burin doonaa. Tan lama celin karo.") },
            confirmButton = {
                TextButton(onClick = { viewModel.cancelMine(t.id); stopping = null }) { Text("Haa, jooji") }
            },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text("Maya") } }
        )
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete anyone?") },
            text = {
                Text("\"${t.name}\" waa laga tirtirayaa app-ka dhan, cidna ma arki karto. Haddii uu socdo marka hore waa la joojinayaa. Tan lama celin karo.")
            },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteForAll(t.id); deleting = null }) { Text("Haa, tirtir") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Maya") } }
        )
    }
    managing?.let { t ->
        val isMine = t.organizerId != null && mineState.data.orEmpty().any { it.id == t.id }
        AlertDialog(
            onDismissRequest = { managing = null },
            title = { Text(t.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isMine) {
                        TextButton(onClick = { viewModel.setPrivate(t.id, !t.isPrivate); managing = null }) {
                            Text(if (t.isPrivate) "Ka dhig Public" else "Ka dhig Private (link keliya)")
                        }
                    }
                    TextButton(onClick = { viewModel.hideForMe(t.id); managing = null }) { Text("Delete for me") }
                    if (isMine) {
                        TextButton(onClick = { deleting = t; managing = null }) { Text("Delete anyone") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { managing = null }) { Text("Xidh") } }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(R.drawable.tourn_header_trophy),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp).size(130.dp)
            )
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KkLogoRow(modifier = Modifier.weight(1f), logoSize = 36.dp)
                    KkCircleButton(Icons.Filled.Menu, "Menu", onClick = onOpenMenu)
                }
                Spacer(Modifier.height(6.dp))
                Text("Tournaments", color = EgTextPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text("Compete \u2022 Win \u2022 Be the Champion", color = EgTextMuted, fontSize = 14.sp)
            }
        }
        RefreshBox(onRefresh = { posters.refresh(); when (view) { 0 -> viewModel.refresh(game); 1 -> viewModel.refreshMine(); else -> viewModel.refreshHistory() } }) {
LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SearchBar(value = query, onValueChange = { query = it }, placeholder = "Raadi tartan ama abaabule...") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filterLabels.size) { i ->
                        KkChip(
                            text = filterLabels[i],
                            selected = selected == i,
                            onClick = { selected = i },
                            leading = if (i == 0) null else ({
                                Image(
                                    painter = painterResource(Game.entries[i - 1].iconRes()),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(20.dp).clip(CircleShape)
                                )
                            })
                        )
                    }
                }
            }
            if (view == 0) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(statusLabels.size) { i ->
                            KkChip(text = statusLabels[i], selected = statusFilter == i, onClick = { statusFilter = i })
                        }
                    }
                }
            }
            if (offline) {
                item {
                    LastUpdatedHint(
                        when (view) {
                            0 -> "tournaments:${game?.id ?: "all"}"
                            1 -> "tournaments:mine"
                            else -> "match_history"
                        }
                    )
                }
            }
            when (view) {
                0 -> {
                    if (data == null) {
                        item {
                            LoadingOrError(state.loading, state.error, onRetry = { viewModel.refresh(game) })
                        }
                    } else {
                        if (state.error != null) item { FormMessage(state.error, null) }
                        if (data.isEmpty()) {
                            item {
                                KkEmptyState(
                                    title = "Tartan lama helin",
                                    body = "Hadda ma jiro tartan ku habboon. Samee mid cusub oo casuun asxaabtaada.",
                                    ctaText = "Samee tartan",
                                    onCta = onCreate
                                )
                            }
                        } else {
                            if (heroItems.isNotEmpty()) {
                                item { TournamentHeroPager(heroItems, liveIds, onOpen = onOpenTournament) }
                            }
                            item { KkSectionHeader("\uD83D\uDD25 Popular Tournaments") }
                            items(data, key = { t -> t.id }) { t ->
                                val kind = posterKind(t, if (t.id in liveIds) posters.live[t.id] else null, null)
                                if (kind != PosterKind.NONE) {
                                    TournamentPoster(t, kind, posters, null, onOpen = { onOpenTournament(t.id) }, onOpenResult = { onOpenTournament(t.id) })
                                } else TournamentListCard(
                                    t = t,
                                    status = tournamentKkStatus(t, liveIds),
                                    onClick = { onOpenTournament(t.id) },
                                    onLongClick = { managing = t }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    item { WideButton(text = "+ Samee tartan cusub", onClick = onCreate) }
                    if (actionError != null) item { FormMessage(actionError, null) }
                    if (mineState.data == null) {
                        item {
                            LoadingOrError(mineState.loading, mineState.error, onRetry = viewModel::refreshMine)
                        }
                    } else if (mine.isEmpty()) {
                        item { EmptyHint("Weli tartan ma aadan samayn. Riix badhanka kor ku yaal.") }
                    } else {
                        items(mine, key = { t -> "mine-" + t.id }) { t ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                TournamentRow(t, onClick = { onOpenTournament(t.id) }, onLongClick = { managing = t })
                                Text(
                                    text = if (t.organizerIsReferee) "Referee: adigaa" else "Referee: Koobkit",
                                    color = EgTextMuted,
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                                )
                                if (t.status == TournamentStatus.OPEN || t.status == TournamentStatus.ONGOING) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (t.status == TournamentStatus.OPEN) {
                                            OutlinedButton(onClick = { onEdit(t.id) }) { Text("Wax ka beddel") }
                                        }
                                        OutlinedButton(onClick = { stopping = t }) { Text("Jooji") }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (historyState.data == null) {
                        item {
                            LoadingOrError(historyState.loading, historyState.error, onRetry = viewModel::refreshHistory)
                        }
                    } else if (completed.isEmpty()) {
                        item { EmptyHint("Weli ciyaar dhammaaday ma jirto.") }
                    } else {
                        items(completed, key = { m -> m.id }) { m -> CompletedMatchCard(m) }
                    }
                }
            }
        }
}
        if (view == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .background(EgSurface)
                    .border(1.dp, EgGoldBorder, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("\uD83D\uDC51", fontSize = 28.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Create Your Own Tournament", color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Bring your community together", color = EgTextMuted, fontSize = 12.sp)
                }
                GoldButton("Create +", onClick = onCreate, height = 42.dp)
            }
        }
    }
}
