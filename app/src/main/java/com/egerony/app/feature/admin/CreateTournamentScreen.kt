package com.egerony.app.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.TournamentDetailsInput

@Composable
fun CreateTournamentScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CreateTournamentViewModel = viewModel(factory = CreateTournamentViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var gameIndex by rememberSaveable { mutableStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable(stateSaver = TournamentDetailsSaver) { mutableStateOf(TournamentDetailsInput()) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable(stateSaver = GameOptionsSaver) { mutableStateOf(defaultOptions(Game.entries[0])) }
    var optionsGame by rememberSaveable { mutableStateOf(0) }
    val game = Game.entries[gameIndex]
    LaunchedEffect(gameIndex) {
        if (optionsGame != gameIndex) {
            optionsGame = gameIndex
            options = defaultOptions(game)
            details = details.copy(matchFormat = "best_of_1")
        }
    }
    val isSport = game == Game.SPORT

    LaunchedEffect(ui.done) { if (ui.done) onDone() }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Create tournament", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle("Dooro ciyaarta")
            ScrollableChips(
                items = Game.entries.map { it.title },
                selected = gameIndex,
                onSelect = { gameIndex = it }
            )
            Text(
                text = if (isSport) {
                    "Kaliya users-ka leh koox diiwaan gashan ayaa arki doona badhanka Join."
                } else {
                    "Users-ku waxay ku biiri karaan kadib marka ay samaystaan ${game.title} account."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted
            )
            EgTextField(
                value = name,
                onValueChange = { name = it },
                label = "Magaca tartanka (tusaale: First Tournament)"
            )
            EgTextField(
                value = count,
                onValueChange = { count = it.filter { c -> c.isDigit() } },
                label = if (isSport) "Tirada kooxaha (tusaale 5)" else "Tirada ciyaartoyda (tusaale 10)",
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next
            )
            // the game's own essentials (best of + duration, mode + map, sport type...) and one big Advance button
            GameEssentials(game, options, { options = it }, details, { details = it })
            AdvanceSettingsButton(open = advanced, onToggle = { advanced = !advanced })
            if (advanced) {
                GameAdvanced(game, options, { options = it })
                TournamentDetailsForm(value = details, onChange = { details = it }, showMatchFormat = false)
            }
            FormMessage(ui.error, null)
            WideButton(
                text = "Create",
                onClick = { viewModel.create(game, name, count, details.copy(rules = compileRules(game, options, details.rules))) },
                loading = ui.submitting
            )
        }
    }
}
