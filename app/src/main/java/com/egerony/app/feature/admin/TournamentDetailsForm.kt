package com.egerony.app.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.matchFormatLabel
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.model.refereesNeeded

/** Keeps the form when the screen is rotated (use with rememberSaveable). */
val TournamentDetailsSaver = listSaver<TournamentDetailsInput, String>(
    save = { listOf(it.description, it.matchFormat, it.region, it.rules, it.prizeText, it.sponsorName, it.sponsorDetails, it.maxViewers, it.runMode) },
    restore = { TournamentDetailsInput(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it.getOrElse(7) { "" }, it.getOrElse(8) { "sequential" }) }
)

private val MATCH_FORMATS = listOf("best_of_1", "best_of_3", "best_of_5", "best_of_7")

/**
 * The facts of a tournament besides name and size: description, match format, region, game rules, entry fee,
 * prize and sponsor. Used when an admin creates a tournament and when he edits an open one.
 */
@Composable
fun TournamentDetailsForm(
    value: TournamentDetailsInput,
    onChange: (TournamentDetailsInput) -> Unit,
    /** Number of players the tournament has room for (used to work out how many referees are needed). */
    maxParticipants: Int? = null,
    /** false when the match format is already chosen elsewhere (the game forms). */
    showMatchFormat: Boolean = true
) {
    var paidNote by remember { mutableStateOf(false) }
    var limitPick by remember { mutableStateOf(false) }
    val limited = limitPick || value.maxViewers.isNotBlank()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Faahfaahinta tartanka")
        EgTextField(
            value = value.description,
            onValueChange = { onChange(value.copy(description = it.take(500))) },
            label = "Faahfaahin gaaban (ikhtiyaari)",
            imeAction = ImeAction.Default,
            singleLine = false,
            minLines = 2
        )
        if (showMatchFormat) {
            SectionTitle("Match format")
            ScrollableChips(
                items = MATCH_FORMATS.map { matchFormatLabel(it) },
                selected = MATCH_FORMATS.indexOf(value.matchFormat).coerceAtLeast(0),
                onSelect = { onChange(value.copy(matchFormat = MATCH_FORMATS[it])) }
            )
        }
        EgTextField(
            value = value.region,
            onValueChange = { onChange(value.copy(region = it.take(40))) },
            label = "Region (open = adduunka oo dhan)"
        )
        EgTextField(
            value = value.rules,
            onValueChange = { onChange(value.copy(rules = it.take(4000))) },
            label = "Game rules (xeerarka ciyaarta)",
            imeAction = ImeAction.Default,
            singleLine = false,
            minLines = 4
        )
        SectionTitle("Entry fee")
        ScrollableChips(
            items = listOf("Free (\$0)", "Paid (dhawaan)"),
            selected = 0,
            onSelect = { paidNote = it == 1 }
        )
        if (paidNote) {
            Text(
                text = "Tartamada lacagta leh waa la dhisi doonaa dhawaan. Hadda waa bilaash kaliya.",
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
        SectionTitle("Daawadayaasha LIVE")
        // 0 = Xad la'aan, 1..4 = 10 / 20 / 50 / 100, 5 = another number
        val presets = listOf(10, 20, 50, 100)
        val presetIndex = when {
            value.maxViewers.isBlank() -> if (limitPick) 5 else 0
            value.maxViewers.toIntOrNull() in presets -> presets.indexOf(value.maxViewers.toIntOrNull()) + 1
            else -> 5
        }
        ScrollableChips(
            items = listOf("Xad la'aan", "10", "20", "50", "100", "Tiro kale"),
            selected = presetIndex,
            onSelect = {
                when (it) {
                    0 -> { limitPick = false; onChange(value.copy(maxViewers = "")) }
                    5 -> { limitPick = true; if (value.maxViewers.toIntOrNull() in presets) onChange(value.copy(maxViewers = "")) }
                    else -> { limitPick = false; onChange(value.copy(maxViewers = presets[it - 1].toString())) }
                }
            }
        )
        if (presetIndex == 5) {
            EgTextField(
                value = value.maxViewers,
                onValueChange = { onChange(value.copy(maxViewers = it.filter { c -> c.isDigit() }.take(6))) },
                label = "Ugu badnaan inta qof ee daawan karta (min 2)",
                keyboardType = KeyboardType.Number
            )
        }
        Text(
            text = if (presetIndex == 0) {
                "Xad ma leh: qof kasta ayaa daawan kara. Haddii LiveKit-kaaga aad adigu maamusho, halkan xad ku dhig."
            } else {
                "Ugu yaraan 2 daawade. Ciyaartoyda iyo refreeska looma tirinayo. Hadda jooga room-ka ayaa la tiriyaa: qof baxay meeshiisa waa banaanaanaysaa. Marka xaddigu buuxsamo, qof kale wuxuu arkayaa \"Live-kan wuu buuxaa\"."
            },
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
        SectionTitle("Habka kulamada LIVE")
        ScrollableChips(
            items = listOf("Hal hal (1 referee)", "Isku mar (referee kulan walba)"),
            selected = if (value.runMode == "parallel") 1 else 0,
            onSelect = { onChange(value.copy(runMode = if (it == 1) "parallel" else "sequential")) }
        )
        val needed = refereesNeeded(value.runMode, maxParticipants)
        Text(
            text = if (value.runMode == "parallel") {
                "Kulamada wareegga la xiriira (A vs B, C vs D...) waxay isla markiiba noqonayaan LIVE. " +
                    "Loo baahan yahay: $needed referee (mid kulan kasta). Adigu mid ayaad noqon kartaa, kuwa kalena waxaad ku dari kartaa Referee-yada tartanka."
            } else {
                "Kulan keliya ayaa LIVE ah mar kasta: A vs B marka uu dhamaado ayaa C vs D bilaabanaya. Loo baahan yahay: 1 referee."
            },
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
        SectionTitle("Sponsor & abaalmarin (ikhtiyaari)")
        EgTextField(
            value = value.prizeText,
            onValueChange = { onChange(value.copy(prizeText = it.take(200))) },
            label = "Abaalmarinta (tusaale: \$50)"
        )
        EgTextField(
            value = value.sponsorName,
            onValueChange = { onChange(value.copy(sponsorName = it.take(80))) },
            label = "Magaca sponsor-ka (ka bixiya abaalmarinta)"
        )
        EgTextField(
            value = value.sponsorDetails,
            onValueChange = { onChange(value.copy(sponsorDetails = it.take(1000))) },
            label = "Faahfaahinta sponsor-ka (xiriir, iwm)",
            imeAction = ImeAction.Default,
            singleLine = false,
            minLines = 2
        )
    }
}
