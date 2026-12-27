package com.egerony.app.feature.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGoldSoft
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
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.duel.DuelHistoryItem
import com.egerony.app.data.duel.DuelInfo
import com.egerony.app.data.duel.DuelOpponent
import com.egerony.app.data.duel.DuelOverview
import com.egerony.app.data.duel.DuelRepository
import com.egerony.app.data.duel.DuelShotService
import com.egerony.app.data.duel.OpenChallenge
import com.egerony.app.data.duel.duelFormatLabel
import com.egerony.app.data.duel.duelGameLabel
import com.egerony.app.data.progress.tierEmoji
import com.egerony.app.feature.dispute.CheckinSection
import com.egerony.app.feature.dispute.DisputeDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DuelUi(
    val overview: DuelOverview = DuelOverview(),
    val loaded: Boolean = false,
    val open: List<OpenChallenge> = emptyList(),
    val history: List<DuelHistoryItem> = emptyList(),
    val game: String = "efootball",
    val format: String = "best_of_1",
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null
)

class DuelViewModel(private val repo: DuelRepository) : ViewModel() {
    private val _ui = MutableStateFlow(DuelUi())
    val ui: StateFlow<DuelUi> = _ui.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            try {
                val o = repo.overview()
                _ui.update { it.copy(overview = o, loaded = true) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loaded = true, error = e.toUserMessage()) }
            }
        }
    }

    fun loadOpen() {
        viewModelScope.launch {
            try {
                val list = repo.openList(_ui.value.game)
                _ui.update { it.copy(open = list) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // the list is a convenience; the overview shows real errors
            }
        }
    }

    fun loadHistory() {
        viewModelScope.launch {
            try {
                val list = repo.history(10)
                _ui.update { it.copy(history = list) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // history is a convenience
            }
        }
    }

    fun shotUrl(path: String) = repo.shotUrl(path)

    fun setGame(g: String) { _ui.update { it.copy(game = g) }; loadOpen() }
    fun setFormat(f: String) = _ui.update { it.copy(format = f) }
    fun clearMessages() = _ui.update { it.copy(error = null, notice = null) }

    private fun act(after: (suspend () -> Unit)? = null, block: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                block()
                after?.invoke()
                refresh()
                loadOpen()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    fun search() = act { repo.join(_ui.value.game, _ui.value.format) }
    fun cancelSearch() = act { repo.cancelSearch() }
    fun respond(id: String, accept: Boolean) = act { repo.respond(id, accept) }
    fun cancel(id: String) = act { repo.cancel(id) }
    fun createOpen() = act { repo.openCreate(_ui.value.game, _ui.value.format) }
    fun joinOpen(id: String) = act { repo.openJoin(id) }
    fun forfeit(matchId: String) = act { repo.forfeit(matchId) }

    fun report(matchId: String, my: Int, opp: Int) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val r = repo.report(matchId, my, opp)
                val msg = when (r) {
                    "waiting" -> "Natiijadaada waa la gudbiyay. Sug opponent-ka inuu isagana gudbiyo."
                    "mismatch" -> "Natiijooyinku isma waafaqin. Labadiinuba dib u gudbiya natiijada saxda ah."
                    "disputed" -> "Natiijooyinku saddex jeer isma waafaqin: cabasho ayaa si toos ah loo furay. Garsooraha ayaa go'aan qaadanaya."
                    "cancelled" -> "Ciyaarta waa la joojiyay."
                    else -> null
                }
                _ui.update { it.copy(notice = msg) }
                refresh()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(error = e.toUserMessage()) }
            } finally {
                _ui.update { it.copy(busy = false) }
            }
        }
    }
}

