package com.egerony.app.feature.organizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.feature.admin.AdvanceSettingsButton
import com.egerony.app.feature.admin.GameAdvanced
import com.egerony.app.feature.admin.GameEssentials
import com.egerony.app.feature.admin.GameOptionsSaver
import com.egerony.app.feature.admin.compileRules
import com.egerony.app.feature.admin.defaultOptions
import com.egerony.app.feature.admin.TournamentDetailsForm
import com.egerony.app.feature.admin.TournamentDetailsSaver

private val FORMAT_LABELS = listOf("Knockout", "Round Robin", "Round Robin + Knockout")
private val FORMAT_IDS = listOf("knockout", "round_robin", "groups_knockout")

/** Any user: create a tournament ([editId] null) or edit one of his open tournaments. */
@Composable
fun OrganizerTournamentScreen(
    editId: String?,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenLivekit: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: OrganizerTournamentViewModel = viewModel(
        key = "organizer-" + (editId ?: "new"),
        factory = OrganizerTournamentViewModel.factory(editId)
    )
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var gameIndex by rememberSaveable { mutableStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable(stateSaver = TournamentDetailsSaver) { mutableStateOf(TournamentDetailsInput()) }
    var iAmReferee by rememberSaveable { mutableStateOf(true) }
    var isPrivate by rememberSaveable { mutableStateOf(false) }
    var formatIndex by rememberSaveable { mutableStateOf(0) }
    var twoLegs by rememberSaveable { mutableStateOf(false) }
    var filled by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var optionsGame by rememberSaveable { mutableStateOf(0) }
    var options by rememberSaveable(stateSaver = GameOptionsSaver) { mutableStateOf(defaultOptions(ORGANIZER_GAMES[0])) }
    val editing = editId != null

    // edit mode: fill the form once with the saved tournament
    LaunchedEffect(ui.existing) {
        val t = ui.existing
        if (t != null && !filled) {
            filled = true
            gameIndex = ORGANIZER_GAMES.indexOf(t.game).coerceAtLeast(0)
            name = t.name
            count = (t.maxParticipants ?: 0).toString()
            details = TournamentDetailsInput(
                description = t.description.orEmpty(),
                matchFormat = t.matchFormat,
                region = t.region,
                rules = t.rules.orEmpty(),
                prizeText = t.prizeText.orEmpty(),
                sponsorName = t.sponsorName.orEmpty(),
                sponsorDetails = t.sponsorDetails.orEmpty(),
                maxViewers = t.maxViewers?.toString().orEmpty(),
                runMode = t.runMode
            )
            iAmReferee = t.organizerIsReferee
        }
    }
    LaunchedEffect(ui.done) { if (ui.done) onDone() }

    val game = ORGANIZER_GAMES[gameIndex]
    // a new game = that game's own defaults
    LaunchedEffect(gameIndex) {
        if (!editing && optionsGame != gameIndex) {
            optionsGame = gameIndex
            options = defaultOptions(game)
            details = details.copy(matchFormat = "best_of_1")
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = if (editing) "Wax ka beddel tartanka" else "Samee tartan", onBack = onBack)
        if (editing && ui.existing == null && ui.error == null) {
            Text("Waa la soo rarayaa...", color = EgTextMuted, modifier = Modifier.padding(20.dp))
            return@Column
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!editing && ui.needsLivekit) {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Marka hore geli LiveKit-kaaga", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                    Text(
                        "Tartankaaga (ciyaartoyda, referee-ga iyo daawadayaasha) wuxuu isticmaalayaa LiveKit-kaaga, " +
                            "ma aha kan Koobkit. Menu > LiveKit-kaaga geli URL, Key iyo Secret, kadibna ku soo laabo. " +
                            "(Admin / referee-ka looma baahna.)",
                        style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
                    )
                    WideButton(text = "Fur LiveKit-kaaga", onClick = onOpenLivekit)
                }
            }
            SectionTitle("Dooro ciyaarta")
            if (editing) {
                Text(game.title, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
            } else {
                ScrollableChips(
                    items = ORGANIZER_GAMES.map { it.title },
                    selected = gameIndex,
                    onSelect = { gameIndex = it }
                )
            }
            Text(
                text = "Ciyaartoyda waxay ku biiri karaan kadib marka ay samaystaan ${game.title} account.",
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
                onValueChange = { count = it.filter { c -> c.isDigit() }.take(3) },
                label = "Tirada ciyaartoyda (2 ilaa 100)",
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next
            )

            if (!editing) {
                // ---- the 5 essentials of this game: name, players, format + 2 game-specific choices ----
                SectionTitle("Nooca tartanka")
                ScrollableChips(
                    items = FORMAT_LABELS,
                    selected = formatIndex,
                    onSelect = { formatIndex = it }
                )
                Text(
                    text = when (formatIndex) {
                        0 -> "Knockout: kii lumiya wuu baxayaa."
                        1 -> "Round Robin (sida Premier League): qof walba wuxuu la ciyaaraa qof walba, wareeg-wareeg. Guul 3, barbar 1, guuldarro 0; kan ugu dhibcaha badan ayaa guuleysta."
                        else -> "Round Robin + Knockout: koox-koox ayaa loo qaybiyaa (ugu yaraan 8 ciyaartoy), 2-ka ugu sareeya koox walba waxay galaan Knockout."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
                GameEssentials(game, options, { options = it }, details, { details = it })

                // ---- everything else: one big button ----
                AdvanceSettingsButton(open = advanced, onToggle = { advanced = !advanced })
                if (advanced) {
                    GameAdvanced(game, options, { options = it })
                    if (formatIndex != 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Laba wareeg (guri iyo safar)",
                                style = MaterialTheme.typography.titleMedium,
                                color = EgTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = twoLegs, onCheckedChange = { twoLegs = it })
                        }
                    }
                    SectionTitle("Cidda arki karta")
                    ScrollableChips(
                        items = listOf("Public (qof walba)", "Private (link keliya)"),
                        selected = if (isPrivate) 1 else 0,
                        onSelect = { isPrivate = it == 1 }
                    )
                    Text(
                        text = if (isPrivate) {
                            "Private: tartanka lagama arko liiska. Waxaad heleysaa link/code oo aad u dirto cidda aad rabto; waxay toos ugu biirayaan."
                        } else {
                            "Public: qof walba wuu arkaa. Marka uu qof ku biirayo waxaad helaysaa codsi: Aqbal ama Diid."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                    RefereeToggleCard(iAmReferee) { iAmReferee = it }
                    TournamentDetailsForm(value = details, onChange = { details = it }, maxParticipants = count.toIntOrNull(), showMatchFormat = false)
                }
            } else {
                RefereeToggleCard(iAmReferee) { iAmReferee = it }
                TournamentDetailsForm(value = details, onChange = { details = it }, maxParticipants = count.toIntOrNull())
            }

            Text(
                text = "Ha gelin password, lambar kaar ama xog gaar ah. Tartamada xun ama khiyaano ah waa la tirtiri karaa.",
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted,
                modifier = Modifier.fillMaxWidth()
            )
            FormMessage(ui.error, null)
            WideButton(
                text = if (editing) "Kaydi" else "Samee tartanka",
                onClick = { viewModel.submit(
                        game, name, count,
                        if (editing) details else details.copy(rules = compileRules(game, options, details.rules)),
                        iAmReferee, isPrivate,
                        FORMAT_IDS[formatIndex], if (formatIndex != 0 && twoLegs) 2 else 1
                    ) },
                loading = ui.submitting
            )
        }
    }
}

@Composable
private fun RefereeToggleCard(iAmReferee: Boolean, onChange: (Boolean) -> Unit) {
    EgCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Anigaa referee noqonaya",
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = iAmReferee, onCheckedChange = onChange)
            }
            Text(
                text = if (iAmReferee) {
                    "Adigu ayaa tartankaaga ka ahaanaya referee-ga."
                } else {
                    "Waad iska dhaafay. Referee-yada Koobkit ayaa ciyaaraha maamuli kara."
                },
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
    }
}
