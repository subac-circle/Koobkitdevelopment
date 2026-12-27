package com.egerony.app.feature.matches

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LastUpdatedHint
import com.egerony.app.core.ui.rememberOffline
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.MyMatch

private val tabs = listOf("Soo socda", "History")

/** My matches. [history] = true opens the History tab (finished matches) first. */
@Composable
fun MyMatchesScreen(
    history: Boolean,
    onBack: () -> Unit,
    onOpenLive: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyMatchesViewModel = viewModel(factory = MyMatchesViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(if (history) 1 else 0) }
    PollEffect(intervalMs = 30_000L) { viewModel.refresh() }

    val historyState by viewModel.history.collectAsStateWithLifecycle()

    val offline = rememberOffline()
    val data = state.data
    val upcoming = data.orEmpty().filter { it.status != "finished" && it.status != "cancelled" }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = if (tab == 0) "Matches" else "History", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { PillTabs(items = tabs, selected = tab, onSelect = { tab = it }) }
            if (offline) item { LastUpdatedHint(if (tab == 0) "my_matches" else "match_history") }
            if (tab == 0) {
                if (data == null) {
                    item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
                } else if (upcoming.isEmpty()) {
                    item { EmptyHint("Ciyaar soo socota ma jirto hadda.") }
                } else {
                    items(upcoming, key = { m -> m.id }) { m -> MyMatchCard(m, onOpenLive = { onOpenLive(m.id) }) }
                }
            } else {
                val done = historyState.data
                if (done == null) {
                    item { LoadingOrError(historyState.loading, historyState.error, onRetry = viewModel::refresh) }
                } else if (done.isEmpty()) {
                    item { EmptyHint("Weli ciyaar dhammaaday ma jirto.") }
                } else {
                    items(done, key = { m -> m.id }) { m -> CompletedMatchCard(m) }
                }
            }
        }
    }
}

@Composable
private fun MyMatchCard(m: MyMatch, onOpenLive: () -> Unit) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameBadge(m.game, size = 32.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = m.tournamentName,
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted,
                modifier = Modifier.weight(1f)
            )
            when (m.status) {
                "live" -> StatusChip("LIVE", EgLiveRed)
                "finished" ->
                    if (m.iWon) StatusChip("Finished", EgGreen, EgOnGreen)
                    else StatusChip("Failed", EgLiveRed.copy(alpha = 0.85f), Color.White)
                "scheduled" -> StatusChip("La qorshay", EgOutline, EgTextMuted)
                else -> StatusChip("Sugaya jadwal", EgOutline, EgTextMuted)
            }
        }
        Spacer(Modifier.width(1.dp))
        Text(
            text = "${m.homeName ?: "Sugaya..."}  vs  ${m.awayName ?: "Sugaya..."}",
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary,
            modifier = Modifier.padding4()
        )
        val score = if (m.homeScore != null && m.awayScore != null) "${m.homeScore} - ${m.awayScore}  \u2022  " else ""
        Text(
            text = score + if (m.scheduledAt != null) formatDateTime(m.scheduledAt) else "Waqti weli lama cayimin",
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
        if (m.status == "live") {
            Spacer(Modifier.height(10.dp))
            WideButton(
                text = if (m.game == com.egerony.app.data.model.Game.SPORT) "Fur kaamarada / LIVE" else "Wadaag shaashadda",
                onClick = onOpenLive
            )
        }
    }
}

private fun Modifier.padding4(): Modifier = this.then(Modifier.padding(vertical = 4.dp))
