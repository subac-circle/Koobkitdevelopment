package com.egerony.app.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.matchFormatLabel
import com.egerony.app.core.ui.ScrollableChips
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.TournamentDetailsInput

/**
 * The few game-specific choices of the "Samee tartan" form. The app picks sensible defaults for every one of them;
 * the organizer only has to confirm or change them. They are written into the tournament's rules text (header lines),
 * so every player sees them on the tournament page.
 */
data class GameOptions(
    val bestOf: String = "best_of_1",
    val duration: String = "10",
    val mode: String = "Squad",
    val map: String = "",
    val sport: String = "Football",
    val scoring: String = "Kills + Placement",
    val perspective: String = "TPP",
    val extraTime: String = "Haa"
)

val GameOptionsSaver = listSaver<GameOptions, String>(
    save = { listOf(it.bestOf, it.duration, it.mode, it.map, it.sport, it.scoring, it.perspective, it.extraTime) },
    restore = { GameOptions(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7]) }
)

private val BEST_OF = listOf("best_of_1", "best_of_3", "best_of_5")
private val DURATIONS = listOf("5", "8", "10", "15", "20")
private val MODES = listOf("Solo", "Duo", "Squad")
private val SPORTS = listOf("Football", "Basketball", "Volleyball", "Kale")

private fun maps(game: Game): List<String> = when (game) {
    Game.PUBG -> listOf("Erangel", "Miramar", "Sanhok", "Livik", "Random")
    Game.FREE_FIRE -> listOf("Bermuda", "Purgatory", "Kalahari", "Random")
    else -> emptyList()
}

fun isBattleRoyale(game: Game) = game == Game.PUBG || game == Game.FREE_FIRE
fun isFootballGame(game: Game) = game == Game.EFOOTBALL || game == Game.FC_MOBILE

/** Defaults the app uses when the organizer does not open "Advance settings". */
fun defaultOptions(game: Game): GameOptions = GameOptions(map = maps(game).firstOrNull().orEmpty())

/** The 2 game-specific essentials (the 3 others are name, number of players and format, shown by the screen). */
@Composable
fun GameEssentials(game: Game, value: GameOptions, onChange: (GameOptions) -> Unit, details: TournamentDetailsInput, onDetails: (TournamentDetailsInput) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            isBattleRoyale(game) -> {
                SectionTitle("Mode")
                ScrollableChips(MODES, MODES.indexOf(value.mode).coerceAtLeast(0), { onChange(value.copy(mode = MODES[it])) })
                SectionTitle("Map")
                val m = maps(game)
                ScrollableChips(m, m.indexOf(value.map).coerceAtLeast(0), { onChange(value.copy(map = m[it])) })
            }
            game == Game.SPORT -> {
                SectionTitle("Nooca isboortiga")
                ScrollableChips(SPORTS, SPORTS.indexOf(value.sport).coerceAtLeast(0), { onChange(value.copy(sport = SPORTS[it])) })
                BestOfAndDuration(value, onChange, details, onDetails)
            }
            else -> BestOfAndDuration(value, onChange, details, onDetails)
        }
    }
}

@Composable
private fun BestOfAndDuration(value: GameOptions, onChange: (GameOptions) -> Unit, details: TournamentDetailsInput, onDetails: (TournamentDetailsInput) -> Unit) {
    SectionTitle("Match format")
    ScrollableChips(
        BEST_OF.map { matchFormatLabel(it) },
        BEST_OF.indexOf(details.matchFormat).coerceAtLeast(0),
        { onDetails(details.copy(matchFormat = BEST_OF[it])) }
    )
    SectionTitle("Muddada ciyaarta (daqiiqo)")
    ScrollableChips(DURATIONS, DURATIONS.indexOf(value.duration).coerceAtLeast(0), { onChange(value.copy(duration = DURATIONS[it])) })
}

/** Extra game-specific choices, shown only inside "Advance settings". */
@Composable
fun GameAdvanced(game: Game, value: GameOptions, onChange: (GameOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            isBattleRoyale(game) -> {
                SectionTitle("Nidaamka dhibcaha")
                val s = listOf("Kills + Placement", "Kills keliya", "Placement keliya")
                ScrollableChips(s, s.indexOf(value.scoring).coerceAtLeast(0), { onChange(value.copy(scoring = s[it])) })
                if (game == Game.PUBG) {
                    SectionTitle("Perspective")
                    ScrollableChips(listOf("TPP", "FPP"), if (value.perspective == "FPP") 1 else 0, { onChange(value.copy(perspective = if (it == 1) "FPP" else "TPP")) })
                }
            }
            else -> {
                SectionTitle("Extra time / Penalties (haddii barbar ku dhamaado)")
                ScrollableChips(listOf("Haa", "Maya"), if (value.extraTime == "Maya") 1 else 0, { onChange(value.copy(extraTime = if (it == 1) "Maya" else "Haa")) })
            }
        }
    }
}

/** The big button that opens / closes the advanced part. */
@Composable
fun AdvanceSettingsButton(open: Boolean, onToggle: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DarkButton(
            text = if (open) "\u2699\uFE0F Advance settings  \u25B2" else "\u2699\uFE0F Advance settings  \u25BC",
            onClick = onToggle,
            modifier = Modifier.fillMaxWidth(),
            height = 56.dp
        )
        if (!open) {
            Text(
                "Haddii aadan gelin, app-ku wuxuu isticmaalayaa default-ka: public, adigu referee, hal hal, daawadayaal xad la'aan, region open, abaalmarin la'aan.",
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
    }
}

/** Header lines written in front of the rules text so players see the game settings. */
fun compileRules(game: Game, o: GameOptions, userRules: String): String {
    val lines = buildList {
        when {
            isBattleRoyale(game) -> {
                add("Mode: ${o.mode}")
                if (o.map.isNotBlank()) add("Map: ${o.map}")
                add("Dhibcaha: ${o.scoring}")
                if (game == Game.PUBG) add("Perspective: ${o.perspective}")
            }
            game == Game.SPORT -> {
                add("Isboorti: ${o.sport}")
                add("Muddada ciyaarta: ${o.duration} daqiiqo")
                add("Extra time / Penalties: ${o.extraTime}")
            }
            else -> {
                add("Muddada ciyaarta: ${o.duration} daqiiqo")
                add("Extra time / Penalties: ${o.extraTime}")
            }
        }
    }
    val head = lines.joinToString("\n")
    val rest = userRules.trim()
    return (if (rest.isEmpty()) head else "$head\n\n$rest").take(4000)
}
