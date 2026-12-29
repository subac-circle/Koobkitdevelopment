package com.egerony.app.feature.matches

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.RefereeMatch

/**
 * Referee panel. "Bilow" sets the match to LIVE; "Dhig natiijada" picks the winner
 * (Finished) - the other player becomes Failed - and the winner moves to the next round.
 * (Screen sharing / video for the live match arrives in sub-phase 5/6.)
 */
@Composable
fun RefereeScreen(
    onBack: () -> Unit,
    onOpenLive: (String) -> Unit,
    finishMatchId: String? = null,
    onFinishHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: RefereeViewModel = viewModel(factory = RefereeViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val acting by viewModel.acting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    var resultFor by remember { mutableStateOf<RefereeMatch?>(null) }
    var shotsFor by remember { mutableStateOf<String?>(null) }
    PollEffect(intervalMs = 20_000L) { viewModel.refresh() }

    val data = state.data
    // Arrived from LIVE with "Jooji & dhig natiijada": open that match's result dialog right away.
    LaunchedEffect(finishMatchId, data) {
        if (finishMatchId != null && data != null) {
            val m = data.firstOrNull { it.id == finishMatchId && it.status == "live" }
            if (m != null) {
                resultFor = m
                onFinishHandled()
            }
        }
    }
    val live = data.orEmpty().filter { it.status == "live" }
    val scheduled = data.orEmpty().filter { it.status == "scheduled" }
    val finished = data.orEmpty().filter { it.status == "finished" }.sortedByDescending { it.scheduledAt }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Referee panel", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { FormMessage(null, message) }
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else {
                if (data.isEmpty()) {
                    item { EmptyHint("Ciyaar laguu qoondeeyay ma jirto weli.") }
                }
                if (live.isNotEmpty()) {
                    item { SectionTitle("LIVE") }
                    items(live, key = { m -> "l_" + m.id }) { m ->
                        RefMatchCard(m) {
                            WideOutlinedButton(text = "Fur LIVE", onClick = { onOpenLive(m.id) })
                            Spacer(Modifier.height(8.dp))
                            WideOutlinedButton(text = "\uD83D\uDCF8 Caddaymaha / sawirka natiijada", onClick = { shotsFor = m.id })
                            Spacer(Modifier.height(8.dp))
                            WideButton(text = "Dhig natiijada", onClick = { resultFor = m }, loading = acting)
                        }
                    }
                }
                if (scheduled.isNotEmpty()) {
                    item { SectionTitle("La qorshay") }
                    items(scheduled, key = { m -> "s_" + m.id }) { m ->
                        RefMatchCard(m) {
                            WideOutlinedButton(
                                text = "Bilow ciyaarta (LIVE)",
                                onClick = { viewModel.start(m.id) }
                            )
                        }
                    }
                }
                if (finished.isNotEmpty()) {
                    item { SectionTitle("Dhammaaday") }
                    items(finished, key = { m -> "f_" + m.id }) { m -> RefMatchCard(m) {} }
                }
            }
        }
    }

    shotsFor?.let { id -> com.egerony.app.feature.live.EvidenceDialog(id) { shotsFor = null } }
    val match = resultFor
    if (match != null) {
        LaunchedEffect(match.id) { viewModel.loadGoals(match.id) }
        ResultDialog(
            match = match,
            goals = goals,
            onDismiss = { resultFor = null },
            onPublish = { winnerId, home, away ->
                viewModel.publish(match.id, winnerId, home, away)
                resultFor = null
            },
            onFinishAuto = {
                viewModel.finishByGoals(match.id)
                resultFor = null
            },
            onForfeit = { loserId ->
                viewModel.forfeit(match.id, loserId)
                resultFor = null
            }
        )
    }
}

