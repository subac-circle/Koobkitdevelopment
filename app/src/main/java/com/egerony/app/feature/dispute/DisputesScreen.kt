package com.egerony.app.feature.dispute

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.dispute.DisputeCard
import com.egerony.app.data.dispute.DisputeDetail
import com.egerony.app.data.dispute.disputeReasonLabel
import com.egerony.app.data.dispute.disputeStatusLabel
import kotlinx.coroutines.launch

/** Menu > Cabashooyin: my disputes, and (for organizers / referees / moderators / owners) the queue to decide. */
@Composable
fun DisputesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val repo = app.container.disputeRepository
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(0) }
    var mine by remember { mutableStateOf<List<DisputeCard>?>(null) }
    var queue by remember { mutableStateOf<List<DisputeCard>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            try {
                mine = repo.mine(); queue = repo.queue(); error = null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.toUserMessage() }
        }
    }
    PollEffect(intervalMs = 15000, enabled = openId == null) { load() }

    val id = openId
    if (id != null) {
        DisputeDetailView(id = id, onBack = { openId = null; load() }, modifier = modifier)
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(title = "Cabashooyin", onBack = onBack)
        val q = queue.orEmpty()
        val openQ = q.count { it.status == "open" }
        val list = (if (tab == 0) mine else queue)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KkChip("Kuwayga", tab == 0, { tab = 0 })
                    KkChip(if (openQ > 0) "Dib u eeg ($openQ)" else "Dib u eeg", tab == 1, { tab = 1 })
                }
            }
            if (error != null) item { Text(error!!, color = EgLiveRed, fontSize = 13.sp) }
            if (list == null) {
                item { Text("Waa la soo rarayaa...", color = EgTextMuted, fontSize = 14.sp) }
            } else if (list.isEmpty()) {
                item {
                    Text(
                        if (tab == 0) "Cabasho ma jirto. Haddii ciyaar khalad ku jirto, ka fur Match Room-ka ama Matches."
                        else "Cabasho aad dib u eegto ma jirto.",
                        color = EgTextMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp)
                    )
                }
            } else {
                items(list, key = { (if (tab == 0) "m-" else "q-") + it.id }) { c -> DisputeRow(c) { openId = c.id } }
            }
        }
    }
}

