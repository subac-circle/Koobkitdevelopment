package com.egerony.app.feature.dispute

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.dispute.CheckinItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.OffsetDateTime

private fun deadlineMillis(iso: String?): Long? =
    iso?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}

/**
 * "Waan diyaar ahay" cards with the countdown to the start, and the no-show claim once the time is over.
 * [onlyMatch] = show only that match (the duel room); null = every match that waits for me (Matches hub).
 * Shows nothing when there is nothing to do.
 */
@Composable
fun CheckinSection(
    onlyMatch: String?,
    onOpenLive: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val repo = app.container.disputeRepository
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<CheckinItem>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var disputeFor by remember { mutableStateOf<CheckinItem?>(null) }
    var claimFor by remember { mutableStateOf<CheckinItem?>(null) }

    fun load() {
        scope.launch {
            try { items = repo.myCheckins() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    PollEffect(intervalMs = 5000) { load() }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; message = null
        scope.launch {
            try { block(); load() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.toUserMessage() } finally { busy = false }
        }
    }

    val shown = items.filter { onlyMatch == null || it.matchId == onlyMatch }
    if (shown.isEmpty() && message == null && error == null) return

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (message != null) Text(message!!, color = EgSuccess, fontSize = 13.sp)
        if (error != null) Text(error!!, color = EgLiveRed, fontSize = 13.sp)
        shown.forEach { c ->
            val end = deadlineMillis(c.deadline)
            val left = end?.let { it - now }
            KkCard(glow = !c.iCheckedIn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarImage(c.opponentPhoto, c.opponentName ?: c.tournamentName, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (c.isDuel) "\u26A1 ${c.opponentName ?: "Opponent"}" else c.tournamentName,
                            color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                        Text(if (c.isDuel) c.tournamentName else "vs ${c.opponentName ?: "?"}", color = EgTextMuted, fontSize = 12.sp, maxLines = 1)
                    }
                    if (left != null) {
                        Text(
                            if (left > 0) "\u23F1 ${clock(left)}" else "\u23F1 00:00",
                            color = if (left > 0) EgGreen else EgLiveRed, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (c.iCheckedIn) "\u2705 Adiga: diyaar" else "\u25CB Adiga: weli") + "    " +
                        (if (c.oppCheckedIn) "\u2705 Opponent: diyaar" else "\u25CB Opponent: weli"),
                    color = EgTextMuted, fontSize = 12.sp
                )
                if (c.disputed) {
                    Spacer(Modifier.height(6.dp))
                    Text("\u26A0\uFE0F Cabasho furan: garsooraha ayaa go'aan qaadanaya.", color = EgLiveRed, fontSize = 12.sp)
                } else {
                    Spacer(Modifier.height(10.dp))
                    if (!c.iCheckedIn) {
                        GoldButton("\u2705 Waan diyaar ahay", onClick = { run { repo.checkin(c.matchId) } }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    } else if (!c.oppCheckedIn && !c.canClaim) {
                        Text("Sugaya opponent-ka inuu diyaar noqdo...", color = EgTextMuted, fontSize = 12.sp)
                    }
                    if (c.canClaim) {
                        if (c.iCheckedIn) Spacer(Modifier.height(0.dp))
                        DarkButton("\uD83D\uDEAB Opponent-ku ma iman: u sheeg", onClick = { claimFor = c }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { onOpenLive(c.matchId) }) { Text("Gal LIVE", color = EgGreen, fontSize = 13.sp) }
                        TextButton(onClick = { disputeFor = c }) { Text("\u26A0\uFE0F Cabasho", color = EgTextMuted, fontSize = 13.sp) }
                    }
                }
            }
        }
    }

    claimFor?.let { c ->
        AlertDialog(
            onDismissRequest = { claimFor = null },
            containerColor = EgSurface,
            title = { Text("Opponent-ku ma iman?", color = EgTextPrimary) },
            text = {
                Text(
                    if (c.isDuel) "Haddii uu diyaar u ahayn waqtigii, waxaad ku guuleysanaysaa forfeit. Natiijadu waa dhamaystiran tahay."
                    else "Garsooraha ayaa go'aan ka qaadanaya. Waxaad ku dari kartaa caddayn.",
                    color = EgTextMuted
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    claimFor = null
                    run {
                        val r = repo.claimNoShow(c.matchId)
                        message = if (r == "won") "Waad guuleysatay: opponent-ku ma iman." else "Cabashada waa la gudbiyay. Garsooraha ayaa go'aan qaadanaya."
                    }
                }) { Text("Haa, u sheeg", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { claimFor = null }) { Text("Maya", color = EgGreen) } }
        )
    }
    disputeFor?.let { c ->
        DisputeDialog(matchId = c.matchId, onDismiss = { disputeFor = null }, onDone = { disputeFor = null; message = "Cabashada waa la gudbiyay."; load() })
    }
}
