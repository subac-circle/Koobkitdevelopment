package com.egerony.app.feature.sport

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.sportPositions

@Composable
fun RegisterTeamScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RegisterTeamViewModel = viewModel(factory = RegisterTeamViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val form = ui.form

    LaunchedEffect(ui.done) {
        if (ui.done) {
            viewModel.consumeDone()
            onDone()
        }
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(title = "Register Team (Sport)", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EgTextField(
                    value = form.teamName,
                    onValueChange = viewModel::setTeamName,
                    label = "Magaca kooxda"
                )
            }
            item { SectionTitle("Ciyaartoyda (${form.players.size})") }
            itemsIndexed(form.players) { index, player ->
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    EgTextField(
                        value = player.name,
                        onValueChange = { viewModel.setPlayerName(index, it) },
                        label = "${index + 1}. Magaca ciyaartoyga"
                    )
                    Spacer(Modifier.height(8.dp))
                    EgTextField(
                        value = player.username,
                        onValueChange = { viewModel.setPlayerUsername(index, it) },
                        label = "Username (ikhtiyaari, wuxuu helayaa ogeysiis)"
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PositionPicker(
                            value = player.position,
                            onSelect = { viewModel.setPlayerPosition(index, it) }
                        )
                        Spacer(Modifier.width(8.dp))
                        CaptainChip(
                            isCaptain = index == form.captainIndex,
                            onClick = { viewModel.setCaptain(index) }
                        )
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            if (form.players.size > RegisterTeamForm.MIN_PLAYERS) {
                                LinkText("Ka saar", onClick = { viewModel.removePlayer(index) })
                            }
                        }
                    }
                }
            }
            if (form.players.size < RegisterTeamForm.MAX_PLAYERS) {
                item { LinkText("+ Ku dar ciyaartoy kale", onClick = viewModel::addPlayer) }
            }
            item { SectionTitle("Tababaraha") }
            item {
                EgTextField(
                    value = form.coachName,
                    onValueChange = viewModel::setCoachName,
                    label = "Magaca tababaraha"
                )
            }
            item {
                EgTextField(
                    value = form.coachPhone,
                    onValueChange = viewModel::setCoachPhone,
                    label = "Taleefanka tababaraha (+252 61 234 5678)",
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                    onImeDone = viewModel::submit
                )
            }
            item { FormMessage(ui.error, null) }
            item {
                WideButton(
                    text = "Register Team",
                    onClick = viewModel::submit,
                    loading = ui.submitting
                )
            }
        }
    }
}

@Composable
private fun PositionPicker(value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(EgSurfaceHigh)
                .clickable { expanded = true }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(value, style = MaterialTheme.typography.labelLarge, color = EgGreen)
            Text(" \u25BE", style = MaterialTheme.typography.labelLarge, color = EgTextMuted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sportPositions.forEach { position ->
                DropdownMenuItem(
                    text = { Text(position) },
                    onClick = {
                        onSelect(position)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun CaptainChip(isCaptain: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isCaptain) EgGreen else EgSurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isCaptain) "Kabtan \u2713" else "Kabtan",
            style = MaterialTheme.typography.labelLarge,
            color = if (isCaptain) EgOnGreen else EgTextMuted
        )
    }
}