@Composable
private fun RefMatchCard(m: RefereeMatch, actions: @Composable () -> Unit) {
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
                "finished" -> StatusChip("Dhammaaday", EgOutline, EgTextMuted)
                else -> StatusChip("La qorshay", EgOutline, EgTextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${m.homeName ?: "-"}  vs  ${m.awayName ?: "-"}",
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary
        )
        Text(
            text = if (m.scheduledAt != null) formatDateTime(m.scheduledAt) else "",
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
        Spacer(Modifier.height(10.dp))
        actions()
    }
}

@Composable
private fun ResultDialog(
    match: RefereeMatch,
    /** Goals written during the live match (home, away); null until loaded. */
    goals: Pair<Int, Int>?,
    onDismiss: () -> Unit,
    onPublish: (winnerId: String, home: Int?, away: Int?) -> Unit,
    onFinishAuto: () -> Unit,
    onForfeit: (loserId: String) -> Unit
) {
    var home by remember { mutableStateOf("") }
    var away by remember { mutableStateOf("") }
    // (participant id, name) of the player the referee is about to remove; asks "are you sure?"
    var confirmForfeit by remember { mutableStateOf<Pair<String, String>?>(null) }
    val homeName = match.homeName ?: "Home"
    val awayName = match.awayName ?: "Away"
    // fill the boxes with the goals already written (the referee can still change them)
    LaunchedEffect(goals) {
        if (goals != null && home.isEmpty() && away.isEmpty()) {
            home = goals.first.toString()
            away = goals.second.toString()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dooro natiijada") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (goals != null) {
                    if (goals.first != goals.second) {
                        val leader = if (goals.first > goals.second) homeName else awayName
                        WideButton(
                            text = "Dhamee: $leader guuleystay ${goals.first}\u2013${goals.second}",
                            onClick = onFinishAuto
                        )
                        Text(
                            "Kan goolal badan ayaa guuleysta; natiijada waa goalasha la qoray.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    } else {
                        Text(
                            "Goalasha waa sinaa (${goals.first}\u2013${goals.second}): dooro guuleystaha gacanta (tusaale kubbad dhibco).",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
                Text(
                    "Gool (ikhtiyaari):",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EgTextField(
                        value = home,
                        onValueChange = { home = it.filter { c -> c.isDigit() }.take(3) },
                        label = homeName,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                    EgTextField(
                        value = away,
                        onValueChange = { away = it.filter { c -> c.isDigit() }.take(3) },
                        label = awayName,
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    "Dooro guuleystaha (Finished). Kan kale wuxuu noqonayaa Failed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
                val h = home.toIntOrNull()
                val a = away.toIntOrNull()
                match.homeId?.let { id ->
                    WideButton(text = "$homeName = Finished", onClick = { onPublish(id, h, a) })
                }
                match.awayId?.let { id ->
                    WideOutlinedButton(text = "$awayName = Finished", onClick = { onPublish(id, h, a) })
                }
                Text(
                    "Ka saar ciyaartoyga (forfeit): kan kale wuu guuleystaa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
                match.homeId?.let { id ->
                    WideOutlinedButton(text = "Ka saar $homeName", onClick = { confirmForfeit = id to homeName })
                }
                match.awayId?.let { id ->
                    WideOutlinedButton(text = "Ka saar $awayName", onClick = { confirmForfeit = id to awayName })
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Jooji") } }
    )

    confirmForfeit?.let { (loserId, loserName) ->
        val winnerName = if (loserId == match.homeId) awayName else homeName
        AlertDialog(
            onDismissRequest = { confirmForfeit = null },
            title = { Text("Ka saar $loserName?") },
            text = {
                Text(
                    "$winnerName wuu guuleysanayaa. Goalasha la qoray waa la xisaabinayaa. Tan lama celin karo."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmForfeit = null; onForfeit(loserId) }) {
                    Text("Haa, ka saar", color = EgLiveRed)
                }
            },
            dismissButton = { TextButton(onClick = { confirmForfeit = null }) { Text("Jooji") } }
        )
    }
}
