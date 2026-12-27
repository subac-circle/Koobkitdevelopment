package com.egerony.app.feature.duel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.util.toUserMessage
import kotlinx.coroutines.launch

/** "Challenge" on another player's profile: pick the game and the match format, then send. The other player gets a notification. */
@Composable
fun ChallengeDialog(userId: String, name: String, onDismiss: () -> Unit, onSent: () -> Unit) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val scope = rememberCoroutineScope()
    var game by remember { mutableStateOf("efootball") }
    var format by remember { mutableStateOf("best_of_1") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = EgSurface,
        title = { Text("\u2694\uFE0F Challenge $name", color = EgTextPrimary) },
        text = {
            Column {
                Text("Ciyaarta", color = EgTextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KkChip("eFootball", game == "efootball", { game = "efootball" })
                    KkChip("FC Mobile", game == "fcmobile", { game = "fcmobile" })
                }
                Spacer(Modifier.height(12.dp))
                Text("Nooca ciyaarta", color = EgTextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KkChip("Best of 1", format == "best_of_1", { format = "best_of_1" })
                    KkChip("Best of 3", format == "best_of_3", { format = "best_of_3" })
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error!!, color = EgLiveRed, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            app.container.duelRepository.challenge(userId, game, format)
                            onSent()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.toUserMessage()
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(if (busy) "..." else "Dir Challenge", color = EgGreen) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Jooji", color = EgTextMuted) } }
    )
}
