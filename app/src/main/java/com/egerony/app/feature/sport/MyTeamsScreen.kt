package com.egerony.app.feature.sport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.SportTeam

@Composable
fun MyTeamsScreen(
    onBack: () -> Unit,
    onRegisterTeam: () -> Unit,
    onOpenTeam: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyTeamsViewModel = viewModel(factory = MyTeamsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val memberTeams by viewModel.memberTeams.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<SportTeam?>(null) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    val data = state.data
    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Kooxdayda", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { WideButton(text = "Diiwaan geli koox cusub", onClick = onRegisterTeam) }
            item { FormMessage(message, null) }
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (data.isEmpty()) {
                item { EmptyHint("Weli koox ma diiwaan gelin.") }
            } else {
                items(data, key = { team -> team.id }) { team ->
                    EgCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenTeam(team.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(team.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                                Text(
                                    "${team.players.size} ciyaartoy \u2022 Kabtan: " +
                                        (team.players.firstOrNull { it.isCaptain }?.name ?: "-"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EgTextMuted
                                )
                                Text(
                                    "Tababare: ${team.coachName} \u2022 ${team.coachPhone}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EgTextMuted
                                )
                            }
                            LinkText("Tirtir", onClick = { pendingDelete = team })
                        }
                    }
                }
            }
            if (memberTeams.isNotEmpty()) {
                item { SectionTitle("Kooxaha aan ku jiro") }
                items(memberTeams, key = { team -> "m_" + team.id }) { team ->
                    EgCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenTeam(team.id) }) {
                        Text(team.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                        Text(
                            "${team.players.size} ciyaartoy \u2022 Tababare: ${team.coachName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
            }
        }
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Tirtir kooxda?") },
            text = { Text("${toDelete.name} waa la tirtiri doonaa. Haddii ay ku jirto tartan, lama tirtiri karo.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(toDelete.id)
                    pendingDelete = null
                }) { Text("Tirtir", color = EgLiveRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Jooji") }
            }
        )
    }
}
