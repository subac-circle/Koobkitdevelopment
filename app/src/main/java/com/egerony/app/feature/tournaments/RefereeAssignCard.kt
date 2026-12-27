package com.egerony.app.feature.tournaments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.data.model.BracketMatch

/**
 * Organizer, tournament where the matches go live TOGETHER: one referee per match. Shows who referees each match that
 * has not started yet. "Si toos ah" = the app picks a free referee when the matches start.
 * candidates = (user id, name) of the referees: the organizer (when he refs) and the tournament's referees.
 */
@Composable
fun RefereeAssignCard(
    matches: List<BracketMatch>,
    candidates: List<Pair<String, String>>,
    onPick: (matchId: String, refereeId: String?) -> Unit,
    enabled: Boolean
) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Referee kulan walba",
            style = MaterialTheme.typography.titleMedium,
            color = EgTextPrimary
        )
        val needed = matches.size
        val have = candidates.size
        Text(
            text = "Kulamadan isku mar ayay LIVE noqonayaan, sidaa darteed kulan walba wuxuu u baahan yahay referee gooni ah. " +
                "Loo baahan yahay: $needed, jira: $have.",
            style = MaterialTheme.typography.bodyMedium,
            color = EgTextMuted
        )
        if (have < needed) {
            Text(
                text = "Referee-yo kuma filna. Ku dar Referee-yo (Referee-yada tartanka, hoose) ama dooro \"Hal hal\" markaad tafatirayso tartanka.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgAccent
            )
        }
        Spacer(Modifier.height(8.dp))
        matches.forEach { m ->
            var open by remember(m.id) { mutableStateOf(false) }
            val current = candidates.firstOrNull { it.first == m.refereeId }?.second
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${m.homeName} vs ${m.awayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextPrimary
                    )
                    Text(
                        text = "Wareeg ${m.round}, kulan ${m.matchIndex}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
                Box {
                    OutlinedButton(onClick = { open = true }, enabled = enabled) {
                        Text(current ?: "Si toos ah")
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        DropdownMenuItem(
                            text = { Text("Si toos ah") },
                            onClick = { open = false; onPick(m.id, null) }
                        )
                        candidates.forEach { (id, name) ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = { open = false; onPick(m.id, id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
