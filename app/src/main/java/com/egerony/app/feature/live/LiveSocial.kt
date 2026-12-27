package com.egerony.app.feature.live

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.stats.MatchComment
import com.egerony.app.data.stats.MatchDetails
import com.egerony.app.data.stats.ReactionCounts
import com.egerony.app.data.stats.StatsRepository
import com.egerony.app.data.stats.gameName
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.feature.stats.ResultCardDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val REACTIONS = listOf("\u2764\uFE0F", "\uD83D\uDD25", "\uD83D\uDE2E", "\uD83D\uDC4F")

@Composable
private fun statsRepo(): StatsRepository =
    (LocalContext.current.applicationContext as KoobkitApplication).container.statsRepository

/** Small optional strip over the live video: 4 reactions + a comments button. Not a feed. */
@Composable
fun ReactionStrip(matchId: String, modifier: Modifier = Modifier) {
    val repo = statsRepo()
    val scope = rememberCoroutineScope()
    var counts by remember { mutableStateOf(ReactionCounts()) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var showComments by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(matchId, hidden) {
        if (hidden) return@LaunchedEffect
        while (true) {
            runCatching { repo.reactionCounts(matchId) }.getOrNull()?.let { counts = it }
            delay(3_000L)
        }
    }
    LaunchedEffect(note) { if (note != null) { delay(2_500L); note = null } }

    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        note?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = EgTextPrimary,
                modifier = Modifier.background(EgSurface, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
            Spacer(Modifier.padding(top = 4.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.background(EgSurface.copy(alpha = 0.85f), RoundedCornerShape(22.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            if (!hidden) {
                REACTIONS.forEach { e ->
                    val n = counts.total[e] ?: 0
                    val hot = (counts.recent[e] ?: 0) > 0
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable {
                                scope.launch {
                                    runCatching { repo.react(matchId, e) }
                                        .onFailure { note = it.toUserMessage() }
                                        .onSuccess { runCatching { repo.reactionCounts(matchId) }.getOrNull()?.let { counts = it } }
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(e, style = MaterialTheme.typography.titleMedium)
                        if (n > 0) Text("$n", style = MaterialTheme.typography.labelSmall,
                            color = if (hot) EgGreen else EgTextMuted, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }
            Text("\uD83D\uDCAC", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clickable { showComments = true }.padding(horizontal = 4.dp))
            Text(if (hidden) "\uD83D\uDE48" else "\u2715", style = MaterialTheme.typography.labelMedium, color = EgTextMuted,
                modifier = Modifier.clickable { hidden = !hidden }.padding(horizontal = 4.dp))
        }
    }
    if (showComments) CommentsDialog(matchId) { showComments = false }
}

@Composable
fun CommentsDialog(matchId: String, onDismiss: () -> Unit) {
    val repo = statsRepo()
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<MatchComment>>(emptyList()) }
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    suspend fun load() { runCatching { repo.comments(matchId) }.getOrNull()?.let { list = it } }
    LaunchedEffect(matchId) { while (true) { load(); delay(4_000L) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Faallooyin") },
        text = {
            Column {
                if (list.isEmpty()) {
                    Text("Weli faallo ma jirto.", color = EgTextMuted, style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list, key = { it.id }) { c ->
                            Row(verticalAlignment = Alignment.Top) {
                                AvatarImage(url = c.avatarUrl, name = c.name, size = 28.dp)
                                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(c.name, style = MaterialTheme.typography.labelMedium, color = EgGreen, fontWeight = FontWeight.Bold)
                                    Text(c.body, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
                                }
                                if (c.canHide) {
                                    Text("\uD83D\uDDD1", modifier = Modifier.clickable {
                                        scope.launch {
                                            runCatching { repo.commentHide(c.id) }.onFailure { error = it.toUserMessage() }
                                            load()
                                        }
                                    }.padding(4.dp))
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = EgLiveRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                Spacer(Modifier.padding(top = 8.dp))
                EgTextField(value = text, onValueChange = { if (it.length <= 200) text = it }, label = "Qor faallo (200 xaraf)")
                Spacer(Modifier.padding(top = 8.dp))
                WideButton(text = "Dir", loading = sending, enabled = text.isNotBlank(), onClick = {
                    sending = true; error = null
                    scope.launch {
                        runCatching { repo.commentAdd(matchId, text.trim()) }
                            .onSuccess { text = "" }
                            .onFailure { error = it.toUserMessage() }
                        load(); sending = false
                    }
                })
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xidh") } }
    )
}

/** Tap a bracket match: players, score, status (LIVE), referee, time, format, Watch / Result Card. */
@Composable
fun MatchDetailsDialog(m: BracketMatch, onOpenLive: (String) -> Unit, onDismiss: () -> Unit) {
    val repo = statsRepo()
    var d by remember { mutableStateOf<MatchDetails?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf(false) }
    var evidenceCount by remember { mutableStateOf(0) }
    var showEvidence by remember { mutableStateOf(false) }
    LaunchedEffect(m.id) {
        d = runCatching { repo.matchDetails(m.id) }.getOrNull(); loaded = true
        evidenceCount = runCatching { repo.evidence(m.id).size }.getOrDefault(0)
    }

    val live = (d?.status ?: m.status) == "live"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ciyaarta", modifier = Modifier.weight(1f))
                if (live) Text("LIVE", color = EgTextPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(EgLiveRed, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailSide(m.homeName ?: "Sugaya...", m.homeScore, m.homeWon)
                DetailSide(m.awayName ?: if (m.isBye) "Bye" else "Sugaya...", m.awayScore, m.awayWon)
                Spacer(Modifier.padding(top = 4.dp))
                val dd = d
                if (dd != null) {
                    DetailLine("Ciyaar", gameName(dd.game))
                    dd.matchFormat?.let { DetailLine("Nooca", formatLabel(it)) }
                    dd.referee?.let { DetailLine("Garsoore", it) }
                    (dd.scheduledAt)?.let { DetailLine("Waqtiga", formatDateTime(it)) }
                    if (dd.comments > 0) DetailLine("Faallooyin", "${dd.comments}")
                } else if (loaded) {
                    Text("Faahfaahin dheeraad ah lama helin.", color = EgTextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row {
                if (live) TextButton(onClick = { onDismiss(); onOpenLive(m.id) }) { Text("Gal LIVE") }
                if (evidenceCount > 0) TextButton(onClick = { showEvidence = true }) { Text("\uD83D\uDCF8 $evidenceCount") }
                if (d?.canCard == true) TextButton(onClick = { card = true }) { Text("\uD83C\uDFC6 Result Card") }
                if (d != null && (live || d?.status == "finished")) TextButton(onClick = { comments = true }) { Text("\uD83D\uDCAC") }
                TextButton(onClick = onDismiss) { Text("Xidh") }
            }
        }
    )
    if (showEvidence) EvidenceDialog(m.id) { showEvidence = false }
    if (card) ResultCardDialog(matchId = m.id, onDismiss = { card = false })
    if (comments) CommentsDialog(m.id) { comments = false }
}

private fun formatLabel(f: String) = when (f) {
    "best_of_1" -> "1 ciyaar"; "best_of_3" -> "Best of 3"; "best_of_5" -> "Best of 5"; else -> f
}

@Composable
private fun DetailSide(name: String, score: Int?, won: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(name, style = MaterialTheme.typography.titleMedium, color = if (won) EgGreen else EgTextPrimary,
            fontWeight = if (won) FontWeight.ExtraBold else FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(score?.toString() ?: "-", style = MaterialTheme.typography.titleMedium, color = if (won) EgGreen else EgTextPrimary)
    }
}

@Composable
private fun DetailLine(k: String, v: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(k, color = EgTextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(80.dp))
        Text(v, color = EgTextPrimary, style = MaterialTheme.typography.bodySmall)
    }
}


/** Screenshots of the players' screens taken when the referee ended the match, next to the score the referee entered. */
@Composable
fun EvidenceDialog(matchId: String, onDismiss: () -> Unit) {
    val repo = statsRepo()
    var items by remember { mutableStateOf<List<com.egerony.app.data.stats.EvidenceItem>?>(null) }
    LaunchedEffect(matchId) { items = runCatching { repo.evidence(matchId) }.getOrDefault(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("\uD83D\uDCF8 Caddaymaha ciyaarta") },
        text = {
            val list = items
            if (list == null) {
                Text("Waa la soo rarayaa...", color = EgTextMuted)
            } else if (list.isEmpty()) {
                Text("Caddayn ma jirto.", color = EgTextMuted)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.heightIn(max = 460.dp)) {
                    items(list, key = { it.id }) { e -> EvidenceShot(e) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xidh") } }
    )
}


/** One screenshot: the player's NAME on top, the picture below, then what the referee had entered at that moment. */
@Composable
fun EvidenceShot(e: com.egerony.app.data.stats.EvidenceItem) {
    val repo = statsRepo()
    var bmp by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(e.path) {
        runCatching { repo.evidenceBytes(e.path) }
            .onSuccess { b -> bmp = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
            .onFailure { failed = true }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            e.subjectName ?: "-", color = EgGreen, fontWeight = FontWeight.ExtraBold,
            style = MaterialTheme.typography.titleMedium, maxLines = 1
        )
        Spacer(Modifier.padding(top = 4.dp))
        val b = bmp
        if (b != null) {
            androidx.compose.foundation.Image(
                bitmap = b, contentDescription = e.subjectName, modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp)).background(EgSurface)
            )
        } else {
            Text(if (failed) "Sawirka lama heli karo." else "...", color = EgTextMuted)
        }
        e.createdAt?.let {
            Text(
                (if (e.kind == "final") "Natiijada ugu dambaysay \u2022 " else "Inta ciyaarta socotay \u2022 ") + formatDateTime(it),
                color = EgTextMuted, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
