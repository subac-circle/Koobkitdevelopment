package com.egerony.app.feature.tournaments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FinishedTournamentCard
import com.egerony.app.data.model.TournamentCard
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LiveBadge
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.RefreshBox
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.live.LiveRepository
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.tournament.TournamentRepository
import com.egerony.app.feature.organizer.organizerError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Menu > Tartamadayda: ONLY the tournaments I made or play in, in three parts. */
data class MyTournamentsUi(
    val loading: Boolean = true,
    val error: String? = null,
    val open: List<Tournament> = emptyList(),
    val ongoing: List<Tournament> = emptyList(),
    val finished: List<Tournament> = emptyList(),
    /** The ones I organize (I may edit / stop / delete them). */
    val organizedIds: Set<String> = emptySet(),
    /** Tournaments with a match LIVE right now (red LIVE mark). */
    val liveIds: Set<String> = emptySet(),
    /** Viewers watching right now, per live tournament (null = unknown). */
    val liveViewers: Map<String, Int?> = emptyMap(),
    /** Numbers of the finished tournaments' cards (tournament id -> card). */
    val cards: Map<String, TournamentCard> = emptyMap(),
    val actionError: String? = null
)

class MyTournamentsViewModel(
    private val repo: TournamentRepository,
    private val live: LiveRepository
) : ViewModel() {
    private val _ui = MutableStateFlow(MyTournamentsUi())
    val ui: StateFlow<MyTournamentsUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                val (organized, all, liveIds) = coroutineScope {
                    val o = async { repo.organized() }
                    val a = async { repo.list(null) }
                    val l = async { live.liveTournaments() }
                    Triple(o.await(), a.await(), l.await())
                }
                // made by me OR joined by me
                val mine = (organized + all.filter { it.joinedByMe }).distinctBy { it.id }
                _ui.update {
                    it.copy(
                        loading = false,
                        error = null,
                        open = mine.filter { t -> t.status == TournamentStatus.OPEN },
                        ongoing = mine.filter { t -> t.status == TournamentStatus.ONGOING },
                        finished = mine.filter { t -> t.status == TournamentStatus.FINISHED },
                        organizedIds = organized.map { t -> t.id }.toSet(),
                        liveIds = liveIds.keys,
                        liveViewers = liveIds
                    )
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun loadCards(ids: List<String>) {
        val missing = ids.filter { it !in _ui.value.cards }.take(40)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val loaded = repo.cards(missing)
            _ui.update { it.copy(cards = it.cards + loaded) }
        }
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(actionError = null) }
            try {
                block()
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(actionError = organizerError(ex)) }
            }
        }
    }

    fun cancel(id: String) = run { repo.organizerCancel(id) }
    fun setPrivate(id: String, makePrivate: Boolean) = run { repo.setVisibility(id, makePrivate) }
    fun hideForMe(id: String) = run { repo.hideForMe(id) }
    fun deleteForAll(id: String) = run { repo.deleteForAll(id) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                MyTournamentsViewModel(app.container.tournamentRepository, app.container.liveRepository)
            }
        }
    }
}

@Composable
fun MyTournamentsScreen(
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyTournamentsViewModel = viewModel(factory = MyTournamentsViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var stopping by remember { mutableStateOf<Tournament?>(null) }
    var managing by remember { mutableStateOf<Tournament?>(null) }
    var deleting by remember { mutableStateOf<Tournament?>(null) }
    PollEffect(intervalMs = 20_000L) { viewModel.refresh() }
    LaunchedEffect(ui.finished.map { it.id }) { viewModel.loadCards(ui.finished.map { it.id }) }

    stopping?.let { t ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text("Jooji tartanka?") },
            text = { Text("\"${t.name}\" waa la joojin doonaa, ciyaaraha furanna waa la burin doonaa. Tan lama celin karo.") },
            confirmButton = { TextButton(onClick = { viewModel.cancel(t.id); stopping = null }) { Text("Haa, jooji") } },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text("Maya") } }
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete anyone?") },
            text = { Text("\"${t.name}\" waa laga tirtirayaa app-ka dhan, cidna ma arki karto. Haddii uu socdo marka hore waa la joojinayaa. Tan lama celin karo.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteForAll(t.id); deleting = null }) { Text("Haa, tirtir") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Maya") } }
        )
    }
    managing?.let { t ->
        val isMine = t.id in ui.organizedIds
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

    val shown = when (tab) {
        0 -> ui.open
        1 -> ui.ongoing
        else -> ui.finished
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Tartamadayda", onBack = onBack)
        RefreshBox(onRefresh = { viewModel.refresh() }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { WideButton(text = "+ Samee tartan cusub", onClick = onCreate) }
                item {
                    PillTabs(
                        items = listOf(
                            "Aan bilaaban (${ui.open.size})",
                            "Socdo (${ui.ongoing.size})",
                            "Dhamaaday (${ui.finished.size})"
                        ),
                        selected = tab,
                        onSelect = { tab = it }
                    )
                }
                if (ui.actionError != null) item { FormMessage(ui.actionError, null) }
                if (ui.loading || ui.error != null) {
                    item { LoadingOrError(ui.loading, ui.error, onRetry = { viewModel.refresh() }) }
                } else if (shown.isEmpty()) {
                    item {
                        EmptyHint(
                            when (tab) {
                                0 -> "Tartan aan bilaaban ma jiro. Samee mid, ama ku soo biir mid."
                                1 -> "Tartan socda ma jiro hadda."
                                else -> "Weli tartan dhamaaday ma jiro."
                            }
                        )
                    }
                } else {
                    items(shown, key = { t -> "mine-" + t.id }) { t ->
                        val organizer = t.id in ui.organizedIds
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box {
                                if (t.status == TournamentStatus.FINISHED) {
                                    FinishedTournamentCard(t, ui.cards[t.id], onClick = { onOpenTournament(t.id) })
                                } else {
                                    TournamentRow(t, onClick = { onOpenTournament(t.id) }, onLongClick = { managing = t })
                                }
                                if (t.id in ui.liveIds) {
                                    LiveBadge(Modifier.align(Alignment.TopStart).padding(10.dp), viewers = ui.liveViewers[t.id])
                                }
                            }
                            if (organizer) {
                                Text(
                                    text = if (t.organizerIsReferee) "Referee: adigaa" else "Referee: Koobkit",
                                    color = EgTextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (t.status == TournamentStatus.OPEN || t.status == TournamentStatus.ONGOING) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            }
        }
    }
}
