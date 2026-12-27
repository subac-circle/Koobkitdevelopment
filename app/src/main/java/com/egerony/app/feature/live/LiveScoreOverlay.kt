package com.egerony.app.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.egerony.app.data.model.LiveScore

/**
 * Small scoreboard on top of the video. Everyone sees the score; the owner / referee also get
 * "+ goal" and "- goal" buttons for each side.
 */
@Composable
fun LiveScoreOverlay(
    score: LiveScore,
    isStaff: Boolean,
    onGoal: (side: String, delta: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val home = score.homeName ?: "Home"
    val away = score.awayName ?: "Away"
    Column(
        modifier = modifier
            .background(Color(0xCC000000), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$home  ${score.home} - ${score.away}  $away",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White
        )
        if (isStaff) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onGoal("home", -1) }) { Text("-", color = Color.White) }
                TextButton(onClick = { onGoal("home", 1) }) { Text("+ Goal $home", color = Color.White) }
                TextButton(onClick = { onGoal("away", 1) }) { Text("+ Goal $away", color = Color.White) }
                TextButton(onClick = { onGoal("away", -1) }) { Text("-", color = Color.White) }
            }
        }
    }
}

/**
 * Referee controls, one strip per side: the top strip is A (home), the bottom strip is B (away).
 * "+ Goal" gives that side a goal; "Tir" removes the last one (a mistake).
 */
@Composable
fun RefereeGoalStrip(
    name: String,
    goals: Int,
    onPlus: () -> Unit,
    onMinus: () -> Unit,
    modifier: Modifier = Modifier,
    unit: String = "Goal"
) {
    // no black panel: a small shadowed name + two buttons (+ / -) straight over the picture
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "$name \u00B7 $goals", color = Color.White, style = MaterialTheme.typography.labelLarge.copy(shadow = shadow),
            maxLines = 1, modifier = Modifier.weight(1f)
        )
        androidx.compose.material3.OutlinedButton(
            onClick = onMinus, enabled = goals > 0,
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = Color(0x66000000))
        ) { Text("\u2212 $unit", color = Color.White) }
        androidx.compose.material3.Button(onClick = onPlus) { Text("+ $unit") }
    }
}
