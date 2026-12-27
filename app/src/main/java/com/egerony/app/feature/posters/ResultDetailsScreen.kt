package com.egerony.app.feature.posters

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.stats.ResultDetails
import com.egerony.app.data.stats.gameName
import com.egerony.app.feature.live.EfBlue
import com.egerony.app.feature.live.EfRed
import com.egerony.app.feature.live.EfYellow
import com.egerony.app.feature.stats.ResultCardDialog

/** Tap a finished tournament poster: players, goals, how long it lasted, start / end time, prize, sponsor, all matches. */
@Composable
fun ResultDetailsScreen(tournamentId: String, onBack: () -> Unit, onOpenTournament: (String) -> Unit) {
    val repo = (LocalContext.current.applicationContext as KoobkitApplication).container.statsRepository
    var d by remember { mutableStateOf<ResultDetails?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var card by remember { mutableStateOf(false) }
    var shots by remember { mutableStateOf<List<com.egerony.app.data.stats.EvidenceItem>>(emptyList()) }
    LaunchedEffect(tournamentId) { shots = runCatching { repo.tournamentEvidence(tournamentId) }.getOrDefault(emptyList()) }
    LaunchedEffect(tournamentId, retry) {
        loading = true; error = null
        runCatching { repo.resultDetails(tournamentId) }
            .onSuccess { d = it; if (it == null) error = "Faahfaahin lama helin." }
            .onFailure { error = it.toUserMessage() }
        loading = false
    }

    Column(modifier = Modifier.fillMaxSize().background(EgBackground)) {
        KkTopBar(title = "Natiijada tartanka", onBack = onBack)
        val r = d
        if (r == null) {
            LoadingOrError(loading, error, onRetry = { retry++ })
            return@Column
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // header: name + winner
            KkCard(glow = true) {
                Text(gameName(r.game).uppercase(), color = EfYellow, fontSize = 12.sp, fontWeight = FontWeight.Black)
                Text(r.name, color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                r.organizer?.let { Text("Abaabule: $it", color = EgTextMuted, fontSize = 13.sp) }
            }
            // the final
            val f = r.finalMatch
            if (f.homeName != null && f.awayName != null) {
                KkCard {
                    Text("\uD83D\uDCCB Natiijada referee-ga \u2022 Final-ka", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Side(f.homePhoto, f.homeName, EfBlue, f.winnerName == f.homeName, Modifier.weight(1f))
                        Text(
                            "${f.homeScore ?: 0} - ${f.awayScore ?: 0}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Side(f.awayPhoto, f.awayName, EfRed, f.winnerName == f.awayName, Modifier.weight(1f))
                    }
                    if (!f.winnerName.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text("\uD83D\uDC51 Guulaystaha: ${f.winnerName}", color = EgGreen, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
                    var sharingImg by remember { mutableStateOf(false) }
                    val shareScope = rememberCoroutineScope()
                    val shareCtx = LocalContext.current
                    Spacer(Modifier.height(10.dp))
                    WideButton(
                        text = if (sharingImg) "..." else "\uD83D\uDCE4 La wadaag natiijada (sawir)", enabled = !sharingImg,
                        onClick = {
                            sharingImg = true
                            shareScope.launch {
                                try { shareTournamentResultImage(shareCtx, r) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
                                    android.widget.Toast.makeText(shareCtx, "Sawirka lama samayn karin", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                sharingImg = false
                            }
                        }
                    )
                    f.matchId?.let { mid ->
                        Spacer(Modifier.height(10.dp))
                        WideOutlinedButton(text = "\uD83C\uDFC6 Result Card", onClick = { card = true })
                        if (card) ResultCardDialog(matchId = mid, onDismiss = { card = false })
                    }
                }
            }
            // time
            KkCard {
                Text("\u23F1 Waqtiga", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                r.startedAt?.let { Line("Bilowday", formatDateTime(it)) }
                r.finishedAt?.let { Line("Dhamaaday", formatDateTime(it)) }
                f.durationMin?.let { Line("Final-ku wuxuu socday", "$it daqiiqo") }
                if (r.startedAt == null && r.finishedAt == null && f.durationMin == null) Line("Waqtiga", "Lama diiwaan gelin")
            }
            // prize + sponsor
            val prize = prizeLine(r)
            if (prize != null || !r.sponsorName.isNullOrBlank()) {
                KkCard {
                    if (prize != null) {
                        Text("\uD83C\uDFC6 Abaalmarinta guulaystaha", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text(prize, color = EfYellow, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                    if (!r.sponsorName.isNullOrBlank()) {
                        if (prize != null) Spacer(Modifier.height(12.dp))
                        Text("\uD83E\uDD1D Sponsor", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text(r.sponsorName, color = EgGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (!r.sponsorDetails.isNullOrBlank()) Text(r.sponsorDetails, color = EgTextMuted, fontSize = 13.sp)
                    }
                }
            }
            // numbers
            KkCard {
                Text("\uD83D\uDCCA Tirooyinka", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("${r.joined}", "Ciyaartoy")
                    Stat("${r.matchesPlayed}", "Ciyaar")
                    Stat("${r.goalsTotal}", "Goals")
                    Stat("${r.viewers}", "Daawadayaal")
                    Stat("${r.watchMinutes}", "Daqiiqad la daawaday")
                }
            }
            // all matches
            if (r.matches.isNotEmpty()) {
                KkCard {
                    Text("\uD83D\uDCCB Dhammaan ciyaaraha", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    r.matches.groupBy { it.round }.toSortedMap().forEach { (round, list) ->
                        Spacer(Modifier.height(10.dp))
                        Text("Wareegga $round", color = EgTextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        list.forEach { m ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.home ?: "?", color = if (m.homeWon) EgGreen else EgTextPrimary, fontWeight = if (m.homeWon) FontWeight.ExtraBold else FontWeight.Normal,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${m.homeScore ?: 0} - ${m.awayScore ?: 0}", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 8.dp))
                                Text(m.away ?: "?", color = if (m.awayWon) EgGreen else EgTextPrimary, fontWeight = if (m.awayWon) FontWeight.ExtraBold else FontWeight.Normal,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            // screenshots of both players, name on top of each picture
            KkCard {
                Text("\uD83D\uDCF8 Screenshots-ka ciyaartoyda", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                if (shots.isEmpty()) {
                    Text("Caddayn ma jirto tartankan.", color = EgTextMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                } else {
                    shots.groupBy { it.matchId }.values.forEach { group ->
                        val g = group.first()
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Wareegga ${g.round}: ${g.homeName ?: "A"} vs ${g.awayName ?: "B"}",
                            color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp
                        )
                        Text(
                            "Referee-gu wuxuu qoray: ${g.reportedHome ?: 0} - ${g.reportedAway ?: 0}",
                            color = EgTextMuted, fontSize = 12.sp
                        )
                        group.forEach { e ->
                            Spacer(Modifier.height(10.dp))
                            com.egerony.app.feature.live.EvidenceShot(e)
                        }
                    }
                }
            }
            WideButton(text = "Fur tartanka (bracket)", onClick = { onOpenTournament(tournamentId) })
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun prizeLine(r: ResultDetails): String? = when {
    !r.prizeText.isNullOrBlank() && r.prizeText.trim() != "$0" -> r.prizeText
    r.prizeCents > 0 -> "%s %.2f".format(r.currency, r.prizeCents / 100.0)
    else -> null
}

@Composable
private fun Side(photo: String?, name: String?, ring: Color, won: Boolean, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier = Modifier.size(72.dp).clip(CircleShape).border(3.dp, ring, CircleShape),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { AvatarImage(url = photo, name = name.orEmpty(), size = 72.dp) }
        Text(
            name.orEmpty(), color = if (won) EgGreen else EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
        )
        if (won) Text("\uD83D\uDC51", fontSize = 14.sp)
    }
}

@Composable
private fun Line(k: String, v: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = EgTextMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(v, color = EgTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 12.sp)
    }
}
