package com.egerony.app.feature.dispute

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.util.ImageUtil
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.dispute.DISPUTE_REASONS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Open a dispute for one match: reason, short details and up to 3 pictures as proof. */
@Composable
fun DisputeDialog(matchId: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as KoobkitApplication
    val repo = app.container.disputeRepository
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("wrong_result") }
    var details by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && picked.size < 3) picked = picked + uri
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = EgSurface,
        title = { Text("\u26A0\uFE0F Cabasho", color = EgTextPrimary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Sababta", color = EgTextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                DISPUTE_REASONS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (key, label) -> KkChip(label, reason == key, { reason = key }) }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(6.dp))
                EgTextField(
                    value = details, onValueChange = { if (it.length <= 500) details = it }, label = "Faahfaahin (ikhtiyaari)",
                    singleLine = false, minLines = 3
                )
                Spacer(Modifier.height(10.dp))
                Text("Caddayn: ${picked.size}/3 sawir", color = EgTextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !busy && picked.size < 3, onClick = { picker.launch("image/*") }) { Text("\uD83D\uDCCE Ku dar sawir", color = EgGreen) }
                    if (picked.isNotEmpty()) TextButton(enabled = !busy, onClick = { picked = emptyList() }) { Text("Tirtir", color = EgTextMuted) }
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = EgLiveRed, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        try {
                            val id = repo.open(matchId, reason, details)
                            // the dispute exists now; a failed picture must not lose it
                            var failed = 0
                            picked.forEach { uri ->
                                try {
                                    val jpeg = withContext(Dispatchers.IO) { ImageUtil.prepareJpeg(ctx.contentResolver, uri, 1600, 80) }
                                    repo.addEvidence(id, jpeg)
                                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { failed++ }
                            }
                            if (failed > 0) { error = "Cabashada waa la gudbiyay, laakiin $failed sawir lama soo gelin." ; busy = false; onDone() } else onDone()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.toUserMessage(); busy = false
                        }
                    }
                }
            ) { Text(if (busy) "..." else "Gudbi cabasho", color = EgGreen) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Jooji", color = EgTextMuted) } }
    )
}
