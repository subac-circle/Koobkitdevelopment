package com.egerony.app.feature.organizer

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.feature.admin.GameAdvanced
import com.egerony.app.feature.admin.GameEssentials
import com.egerony.app.feature.admin.GameOptions
import com.egerony.app.feature.admin.TournamentDetailsForm
import com.egerony.app.feature.admin.compileRules
import com.egerony.app.feature.admin.defaultOptions

private val FORMAT_LABELS = listOf("Knockout", "Round Robin", "Round Robin + Knockout")
private val FORMAT_IDS = listOf("knockout", "round_robin", "groups_knockout")

private enum class Step(val title: String) {
    GAME("Ciyaarta"), BASICS("Magaca iyo nooca"), PLAY("Habka ciyaarta"),
    REGISTRATION("Diiwaan gelinta"), DETAILS("Faahfaahin"), REVIEW("Hubi oo samee")
}

private val BASIC_STEPS = listOf(Step.GAME, Step.BASICS, Step.PLAY, Step.REVIEW)
private val ADVANCED_STEPS = listOf(Step.GAME, Step.BASICS, Step.PLAY, Step.REGISTRATION, Step.DETAILS, Step.REVIEW)

/** The draft is kept on the phone (not in the cloud) until the tournament is created or the person clears it. */
private class Draft(
    var step: Int = 0, var advanced: Boolean = false, var game: Int = 0, var name: String = "", var count: String = "",
    var format: Int = 0, var twoLegs: Boolean = false, var isPrivate: Boolean = false, var approval: Boolean = true,
    var iAmReferee: Boolean = true, var options: GameOptions = defaultOptions(ORGANIZER_GAMES[0]),
    var details: TournamentDetailsInput = TournamentDetailsInput()
)

private const val SEP = "\u001F"
private fun prefs(ctx: Context) = ctx.getSharedPreferences("koobkit_wizard_draft", Context.MODE_PRIVATE)

private fun loadDraft(ctx: Context): Draft {
    val p = prefs(ctx)
    val d = Draft()
    try {
        if (!p.getBoolean("has", false)) return d
        d.step = p.getInt("step", 0); d.advanced = p.getBoolean("advanced", false); d.game = p.getInt("game", 0).coerceIn(0, ORGANIZER_GAMES.size - 1)
        d.name = p.getString("name", "").orEmpty(); d.count = p.getString("count", "").orEmpty()
        d.format = p.getInt("format", 0).coerceIn(0, 2); d.twoLegs = p.getBoolean("twoLegs", false)
        d.isPrivate = p.getBoolean("private", false); d.approval = p.getBoolean("approval", true); d.iAmReferee = p.getBoolean("referee", true)
        p.getString("options", null)?.split(SEP)?.takeIf { it.size >= 8 }?.let { o ->
            d.options = GameOptions(o[0], o[1], o[2], o[3], o[4], o[5], o[6], o[7])
        }
        p.getString("details", null)?.split(SEP)?.takeIf { it.size >= 9 }?.let { o ->
            d.details = TournamentDetailsInput(o[0], o[1], o[2], o[3], o[4], o[5], o[6], o[7], o[8])
        }
    } catch (_: Exception) {
        return Draft()
    }
    return d
}

private fun saveDraft(ctx: Context, d: Draft) {
    val o = d.options
    val t = d.details
    prefs(ctx).edit()
        .putBoolean("has", true).putInt("step", d.step).putBoolean("advanced", d.advanced).putInt("game", d.game)
        .putString("name", d.name).putString("count", d.count).putInt("format", d.format).putBoolean("twoLegs", d.twoLegs)
        .putBoolean("private", d.isPrivate).putBoolean("approval", d.approval).putBoolean("referee", d.iAmReferee)
        .putString("options", listOf(o.bestOf, o.duration, o.mode, o.map, o.sport, o.scoring, o.perspective, o.extraTime).joinToString(SEP))
        .putString("details", listOf(t.description, t.matchFormat, t.region, t.rules, t.prizeText, t.sponsorName, t.sponsorDetails, t.maxViewers, t.runMode).joinToString(SEP))
        .apply()
}

