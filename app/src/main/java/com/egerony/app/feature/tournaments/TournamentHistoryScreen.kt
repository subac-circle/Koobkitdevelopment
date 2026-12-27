package com.egerony.app.feature.tournaments

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkInfoPill
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.KkStatusPill
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.util.formatDateTime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FinishedTournamentCard
import com.egerony.app.data.model.TournamentCard
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.RefreshBox
import com.egerony.app.core.ui.TournamentRow
import com.egerony.app.core.util.Loadable
import com.egerony.app.core.util.loadInto
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class TournamentHistoryViewModel(private val repo: TournamentRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<Tournament>>(loading = true))
    val state: StateFlow<Loadable<List<Tournament>>> = _state.asStateFlow()

    /** Numbers of the finished tournaments' cards (tournament id -> card). */
    private val _cards = MutableStateFlow<Map<String, TournamentCard>>(emptyMap())
    val cards: StateFlow<Map<String, TournamentCard>> = _cards.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.loadInto(_state) { repo.list(null) }
    }

    fun loadCards(ids: List<String>) {
        val missing = ids.filter { it !in _cards.value }.take(40)
        if (missing.isEmpty()) return
        viewModelScope.launch { _cards.update { it + repo.cards(missing) } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                TournamentHistoryViewModel(app.container.tournamentRepository)
            }
        }
    }
}

/**
 * Menu > History (black + gold): All = every tournament, Dhamaaday = finished ones. A finished tournament with a final
 * shows the final's score, the winner and the runner-up (real data from the tournament card).
 */
@Composable
fun TournamentHistoryScreen(
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    onExploreTournaments: () -> Unit = onBack,
    modifier: Modifier = Modifier,
    viewModel: TournamentHistoryViewModel = viewModel(factory = TournamentHistoryViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    val all = state.data.orEmpty()
    val finished = all.filter { it.status == TournamentStatus.FINISHED }
    val shown = if (tab == 0) all else finished
    LaunchedEffect(finished.map { it.id }) { viewModel.loadCards(finished.map { it.id }) }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(
            title = "History",
            onBack = onBack,
            trailing = {
                Text("\uD83D\uDD52", fontSize = 26.sp)
            }
        )
        RefreshBox(onRefresh = { viewModel.refresh() }) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        KkChip("All (${all.size})", tab == 0, { tab = 0 }, Modifier.weight(1f))
                        KkChip("Dhamaaday (${finished.size})", tab == 1, { tab = 1 }, Modifier.weight(1f))
                    }
                }
                if (state.data == null) {
                    item { LoadingOrError(state.loading, state.error, onRetry = { viewModel.refresh() }) }
                } else {
                    items(shown, key = { t -> "hist-" + t.id }) { t ->
                        HistoryCard(t, cards[t.id], onOpen = { onOpenTournament(t.id) })
                    }
                    item(key = "hist-end") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(R.drawable.history_empty_trophy),
                                contentDescription = null,
                                modifier = Modifier.size(190.dp)
                            )
                            Text("No More History", color = EgTextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Tartamadii hore iyo kulamadu halkan ayay ka muuqan doonaan.",
                                color = EgTextMuted,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            GoldButton("Explore Tournaments", onClick = onExploreTournaments, modifier = Modifier.fillMaxWidth(0.8f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(t: Tournament, card: TournamentCard?, onOpen: () -> Unit) {
    val context = LocalContext.current
    val done = t.status == TournamentStatus.FINISHED
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
            .background(EgSurface)
            .clickable(onClick = onOpen)
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(170.dp)) {
            Image(
                painter = painterResource(R.drawable.history_card_banner),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            KkStatusPill(
                if (done) KkStatus.COMPLETED else tournamentKkStatus(t, emptySet()),
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .clip(RoundedCornerShape(topEnd = 18.dp))
                    .background(EgGreen)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("\uD83C\uDFC6", fontSize = 16.sp)
                Spacer(Modifier.width(6.dp))
                Text("Tournament", color = EgOnGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        t.name.uppercase(),
                        color = EgTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(formatDateTime(t.startsAt), color = EgTextMuted, fontSize = 13.sp)
                }
                KkInfoPill("${t.participantCount} Players")
            }
            if (card != null && card.hasFinal) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(EgBackground)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(card.homeName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (card.winnerName == card.homeName) "Winner" else "Runner-up", color = EgTextMuted, fontSize = 12.sp)
                    }
                    Text(
                        "${card.homeScore ?: 0} - ${card.awayScore ?: 0}",
                        color = EgTextPrimary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(card.awayName.orEmpty(), color = EgTextPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (card.winnerName == card.awayName) "Winner" else "Runner-up", color = EgTextMuted, fontSize = 12.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GoldButton(
                    "Share Result",
                    onClick = {
                        val winner = card?.winnerName?.takeIf { it.isNotBlank() }
                        val text = buildString {
                            append("KoobKit: ").append(t.name)
                            if (winner != null) append(" - Guuleystaha: ").append(winner)
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    modifier = Modifier.weight(1f),
                    height = 48.dp
                )
                DarkButton("View Details", onClick = onOpen, modifier = Modifier.weight(1f), height = 48.dp)
            }
        }
    }
}
