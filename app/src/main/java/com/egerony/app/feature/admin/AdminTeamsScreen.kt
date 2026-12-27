package com.egerony.app.feature.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.data.model.AdminTeam

/** Admin > Koox Sports: the owner edits a team's name / coach / phone, or deletes a team. */
@Composable
fun AdminTeamsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AdminTeamsViewModel = viewModel(factory = AdminTeamsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AdminTeam?>(null) }
    var deleting by remember { mutableStateOf<AdminTeam?>(null) }
    var deleteReason by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.refresh() }

    val data = state.data
    val shown = data.orEmpty().filter {
        query.isBlank() ||
            it.name.contains(query, ignoreCase = true) ||
            it.coachName.contains(query, ignoreCase = true)
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Koox Sports (admin)", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { EgTextField(value = query, onValueChange = { query = it }, label = "Raadi koox ama tababare") }
            item { FormMessage(null, message) }
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (shown.isEmpty()) {
                item { EmptyHint("Koox lama helin.") }
            } else {
                items(shown, key = { it.id }) { team ->
                    EgCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = team }
                    ) {
                        Text(
                            text = team.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary
                        )
                        Text(
                            text = "Tababare: ${team.coachName} · ${team.coachPhone}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
            }
        }
    }

    val team = selected
    if (team != null) {
        TeamEditDialog(
            team = team,
            onDismiss = { selected = null },
            onSave = { name, coach, phone ->
                viewModel.update(team, name, coach, phone)
                selected = null
            },
            onDelete = {
                deleting = team
                deleteReason = ""
                selected = null
            }
        )
    }

    val del = deleting
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Tirtir ${del.name}?") },
            text = {
                Column {
                    Text(
                        text = "Kooxda iyo ciyaartoyadeeda waa la tirtirayaa, tababaraha iyo xubnaha waa la ogeysiinayaa. " +
                            "Koox hore ugu jirtay tartan lama tirtiri karo. Tan dib looma celin karo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    EgTextField(
                        value = deleteReason,
                        onValueChange = { if (it.length <= 200) deleteReason = it },
                        label = "Sabab (ikhtiyaari)"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(del, deleteReason)
                    deleting = null
                }) { Text("Tirtir", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Jooji") } }
        )
    }
}

@Composable
private fun TeamEditDialog(
    team: AdminTeam,
    onDismiss: () -> Unit,
    onSave: (name: String, coach: String, phone: String) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(team.id) { mutableStateOf(team.name) }
    var coach by remember(team.id) { mutableStateOf(team.coachName) }
    var phone by remember(team.id) { mutableStateOf(team.coachPhone) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tafatir kooxda") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EgTextField(value = name, onValueChange = { if (it.length <= 60) name = it }, label = "Magaca kooxda")
                EgTextField(value = coach, onValueChange = { if (it.length <= 60) coach = it }, label = "Tababaraha")
                EgTextField(value = phone, onValueChange = { if (it.length <= 20) phone = it }, label = "Taleefanka tababaraha")
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Tirtir kooxda", color = EgLiveRed)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, coach, phone) }) { Text("Kaydi") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Jooji") } }
    )
}