private fun clearDraft(ctx: Context) { prefs(ctx).edit().clear().apply() }

/** Create a tournament step by step: Fudud (4 steps) or Dhamaystiran (6 steps). The draft is saved on the phone. */
@Composable
fun OrganizerWizardScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    onOpenLivekit: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: OrganizerTournamentViewModel = viewModel(key = "organizer-wizard", factory = OrganizerTournamentViewModel.factory(null))
) {
    val ctx = LocalContext.current
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val initial = remember { loadDraft(ctx) }
    val restored = remember { initial.name.isNotBlank() || initial.step > 0 }

    var advanced by remember { mutableStateOf(initial.advanced) }
    var step by remember { mutableStateOf(initial.step) }
    var gameIndex by remember { mutableStateOf(initial.game) }
    var name by remember { mutableStateOf(initial.name) }
    var count by remember { mutableStateOf(initial.count) }
    var formatIndex by remember { mutableStateOf(initial.format) }
    var twoLegs by remember { mutableStateOf(initial.twoLegs) }
    var isPrivate by remember { mutableStateOf(initial.isPrivate) }
    var approval by remember { mutableStateOf(initial.approval) }
    var iAmReferee by remember { mutableStateOf(initial.iAmReferee) }
    var options by remember { mutableStateOf(initial.options) }
    var details by remember { mutableStateOf(initial.details) }
    var stepError by remember { mutableStateOf<String?>(null) }
    var showRestored by remember { mutableStateOf(restored) }

    val steps = if (advanced) ADVANCED_STEPS else BASIC_STEPS
    val index = step.coerceIn(0, steps.size - 1)
    val game = ORGANIZER_GAMES[gameIndex]

    // every change goes to the draft
    LaunchedEffect(advanced, step, gameIndex, name, count, formatIndex, twoLegs, isPrivate, approval, iAmReferee, options, details) {
        if (!ui.done) saveDraft(ctx, Draft(step, advanced, gameIndex, name, count, formatIndex, twoLegs, isPrivate, approval, iAmReferee, options, details))
    }
    LaunchedEffect(ui.done) { if (ui.done) { clearDraft(ctx); onDone() } }

    fun validate(s: Step): String? = when (s) {
        Step.BASICS -> {
            val n = count.toIntOrNull()
            when {
                name.trim().length !in 2..80 -> "Magaca tartanka waa inuu noqdaa 2 ilaa 80 xaraf."
                n == null || n !in 2..100 -> "Tirada ciyaartoyda waa inay noqotaa 2 ilaa 100."
                FORMAT_IDS[formatIndex] == "groups_knockout" && n < 8 -> "Round Robin + Knockout wuxuu u baahan yahay ugu yaraan 8 ciyaartoy."
                else -> null
            }
        }
        else -> null
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Samee tartan", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Tallaabo ${index + 1}/${steps.size}: ${steps[index].title}", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
            LinearProgressIndicator(
                progress = { (index + 1f) / steps.size },
                modifier = Modifier.fillMaxWidth(),
                color = EgGreen, trackColor = EgOutline
            )
            if (showRestored && index == 0) {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Qabyadii hore ayaa lagu soo celiyay. Wixii aad qortay waa kaydsan yihiin.", color = EgTextMuted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    WideOutlinedButton(text = "Bilow cusub (tirtir qabyada)", onClick = {
                        clearDraft(ctx); showRestored = false
                        advanced = false; step = 0; gameIndex = 0; name = ""; count = ""; formatIndex = 0; twoLegs = false
                        isPrivate = false; approval = true; iAmReferee = true
                        options = defaultOptions(ORGANIZER_GAMES[0]); details = TournamentDetailsInput()
                    })
                }
            }

            when (steps[index]) {
                Step.GAME -> {
                    if (ui.needsLivekit) {
                        EgCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Marka hore geli LiveKit-kaaga", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                            Text(
                                "Tartankaaga wuxuu isticmaalayaa LiveKit-kaaga. Menu > LiveKit-kaaga geli URL, Key iyo Secret, kadibna ku soo laabo. Qabyadaadu waa kaydsan tahay.",
                                style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
                            )
                            WideButton(text = "Fur LiveKit-kaaga", onClick = onOpenLivekit)
                        }
                    }
                    SectionTitle("Dooro ciyaarta")
                    ScrollableChips(
                        items = ORGANIZER_GAMES.map { it.title }, selected = gameIndex,
                        onSelect = { i ->
                            if (i != gameIndex) {
                                gameIndex = i
                                options = defaultOptions(ORGANIZER_GAMES[i])
                                details = details.copy(matchFormat = "best_of_1")
                            }
                        }
                    )
                    Text(
                        "Ciyaartoyda waxay ku biiri karaan kadib marka ay samaystaan ${game.title} account.",
                        style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
                    )
                    SectionTitle("Habka")
                    ScrollableChips(items = listOf("Fudud (4 tallaabo)", "Dhamaystiran (6)"), selected = if (advanced) 1 else 0, onSelect = { advanced = it == 1 })
                    Text(
                        if (advanced) "Dhamaystiran: waxaad dooranaysaa public/private, aqbalid, referee, abaalmarin, sponsor iyo xeerar."
                        else "Fudud: magac, tiro iyo nooc. Inta kale waa default (public, adigu referee, qof walba aqbalid).",
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                }

                Step.BASICS -> {
                    EgTextField(value = name, onValueChange = { name = it }, label = "Magaca tartanka (tusaale: First Tournament)")
                    EgTextField(
                        value = count, onValueChange = { count = it.filter { c -> c.isDigit() }.take(3) },
                        label = "Tirada ciyaartoyda (2 ilaa 100)", keyboardType = KeyboardType.Number, imeAction = ImeAction.Done
                    )
                    SectionTitle("Nooca tartanka")
                    ScrollableChips(items = FORMAT_LABELS, selected = formatIndex, onSelect = { formatIndex = it })
                    Text(
                        when (formatIndex) {
                            0 -> "Knockout: kii lumiya wuu baxayaa."
                            1 -> "Round Robin (sida Premier League): qof walba wuxuu la ciyaaraa qof walba. Guul 3, barbar 1, guuldarro 0; kan ugu dhibcaha badan ayaa guuleysta."
                            else -> "Round Robin + Knockout: koox-koox ayaa loo qaybiyaa (ugu yaraan 8 ciyaartoy), 2-ka ugu sareeya koox walba waxay galaan Knockout."
                        },
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                }

                Step.PLAY -> {
                    GameEssentials(game, options, { options = it }, details, { details = it })
                    if (advanced) GameAdvanced(game, options, { options = it })
                }

                Step.REGISTRATION -> {
                    SectionTitle("Cidda arki karta")
                    ScrollableChips(
                        items = listOf("Public (qof walba)", "Private (link keliya)"),
                        selected = if (isPrivate) 1 else 0, onSelect = { isPrivate = it == 1 }
                    )
                    Text(
                        if (isPrivate) "Private: tartanka lagama arko liiska. Waxaad helaysaa link/code oo aad u dirto cidda aad rabto; waxay toos ugu biirayaan."
                        else "Public: qof walba wuu arkaa.",
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                    ToggleCard(
                        title = "Aniga ayaa aqbalaya codsiyada",
                        on = approval, onChange = { approval = it },
                        textOn = "Qof kasta oo ku biirayo waxaad helaysaa codsi: Aqbal ama Diid.",
                        textOff = "Qof walba toos ayuu ku biirayaa ilaa tartanku buuxsamo."
                    )
                    Text(
                        "Haddii tartanku buuxsamo, ciyaartoyda dambe waxay galayaan liiska sugitaanka (ilaa 50) oo goob marka ay banaanaato ayaa loo galinayaa.",
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                    ToggleCard(
                        title = "Anigaa referee noqonaya",
                        on = iAmReferee, onChange = { iAmReferee = it },
                        textOn = "Adigu ayaa tartankaaga ka ahaanaya referee-ga.",
                        textOff = "Waad iska dhaafay. Referee-yada Koobkit ayaa ciyaaraha maamuli kara."
                    )
                    if (formatIndex != 0) {
                        ToggleCard(
                            title = "Laba wareeg (guri iyo safar)", on = twoLegs, onChange = { twoLegs = it },
                            textOn = "Kulan kasta waxaa la ciyaarayaa laba jeer.", textOff = "Hal wareeg."
                        )
                    }
                }

                Step.DETAILS -> {
                    TournamentDetailsForm(value = details, onChange = { details = it }, maxParticipants = count.toIntOrNull(), showMatchFormat = false)
                    Text(
                        "Ha gelin password, lambar kaar ama xog gaar ah.",
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                }

                Step.REVIEW -> {
                    EgCard(modifier = Modifier.fillMaxWidth()) {
                        Text(name.trim(), style = MaterialTheme.typography.titleLarge, color = EgTextPrimary)
                        Spacer(Modifier.height(6.dp))
                        SummaryLine("Ciyaarta", game.title)
                        SummaryLine("Ciyaartoyda", count.ifBlank { "?" })
                        SummaryLine("Nooca", FORMAT_LABELS[formatIndex] + if (formatIndex != 0 && twoLegs) " (laba wareeg)" else "")
                        SummaryLine("Match format", details.matchFormat.replace("best_of_", "Best of "))
                        SummaryLine("Qiimaha", "Bilaash (lacag lama bixiyo)")
                        SummaryLine("Cidda arki karta", if (isPrivate) "Private" else "Public")
                        SummaryLine("Codsiyada", if (approval) "Aniga ayaa aqbalaya" else "Qof walba toos")
                        SummaryLine("Referee", if (iAmReferee) "Aniga" else "Referee-yada Koobkit")
                        if (details.prizeText.isNotBlank()) SummaryLine("Abaalmarin", details.prizeText)
                        if (details.sponsorName.isNotBlank()) SummaryLine("Sponsor", details.sponsorName)
                    }
                    Text(
                        "Ha gelin password, lambar kaar ama xog gaar ah. Tartamada xun ama khiyaano ah waa la tirtiri karaa.",
                        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                    )
                    Text(
                        "Tartankan waa bilaash: ciyaartoy kasta wuxuu ku biiri karaa isagoo aan lacag bixin.",
                        style = MaterialTheme.typography.bodySmall, color = EgGreen
                    )
                    FormMessage(ui.error, null)
                    WideButton(
                        text = "Samee tartanka",
                        onClick = {
                            viewModel.submit(
                                game, name, count,
                                details.copy(rules = compileRules(game, options, details.rules)),
                                iAmReferee, isPrivate,
                                FORMAT_IDS[formatIndex], if (formatIndex != 0 && twoLegs) 2 else 1,
                                approval
                            )
                        },
                        loading = ui.submitting
                    )
                }
            }

            if (stepError != null) FormMessage(stepError, null)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (index > 0) {
                    WideOutlinedButton(text = "Dib", onClick = { stepError = null; step = index - 1 }, modifier = Modifier.weight(1f))
                }
                if (index < steps.size - 1) {
                    WideButton(
                        text = "Xiga",
                        onClick = {
                            val err = validate(steps[index])
                            stepError = err
                            if (err == null) step = index + 1
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = EgTextMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, color = EgTextPrimary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ToggleCard(title: String, on: Boolean, onChange: (Boolean) -> Unit, textOn: String, textOff: String) {
    EgCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = onChange)
            }
            Text(if (on) textOn else textOff, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
        }
    }
}
