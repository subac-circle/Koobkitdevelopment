package com.egerony.app.feature.livesports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.LiveChip
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.DetailEvent
import com.egerony.app.feature.follow.FollowBar
import com.egerony.app.feature.follow.FollowsViewModel
import com.egerony.app.data.model.Lineup
import com.egerony.app.data.model.MatchDetail
import com.egerony.app.data.model.MatchState

private val tabs = listOf("Summary", "Lineups", "Stats")

@Composable
fun MatchDetailScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MatchDetailViewModel = viewModel(factory = MatchDetailViewModel.Factory),
    followsViewModel: FollowsViewModel = viewModel(factory = FollowsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val follows by followsViewModel.items.collectAsStateWithLifecycle()
    val followError by followsViewModel.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { followsViewModel.refresh() }
    var tab by rememberSaveable { mutableStateOf(0) }
    val data = state.data

    // Live and upcoming matches change; finished ones do not.
    val keepPolling = data == null || data.header.state != MatchState.FINISHED
    PollEffect(intervalMs = 20_000L, enabled = keepPolling) { viewModel.refresh() }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = data?.header?.leagueName ?: "Match", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else {
                item { Scoreboard(data) }
                item {
                    FollowBar(
                        header = data.header,
                        follows = follows,
                        error = followError,
                        onToggle = followsViewModel::toggle
                    )
                }
                item { PillTabs(items = tabs, selected = tab, onSelect = { tab = it }) }
                when (tab) {
                    0 -> summaryTab(data)
                    1 -> lineupsTab(data)
                    else -> statsTab(data)
                }
            }
        }
    }
}

@Composable
private fun Scoreboard(d: MatchDetail) {
    val h = d.header
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatDateTime(h.kickoff, fallback = h.statusText),
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted,
                modifier = Modifier.weight(1f)
            )
            when (h.state) {
                MatchState.LIVE -> LiveChip()
                MatchState.FINISHED -> StatusChip("FT", EgOutline, EgTextMuted)
                MatchState.POSTPONED -> StatusChip("Dib u dhacay", EgOutline, EgTextMuted)
                MatchState.SCHEDULED -> {}
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TeamColumn(h.homeName, h.homeLogo, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (h.state == MatchState.SCHEDULED) "vs" else "${h.homeScore} - ${h.awayScore}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = EgTextPrimary
                )
                val sub = when (h.state) {
                    MatchState.LIVE -> h.clock.ifBlank { h.statusText }
                    MatchState.FINISHED -> "Full time"
                    else -> ""
                }
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = EgGreen)
                }
            }
            TeamColumn(h.awayName, h.awayLogo, Modifier.weight(1f))
        }
        val extra = listOfNotNull(
            h.venue,
            h.attendance?.takeIf { it.isNotBlank() && it != "0" }?.let { "Daawadayaal: $it" }
        ).joinToString(" \u2022 ")
        if (extra.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = extra,
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TeamColumn(name: String, logo: String?, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (logo != null) {
            AsyncImage(model = logo, contentDescription = name, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary,
            textAlign = TextAlign.Center
        )
    }
}

// ---------------- Summary: goals (scorer + assist), cards, substitutions ----------------

private fun LazyListScope.summaryTab(d: MatchDetail) {
    if (d.events.isEmpty()) {
        item { EmptyHint("Wali dhacdo (gool, kaar, beddelaad) lama diiwaan gelin.") }
        return
    }
    items(d.events.size) { index ->
        val e = d.events[index]
        EventRow(d, e)
    }
}

@Composable
private fun EventRow(d: MatchDetail, e: DetailEvent) {
    val teamName = when (e.team) {
        "home" -> d.header.homeName
        "away" -> d.header.awayName
        else -> ""
    }
    val icon = when (e.type) {
        "goal" -> "\u26BD"
        "yellow" -> "\uD83D\uDFE8"
        "red" -> "\uD83D\uDFE5"
        else -> "\uD83D\uDD04"
    }
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = e.minute,
                style = MaterialTheme.typography.labelLarge,
                color = EgGreen,
                modifier = Modifier.width(48.dp)
            )
            Text(text = icon, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (e.type == "sub") {
                    Text(e.text, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
                } else {
                    val tag = when {
                        e.ownGoal -> " (own goal)"
                        e.penalty && e.type == "goal" -> " (penalty)"
                        else -> ""
                    }
                    Text(
                        text = (e.player ?: e.text) + tag,
                        style = MaterialTheme.typography.titleMedium,
                        color = EgTextPrimary
                    )
                    if (e.type == "goal" && !e.assist.isNullOrBlank()) {
                        Text(
                            text = "Assist: ${e.assist}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
                if (teamName.isNotEmpty()) {
                    Text(teamName, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                }
            }
        }
    }
}

// ---------------- Stats ----------------

private fun LazyListScope.statsTab(d: MatchDetail) {
    if (d.stats.isEmpty()) {
        item { EmptyHint("Tirakoob weli lama heli.") }
        return
    }
    item {
        EgCard(modifier = Modifier.fillMaxWidth()) {
            d.stats.forEachIndexed { index, s ->
                if (index > 0) Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.home, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, modifier = Modifier.width(56.dp))
                    Text(
                        text = s.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = s.away,
                        style = MaterialTheme.typography.titleMedium,
                        color = EgTextPrimary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp)
                    )
                }
            }
        }
    }
}