/** Quick Match (find an opponent), challenges you got / sent, open challenges, and the room of the live duel. */
@Composable
fun DuelScreen(
    onBack: () -> Unit,
    onOpenLive: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: DuelViewModel = viewModel(factory = viewModelFactory { initializer { DuelViewModel(app.container.duelRepository) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        vm.loadOpen()
        vm.loadHistory()
        while (true) {
            vm.refresh()
            delay(3000)
            tick++
            if (tick % 4 == 0) vm.loadOpen()
            if (tick % 5 == 0) vm.loadHistory()
        }
    }
    val o = ui.overview
    var confirmForfeit by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        KkTopBar(title = "Quick Match", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (ui.error != null) item { MessageBox(ui.error!!, error = true) }
            if (ui.notice != null) item { MessageBox(ui.notice!!, error = false) }

            val duel = o.duel
            when {
                duel != null && duel.status == "ready" -> item {
                    ReadyDuel(duel, ui, vm, onOpenLive, onOpenProfile, onForfeit = { confirmForfeit = true })
                }
                duel != null -> item { FoundDuel(duel, ui.busy, onAccept = { vm.respond(duel.id, true) }, onDecline = { vm.respond(duel.id, false) }) }
                o.queue != null -> item { Searching(o.queue.game, o.queue.matchFormat, o.queue.waited, ui.busy, vm) }
                else -> {
                    o.last?.let { last -> item { LastResult(last, onOpenProfile) } }
                    item { Setup(ui, vm) }
                    if (o.incoming.isNotEmpty()) {
                        item { Header("\u2694\uFE0F Challenge-yada laguu soo diray") }
                        items(o.incoming, key = { it.id }) { c -> IncomingRow(c, ui.busy, vm, onOpenProfile) }
                    }
                    if (o.outgoing.isNotEmpty()) {
                        item { Header("\uD83D\uDCE4 Kuwii aad dirtay") }
                        items(o.outgoing, key = { it.id }) { c -> OutgoingRow(c, ui.busy, vm) }
                    }
                    item { Header("\uD83C\uDF10 Open Challenges") }
                    if (ui.open.isEmpty()) {
                        item { Text("Hadda open challenge ma jiro ${duelGameLabel(ui.game)} ah. Samee mid hore.", color = EgTextMuted, fontSize = 13.sp) }
                    } else {
                        items(ui.open, key = { it.duelId }) { c -> OpenRow(c, ui.busy, vm, onOpenProfile) }
                    }
                    if (ui.history.isNotEmpty()) {
                        item { Header("\uD83D\uDCDC Taariikhda Quick Match") }
                        items(ui.history, key = { "h-" + it.id }) { h -> HistoryCard(h, vm) }
                    }
                }
            }
        }
    }

    if (confirmForfeit) {
        val matchId = o.duel?.matchId
        AlertDialog(
            onDismissRequest = { confirmForfeit = false },
            containerColor = EgSurface,
            title = { Text("Isdhiib?", color = EgTextPrimary) },
            text = { Text("Haddii aad isdhiibto, opponent-ku wuu guuleysanayaa, Rating-kaaguna wuu dhacayaa.", color = EgTextMuted) },
            confirmButton = {
                TextButton(onClick = { confirmForfeit = false; if (matchId != null) vm.forfeit(matchId) }) {
                    Text("Haa, isdhiib", color = EgLiveRed)
                }
            },
            dismissButton = { TextButton(onClick = { confirmForfeit = false }) { Text("Maya", color = EgGreen) } }
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(text, color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun MessageBox(text: String, error: Boolean) {
    val c = if (error) EgLiveRed else EgGreen
    Text(
        text, color = c, fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(EgSurface)
            .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp)
    )
}

@Composable
private fun OpponentCard(op: DuelOpponent?, game: String, onClick: (() -> Unit)? = null) {
    if (op == null) return
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(EgSurface)
            .border(1.dp, EgGoldBorder, RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(op.avatarUrl, op.name, 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(op.name, color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (op.username != null) Text("@${op.username}", color = EgTextMuted, fontSize = 12.sp)
            if (!op.inGameName.isNullOrBlank()) Text("\uD83C\uDFAE ${duelGameLabel(game)}: ${op.inGameName}", color = EgTextMuted, fontSize = 12.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${tierEmoji(op.tier)} ${op.tier}", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("${op.rating}", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun Setup(ui: DuelUi, vm: DuelViewModel) {
    KkCard(glow = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("\u26A1", fontSize = 36.sp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Quick Match", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("Hel opponent isku Rating ah, tartan la'aan", color = EgTextMuted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Ciyaarta", color = EgTextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KkChip("eFootball", ui.game == "efootball", { vm.setGame("efootball") })
            KkChip("FC Mobile", ui.game == "fcmobile", { vm.setGame("fcmobile") })
        }
        Spacer(Modifier.height(12.dp))
        Text("Nooca ciyaarta", color = EgTextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KkChip("Best of 1", ui.format == "best_of_1", { vm.setFormat("best_of_1") })
            KkChip("Best of 3", ui.format == "best_of_3", { vm.setFormat("best_of_3") })
        }
        Spacer(Modifier.height(16.dp))
        GoldButton("\u26A1 Raadi opponent", onClick = { vm.search() }, enabled = !ui.busy, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        DarkButton("\uD83C\uDF10 Samee Open Challenge", onClick = { vm.createOpen() }, enabled = !ui.busy, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(
            "Waxaad u baahan tahay magaca ciyaarta (Profile > Game accounts). Ciyaarahan waxay saameeyaan Rating-kaaga.",
            color = EgTextMuted, fontSize = 11.sp
        )
    }
}

@Composable
private fun Searching(game: String, format: String, waited: Int, busy: Boolean, vm: DuelViewModel) {
    KkCard(glow = true) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            CircularProgressIndicator(color = EgGreen, modifier = Modifier.size(54.dp))
            Spacer(Modifier.height(16.dp))
            Text("Opponent la raadinayaa...", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("${duelGameLabel(game)} \u2022 ${duelFormatLabel(format)} \u2022 ${waited}s", color = EgTextMuted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            if (waited >= 60) {
                Text(
                    "Wali opponent lama helin. Waad sii raadin kartaa, ama samee Open Challenge si qof kale uu kuugu soo biiro.",
                    color = EgTextMuted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
            } else {
                Text("Waxaa la raadinayaa ciyaartoy Rating-kaaga u dhow.", color = EgTextMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
            }
            DarkButton("Jooji raadinta", onClick = { vm.cancelSearch() }, enabled = !busy, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FoundDuel(d: DuelInfo, busy: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
    KkCard(glow = true) {
        Text("\u2705 Opponent la helay", color = EgSuccess, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("${duelGameLabel(d.game)} \u2022 ${duelFormatLabel(d.matchFormat)} \u2022 ${d.expiresIn}s kadib ayuu dhacayaa", color = EgTextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        OpponentCard(d.opponent, d.game)
        Spacer(Modifier.height(14.dp))
        if (d.meOk) {
            Text("Waad aqbashay. Sugaya opponent-ka...", color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DarkButton("Diid", onClick = onDecline, enabled = !busy, modifier = Modifier.weight(1f))
                GoldButton("Aqbal", onClick = onAccept, enabled = !busy, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReadyDuel(
    d: DuelInfo, ui: DuelUi, vm: DuelViewModel,
    onOpenLive: (String) -> Unit, onOpenProfile: (String) -> Unit, onForfeit: () -> Unit
) {
    val matchId = d.matchId ?: return
    var my by remember(matchId) { mutableIntStateOf(0) }
    var opp by remember(matchId) { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    KkCard(glow = true) {
        Text("\uD83C\uDFAE Match Room", color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("${duelGameLabel(d.game)} \u2022 ${duelFormatLabel(d.matchFormat)}", color = EgTextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        OpponentCard(d.opponent, d.game, onClick = d.opponent?.let { { onOpenProfile(it.id) } })
        Spacer(Modifier.height(12.dp))
        Text(
            "1) Gal LIVE, qor room code-ka, kadibna shaashadda wadaag. 2) Ciyaara. 3) Labadiinuba gudbiya natiijada.",
            color = EgTextMuted, fontSize = 12.sp
        )
        Spacer(Modifier.height(12.dp))
        GoldButton("\u25B6 Gal Match Room (LIVE)", onClick = { onOpenLive(matchId) }, modifier = Modifier.fillMaxWidth())
    }
    CheckinSection(onlyMatch = matchId, onOpenLive = onOpenLive)
    ShotCard(matchId = matchId, d = d)
    var showDispute by remember(matchId) { mutableStateOf(false) }
    if (showDispute) DisputeDialog(matchId = matchId, onDismiss = { showDispute = false }, onDone = { showDispute = false; vm.refresh() })
    if (d.disputed) {
        KkCard(glow = true) {
            Text("\u26A0\uFE0F Cabasho furan", color = EgLiveRed, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Garsooraha ayaa eegaya screenshot-yada iyo caddaynta. Natiijo cusub lama gudbin karo ilaa go'aanka la qaado.", color = EgTextMuted, fontSize = 12.sp)
        }
    } else
    KkCard {
        Text("Natiijada", color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        val rep = d.myReport
        if (rep != null) {
            Text("Waxaad gudbisay: ${rep.my} - ${rep.opp}", color = EgGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                if (d.oppReported) "Opponent-ku wuu gudbiyay." else "Sugaya opponent-ka inuu gudbiyo. Haddii aad khalad gashay, mar kale gudbi.",
                color = EgTextMuted, fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Stepper("Adiga", my) { my = it }
            Text("-", color = EgTextMuted, fontSize = 28.sp)
            Stepper(d.opponent?.name ?: "Opponent", opp) { opp = it }
        }
        Spacer(Modifier.height(12.dp))
        GoldButton("Gudbi natiijada", onClick = { vm.report(matchId, my, opp) }, enabled = !ui.busy && my != opp, modifier = Modifier.fillMaxWidth())
        if (my == opp) Text("Barbar ma jiro: hal dhinac waa inuu guuleysto.", color = EgTextMuted, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        DarkButton("Isdhiib", onClick = onForfeit, enabled = !ui.busy, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { showDispute = true }) { Text("\u26A0\uFE0F Cabasho (cheating / natiijo khalad)", color = EgTextMuted, fontSize = 12.sp) }
        if (d.mismatches > 0) {
            Spacer(Modifier.height(6.dp))
            Text("Natiijooyinku isma waafaqin ${d.mismatches} jeer. 3 jeer kadib garsoore ayaa go'aan qaadanaya.", color = EgLiveRed, fontSize = 11.sp)
        }
    }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(110.dp)) {
        Text(label, color = EgTextMuted, fontSize = 12.sp, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundBtn("\u2212") { if (value > 0) onChange(value - 1) }
            Text("$value", color = EgTextPrimary, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            RoundBtn("+") { if (value < 99) onChange(value + 1) }
        }
    }
}

@Composable
private fun RoundBtn(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).background(EgGoldSoft)
            .border(1.dp, EgGoldBorder, RoundedCornerShape(17.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = EgGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun LastResult(l: DuelInfo, onOpenProfile: (String) -> Unit) {
    KkCard(glow = true) {
        when (l.status) {
            "finished" -> {
                val won = l.iWon == true
                Text(if (won) "\uD83C\uDFC6 Waad guuleysatay!" else "Waad lumisay", color = if (won) EgSuccess else EgLiveRed, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                if (l.myScore != null && l.oppScore != null) {
                    Text("${l.myScore} - ${l.oppScore} \u2022 ${duelGameLabel(l.game)}", color = EgTextPrimary, fontSize = 15.sp)
                }
                if (l.delta != null) {
                    val sign = if (l.delta >= 0) "+" else ""
                    Text(
                        "Rating ${sign}${l.delta}" + (l.ratingAfter?.let { " (hadda $it)" } ?: "") + (l.xp?.let { " \u2022 +$it XP" } ?: ""),
                        color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                } else {
                    Text("Rating lama beddelin (isla ciyaartoyga 3 jeer 24 saac gudahood).", color = EgTextMuted, fontSize = 12.sp)
                }
                val lm = l.matchId
                if (lm != null) {
                    var showCard by remember(lm) { mutableStateOf(false) }
                    TextButton(onClick = { showCard = true }) { Text("\uD83C\uDFC6 Result Card / Share", color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    if (showCard) com.egerony.app.feature.stats.ResultCardDialog(matchId = lm, onDismiss = { showCard = false })
                }
                Spacer(Modifier.height(6.dp))
                OpponentCard(l.opponent, l.game, onClick = l.opponent?.let { { onOpenProfile(it.id) } })
            }
            "declined" -> Text("Opponent-ku ma aqbalin. Mar kale raadi.", color = EgTextPrimary, fontSize = 15.sp)
            "expired" -> Text("Waqtigii wuu dhacay. Mar kale raadi.", color = EgTextPrimary, fontSize = 15.sp)
            else -> Text("Ciyaarta waa la joojiyay.", color = EgTextPrimary, fontSize = 15.sp)
        }
    }
}

@Composable
private fun IncomingRow(c: DuelInfo, busy: Boolean, vm: DuelViewModel, onOpenProfile: (String) -> Unit) {
    KkCard {
        Text("${duelGameLabel(c.game)} \u2022 ${duelFormatLabel(c.matchFormat)}", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OpponentCard(c.opponent, c.game, onClick = c.opponent?.let { { onOpenProfile(it.id) } })
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DarkButton("Diid", onClick = { vm.respond(c.id, false) }, enabled = !busy, modifier = Modifier.weight(1f))
            GoldButton("Aqbal", onClick = { vm.respond(c.id, true) }, enabled = !busy, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun OutgoingRow(c: DuelInfo, busy: Boolean, vm: DuelViewModel) {
    KkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (c.kind == "open") "Open challenge" else "Challenge: ${c.opponent?.name ?: ""}",
                    color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
                Text("${duelGameLabel(c.game)} \u2022 ${duelFormatLabel(c.matchFormat)} \u2022 sugaya", color = EgTextMuted, fontSize = 12.sp)
            }
            TextButton(onClick = { vm.cancel(c.id) }, enabled = !busy) { Text("Jooji", color = EgLiveRed) }
        }
    }
}

@Composable
private fun OpenRow(c: OpenChallenge, busy: Boolean, vm: DuelViewModel, onOpenProfile: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(EgSurface)
            .border(1.dp, EgGoldBorder, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.clickable { onOpenProfile(c.userId) }) { AvatarImage(c.avatarUrl, c.name, 44.dp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("${tierEmoji(c.tier)} ${c.rating} \u2022 ${duelFormatLabel(c.matchFormat)}", color = EgTextMuted, fontSize = 12.sp)
        }
        GoldButton("Ciyaar", onClick = { vm.joinOpen(c.duelId) }, enabled = !busy, height = 40.dp)
    }
}


/** The proof: a tiny faint camera button floats over the game; one tap = a screenshot kept in KoobKit (not in the gallery). */
@Composable
private fun ShotCard(matchId: String, d: DuelInfo) {
    val ctx = LocalContext.current
    var running by remember { mutableStateOf(DuelShotService.active == matchId) }
    var hint by remember { mutableStateOf<String?>(null) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val data = r.data
        if (r.resultCode == android.app.Activity.RESULT_OK && data != null) {
            DuelShotService.start(ctx, r.resultCode, data, matchId)
            running = true
            hint = "Badhanka wuu shaqeynayaa. Tag ciyaarta; dhamaadka taabo badhanka yar (\uD83D\uDCF7)."
        } else {
            hint = "Ogolaanshaha shaashadda lama bixin."
        }
    }
    KkCard {
        Text("\uD83D\uDCF8 Screenshot (caddayn)", color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Badhan yar oo khafiif ah ayaa ka muuqanaya shaashadda ciyaarta. Marka ciyaartu dhammaato taabo: wuxuu qaadayaa screenshot ku kaydsan KoobKit (ma gelayo gallery-ga). Labadiinuba waad qaadi kartaan. Screenshot-ku waa caddaynta ugu muhiimsan.",
            color = EgTextMuted, fontSize = 12.sp
        )
        Spacer(Modifier.height(8.dp))
        if (d.myShots > 0 || d.oppShots > 0) {
            Text("Screenshot-kaaga: ${d.myShots} \u2022 Opponent-ka: ${d.oppShots}", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
        }
        if (running && DuelShotService.active == matchId) {
            Text("\u2705 Badhanka wuu shaqeynayaa", color = EgSuccess, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            DarkButton("Jooji badhanka", onClick = { DuelShotService.stop(ctx); running = false }, modifier = Modifier.fillMaxWidth())
        } else {
            GoldButton(
                "\uD83D\uDCF7 Daar badhanka screenshot-ka",
                onClick = {
                    if (!android.provider.Settings.canDrawOverlays(ctx)) {
                        hint = "Ogolow \"Display over other apps\" KoobKit, kadib ku noqo oo mar kale taabo."
                        ctx.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + ctx.packageName)
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } else {
                        val mpm = ctx.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                        launcher.launch(mpm.createScreenCaptureIntent())
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint!!, color = EgTextMuted, fontSize = 12.sp)
        }
    }
}

/** One finished / unfinished Quick Match: the big screenshot(s) are the proof; the score is shown only when both agreed. */
@Composable
private fun HistoryCard(h: DuelHistoryItem, vm: DuelViewModel) {
    KkCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarImage(h.opponent?.avatarUrl, h.opponent?.name ?: "?", 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("vs ${h.opponent?.name ?: "?"}", color = EgTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${duelGameLabel(h.game)} \u2022 ${duelFormatLabel(h.matchFormat)}" + (h.at?.let { " \u2022 " + com.egerony.app.core.util.formatDateTime(it) } ?: ""), color = EgTextMuted, fontSize = 11.sp)
            }
            if (h.delta != null) {
                Text((if (h.delta >= 0) "+" else "") + h.delta, color = if (h.delta >= 0) EgSuccess else EgLiveRed, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(8.dp))
        // the proof comes first: big pictures, half a page each
        h.shots.forEach { shot ->
            Text(if (shot.mine) "Screenshot-kaaga" else "Screenshot-ka ${h.opponent?.name ?: "opponent-ka"}", color = EgTextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            coil.compose.AsyncImage(
                model = vm.shotUrl(shot.path),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 330.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.Black)
            )
            Spacer(Modifier.height(8.dp))
        }
        if (h.shots.isEmpty()) Text("Screenshot lama qaadin.", color = EgTextMuted, fontSize = 12.sp)
        when {
            h.agreed -> Text(
                (if (h.iWon == true) "\uD83C\uDFC6 Waad guuleysatay" else "Waad lumisay") + ": ${h.myScore} - ${h.oppScore} (labada ciyaartoy way isku raaceen)",
                color = if (h.iWon == true) EgSuccess else EgLiveRed, fontSize = 13.sp, fontWeight = FontWeight.Bold
            )
            h.forfeit -> Text(if (h.iWon == true) "Opponent-ku wuu isdhiibay: waad guuleysatay" else "Waad isdhiibtay", color = EgTextMuted, fontSize = 13.sp)
            h.status == "cancelled" -> Text("Ciyaarta waa la joojiyay (natiijooyinku isma waafaqin).", color = EgLiveRed, fontSize = 12.sp)
            else -> Text("Natiijo lama xaqiijin (labada ciyaartoy ma isku raacin).", color = EgTextMuted, fontSize = 12.sp)
        }
        val mid = h.matchId
        if (mid != null) {
            var show by remember(mid) { mutableStateOf(false) }
            var showCard by remember(mid) { mutableStateOf(false) }
            Row {
                if (h.status == "finished") {
                    TextButton(onClick = { showCard = true }) { Text("\uD83C\uDFC6 Result Card", color = EgGreen, fontSize = 12.sp) }
                }
                TextButton(onClick = { show = true }) { Text("\u26A0\uFE0F Cabasho (natiijadu khalad)", color = EgTextMuted, fontSize = 12.sp) }
            }
            if (show) DisputeDialog(matchId = mid, onDismiss = { show = false }, onDone = { show = false })
            if (showCard) com.egerony.app.feature.stats.ResultCardDialog(matchId = mid, onDismiss = { showCard = false })
        }
    }
}
