package com.egerony.app.feature.sport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.data.model.SportPlayer
import com.egerony.app.data.model.sportPositions

private const val MAX_PLAYERS = 18

@Composable
fun ManageTeamScreen(
    teamId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ManageTeamViewModel = viewModel(
        key = "manage_$teamId",
        factory = ManageTeamViewModel.factory(teamId)
    )
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SportPlayer?>(null) }

    LaunchedEffect(teamId) { viewModel.load() }

    val team = ui.team
    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Manage team", onBack = onBack)
        if (team == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = viewModel::load)
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Magaca kooxda", style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                            Text(team.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                        }
                        LinkText("Beddel", onClick = { renaming = true })
                    }
                }
            }
            item { FormMessage(ui.error, ui.message) }
            item { SectionTitle("Ciyaartoyda (${team.players.size}/$MAX_PLAYERS)") }
            items(team.players, key = { p -> p.id }) { p ->
                EgCard(modifier = Modifier.fillMaxWidth(), onClick = { editing = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = p.name + if (p.isCaptain) "  (C)" else "",
                                style = MaterialTheme.typography.titleSmall,
                                color = EgTextPrimary
                            )
                            Text(
                                text = if (p.username.isNullOrBlank()) "Akoon ma lihid" else "@${p.username}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.username.isNullOrBlank()) EgTextMuted else EgGreen
                            )
                        }
                        Text(p.position, style = MaterialTheme.typography.labelLarge, color = EgTextMuted)
                    }
                }
            }
            if (team.players.size < MAX_PLAYERS) {
                item { LinkText("+ Ku dar ciyaartoy", onClick = { adding = true }) }
            }
            item {
                Text(
                    "Haddii aad geliso username, qofkaas ayaa helaya ogeysiis oo kooxda arki doona.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
        }
    }

    if (renaming && team != null) {
        var name by remember { mutableStateOf(team.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Beddel magaca kooxda") },
            text = { EgTextField(value = name, onValueChange = { name = it }, label = "Magaca kooxda") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.rename(name)
                    renaming = false
                }) { Text("Kaydi") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Jooji") } }
        )
    }

    if (adding) {
        PlayerDialog(
            title = "Ku dar ciyaartoy",
            initial = null,
            onSave = { n, pos, u ->
                viewModel.addPlayer(n, pos, u)
                adding = false
            },
            onDismiss = { adding = false }
        )
    }

    val player = editing
    if (player != null && team != null) {
        PlayerDialog(
            title = "Tafatir ciyaartoy",
            initial = player,
            canRemove = !player.isCaptain && team.players.size > 11,
            onSave = { n, pos, u ->
                viewModel.updatePlayer(player.id, n, pos, u)
                editing = null
            },
            onRemove = {
                viewModel.removePlayer(player.id)
                editing = null
            },
            onMakeCaptain = if (player.isCaptain) null else {
                {
                    viewModel.makeCaptain(player.id)
                    editing = null
                }
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun PlayerDialog(
    title: String,
    initial: SportPlayer?,
    onSave: (name: String, position: String, username: String) -> Unit,
    onDismiss: () -> Unit,
    canRemove: Boolean = false,
    onRemove: (() -> Unit)? = null,
    onMakeCaptain: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var position by remember { mutableStateOf(initial?.position ?: "CM") }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var posMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EgTextField(value = name, onValueChange = { name = it }, label = "Magaca ciyaartoyga")
                EgTextField(
                    value = username,
                    onValueChange = { v ->
                        username = v.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(20)
                    },
                    label = "Username (ikhtiyaari)"
                )
                Box {
                    TextButton(onClick = { posMenu = true }) { Text("Booska: $position") }
                    DropdownMenu(expanded = posMenu, onDismissRequest = { posMenu = false }) {
                        sportPositions.forEach { pos ->
                            DropdownMenuItem(
                                text = { Text(pos) },
                                onClick = {
                                    position = pos
                                    posMenu = false
                                }
                            )
                        }
                    }
                }
                if (onMakeCaptain != null) {
                    LinkText("Ka dhig kabtan", onClick = onMakeCaptain)
                }
                if (onRemove != null && canRemove) {
                    TextButton(onClick = onRemove) { Text("Ka saar kooxda", color = EgLiveRed) }
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, position, username) }) { Text("Kaydi") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Jooji") } }
    )
}