@Composable
private fun DisputeRow(c: DisputeCard, onClick: () -> Unit) {
    KkCard(onClick = onClick, glow = c.status == "open") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(disputeReasonLabel(c.reason), color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                disputeStatusLabel(c.status, c.decision),
                color = if (c.status == "open") EgGreen else EgTextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
        }
        Text(
            (if (c.isDuel) "\u26A1 Quick Match: " else "") + c.players.joinToString(" vs ") { it.name }.ifBlank { c.tournamentName },
            color = EgTextMuted, fontSize = 12.sp
        )
        if (!c.reporterName.isNullOrBlank()) Text("Ka timid: ${c.reporterName}  \u2022  ${c.evidenceCount} sawir", color = EgTextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun DisputeDetailView(id: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val repo = app.container.disputeRepository
    val scope = rememberCoroutineScope()
    var d by remember { mutableStateOf<DisputeDetail?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var decision by remember { mutableStateOf("winner") }
    var user by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            try { d = repo.detail(id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.toUserMessage() }
        }
    }
    PollEffect(intervalMs = 20000) { load() }

    // the referee's screenshots of both players (saved automatically during / at the end of the match)
    var refShots by remember { mutableStateOf<List<com.egerony.app.data.stats.EvidenceItem>>(emptyList()) }
    val matchIdForShots = d?.matchId
    LaunchedEffect(matchIdForShots) {
        if (matchIdForShots != null) refShots = runCatching { app.container.statsRepository.evidence(matchIdForShots) }.getOrDefault(emptyList())
    }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(title = "Cabasho", onBack = onBack)
        val x = d
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (error != null) item { Text(error!!, color = EgLiveRed, fontSize = 13.sp) }
            if (x == null) {
                item { Text("Waa la soo rarayaa...", color = EgTextMuted, fontSize = 14.sp) }
                return@LazyColumn
            }
            item {
                KkCard {
                    Text(disputeReasonLabel(x.reason), color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(x.players.joinToString(" vs ") { it.name }, color = EgTextMuted, fontSize = 13.sp)
                    Text("Ka timid: ${x.reporterName ?: "?"}", color = EgTextMuted, fontSize = 12.sp)
                    if (!x.details.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(x.details, color = EgTextPrimary, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Xaalad: " + disputeStatusLabel(x.status, x.decision),
                        color = if (x.status == "open") EgGreen else EgSuccess, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                    if (!x.note.isNullOrBlank()) Text("Sabab: ${x.note}", color = EgTextMuted, fontSize = 12.sp)
                }
            }
            if (x.reports.isNotEmpty()) item {
                KkCard {
                    Text("Natiijooyinka la gudbiyay", color = EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    x.reports.forEach { r -> Text("${r.name}: ${r.my} - ${r.opp} (isaga / opponent)", color = EgTextMuted, fontSize = 12.sp) }
                }
            }
            if (x.checkins.isNotEmpty()) item {
                KkCard {
                    Text("Check-in", color = EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    x.checkins.forEach { c -> Text("\u2705 ${c.name}", color = EgTextMuted, fontSize = 12.sp) }
                }
            }
            item {
                KkCard {
                    Text("\uD83D\uDCF8 Screenshots-ka referee-ga (${refShots.size})", color = EgTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (refShots.isEmpty()) {
                        Text("Caddayn toos ah lama qaadin ciyaartan.", color = EgTextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    refShots.forEach { e ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Referee-gu wuxuu qoray: ${e.homeName ?: "A"} ${e.reportedHome ?: 0} - ${e.reportedAway ?: 0} ${e.awayName ?: "B"}",
                            color = EgTextMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp)
                        )
                        com.egerony.app.feature.live.EvidenceShot(e)
                    }
                }
            }
            val images = x.shots.map { "Screenshot: ${it.name}" to it } + x.evidence.map { "Caddayn: ${it.name}" to it }
            if (images.isEmpty()) item { Text("Sawir lama soo gelin.", color = EgTextMuted, fontSize = 12.sp) }
            items(images, key = { it.second.path }) { (label, img) ->
                Column {
                    Text(label, color = EgTextMuted, fontSize = 11.sp)
                    Spacer(Modifier.height(4.dp))
                    AsyncImage(
                        model = repo.imageUrl(img), contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black)
                    )
                }
            }
            if (x.canReview) item {
                KkCard(glow = true) {
                    Text("Go'aanka", color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    val opts = buildList {
                        add("winner" to "Dejii guule")
                        if (x.isDuel) add("replay" to "Dib u ciyaar")
                        add("warn" to "Digniin")
                        add("dismiss" to "Diid")
                    }
                    opts.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (k, l) -> KkChip(l, decision == k, { decision = k }) }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (decision == "winner" || decision == "warn") {
                        Text(if (decision == "winner") "Yaa guuleystay?" else "Yaa la ogaysiinayaa?", color = EgTextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            x.players.forEach { p -> KkChip(p.name, user == p.id, { user = p.id }) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    EgTextField(value = note, onValueChange = { if (it.length <= 300) note = it }, label = "Sabab (ikhtiyaari, ciyaartoyda ayaa arkaya)", singleLine = false, minLines = 2)
                    Spacer(Modifier.height(10.dp))
                    GoldButton(
                        if (busy) "..." else "Gudbi go'aanka",
                        onClick = {
                            busy = true; error = null
                            scope.launch {
                                try {
                                    repo.resolve(id, decision, if (decision == "winner" || decision == "warn") user else null, note)
                                    load()
                                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = e.toUserMessage() } finally { busy = false }
                            }
                        },
                        enabled = !busy && (decision == "dismiss" || decision == "replay" || user != null),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
