package com.egerony.app.feature.tournaments

import com.egerony.app.core.ui.RefreshBox
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.tournamentInfoItems
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.ScreenTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.TournamentStatusChip
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.ui.tournamentCountText
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.model.StandingRow
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.SportTeam
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus
import com.egerony.app.data.model.refereesNeeded

@Composable
fun TournamentDetailScreen(
    onBack: () -> Unit,
    onRegisterTeam: () -> Unit,
    onCreateAccount: (Game) -> Unit,
    onOpenLive: (String) -> Unit,
    onOpenCreator: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: TournamentDetailViewModel = viewModel(factory = TournamentDetailViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var selectedTeamId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmStart by rememberSaveable { mutableStateOf(false) }
    var bracketPick by remember { mutableStateOf<BracketMatch?>(null) }
    bracketPick?.let { com.egerony.app.feature.live.MatchDetailsDialog(it, onOpenLive, { bracketPick = null }) }
    var confirmStartAll by rememberSaveable { mutableStateOf(false) }

    // The page keeps itself up to date (a player must see it the moment the tournament starts).
    PollEffect(intervalMs = 15_000L) { viewModel.refresh() }
    LaunchedEffect(ui.startedMatchId) {
        val id = ui.startedMatchId
        if (id != null) {
            viewModel.consumeStarted()
            onOpenLive(id)
        }
    }

    if (confirmStartAll) {
        AlertDialog(
            onDismissRequest = { confirmStartAll = false },
            title = { Text("Bilow tartanka?") },
            text = { Text("Dhammaan ciyaaraha wareegga 1aad isla markiiba waa LIVE, ciyaartoygana waa ogaysiinaysaa.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStartAll = false
                    viewModel.startAll()
                }) { Text("Bilow") }
            },
            dismissButton = { TextButton(onClick = { confirmStartAll = false }) { Text("Jooji") } }
        )
    }

    if (confirmStart) {
        AlertDialog(
            onDismissRequest = { confirmStart = false },
            title = { Text("Bilow tartanka?") },
            text = {
                Text("Diiwaan gelinta waa la xirayaa, ciyaartuna isla markiiba waa LIVE. Labada ciyaartoy way ogaysiin doonaan.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmStart = false
                    viewModel.startNow()
                }) { Text("Bilow") }
            },
            dismissButton = { TextButton(onClick = { confirmStart = false }) { Text("Jooji") } }
        )
    }

    val t = ui.tournament
    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = t?.name ?: "Tartan", onBack = onBack)

        if (t == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = viewModel::refresh)
            return@Column
        }

        val tabs = listOf(
            "Macluumaad",
            "Bracket",
            if (t.game == Game.SPORT) "Kooxaha" else "Ciyaartoyda"
        )

        RefreshBox(onRefresh = { viewModel.refresh() }) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { PillTabs(items = tabs, selected = tab, onSelect = { tab = it }) }

            when (tab) {
                0 -> {
                    if (t.organizerId != null && !t.organizerName.isNullOrBlank()) {
                        item {
                            EgCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenCreator(t.organizerId) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AvatarImage(null, t.organizerName, 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Abuuraha tartanka", style = MaterialTheme.typography.labelSmall, color = EgTextMuted)
                                        Text(
                                            t.organizerName + (t.organizerUsername?.let { "  @$it" } ?: ""),
                                            style = MaterialTheme.typography.titleSmall, color = EgTextPrimary
                                        )
                                    }
                                    Text("Eeg profile \u203A", style = MaterialTheme.typography.labelLarge, color = EgGreen)
                                }
                            }
                        }
                    }
                    tournamentInfoItems(t)
                    ui.liveMatchId?.let { liveId ->
                        item {
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Ciyaarta waa LIVE",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    text = if (t.joinedByMe) {
                                        "Taabo badhanka hoose si aad u bilowdo. Marka Android weydiiyo, dooro \"A single app\" kadibna dooro ciyaarta."
                                    } else {
                                        "Ciyaarta hadda way socotaa."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted
                                )
                                Spacer(Modifier.height(12.dp))
                                WideButton(
                                    text = when {
                                        t.joinedByMe && t.game == Game.SPORT -> "Fur kaamarada / LIVE"
                                        t.joinedByMe -> "Wadaag shaashadda"
                                        else -> "Gal LIVE"
                                    },
                                    onClick = { onOpenLive(liveId) }
                                )
                            }
                        }
                    }
                    item { FormMessage(ui.error, ui.info) }
                    if (ui.isStaff && ui.isOrganizer && t.status == TournamentStatus.OPEN && t.participantCount == 1) {
                        item {
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (t.participantCount == 1) "Hal qof ayaa ku jira (tijaabo)" else "Labada qof way ku jiraan",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    text = if (t.participantCount == 1) "Tijaabo: ciyaar LIVE ah ayaa u furmaysa hal ciyaartoy oo keliya (ma jiro khasmi). Wuxuu helayaa ogeysiis inuu wadaago shaashadda / kaamarada." else "Marka aad bilowdo, labada ciyaartoy waxay helayaan ogeysiis in ay wadaagaan shaashadda. Waxaad arki doontaa LIVE.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted
                                )
                                Spacer(Modifier.height(12.dp))
                                WideButton(
                                    text = "Bilow tartanka",
                                    onClick = { confirmStart = true },
                                    loading = ui.acting
                                )
                            }
                        }
                    }
                    if (ui.isOrganizer && t.status == TournamentStatus.OPEN && t.participantCount >= 2) {
                        item {
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${t.participantCount} qof ayaa ku jira",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    text = if (t.runMode == "sequential") {
                                        "Marka aad bilowdo, diiwaan gelinta waa xirmaysaa, kulanka ugu horreeya ayaa LIVE noqonaya. Kuwa kale hal hal ayaad u bilaabaysaa marka kan hadda socdaa uu dhammaado (1 referee ayaa ku filan)."
                                    } else {
                                        "Marka aad bilowdo, diiwaan gelinta waa xirmaysaa, dhammaan ciyaaraha wareegga 1aad waxay isla markiiba noqonayaan LIVE (loo baahan yahay ${refereesNeeded(t.runMode, t.participantCount)} referee), kuwa guuleystana si toos ah ayay ugu gudbayaan."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted
                                )
                                Spacer(Modifier.height(12.dp))
                                WideButton(
                                    text = "Bilow tartanka",
                                    onClick = { confirmStartAll = true },
                                    loading = ui.acting
                                )
                            }
                        }
                    }
                    val readyCount = ui.bracket.count {
                        it.status == "ready" && it.homeName != null && it.awayName != null && !it.isBye
                    }
                    if (ui.isOrganizer && t.status == TournamentStatus.ONGOING && readyCount > 0) {
                        item {
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "$readyCount ciyaar diyaar ah",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EgTextPrimary
                                )
                                Text(
                                    text = if (t.runMode == "sequential") "Kulanka xiga wuu diyaar yahay. Riix marka kulanka hadda socdaa uu dhammaado." else "Wareegga xiga (matchday) hadda way diyaar yihiin. Riix si dhammaantood LIVE u noqdaan.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = EgTextMuted
                                )
                                Spacer(Modifier.height(12.dp))
                                WideButton(
                                    text = if (t.runMode == "sequential") "Bilow kulanka xiga" else "Bilow ciyaaraha diyaar ah ($readyCount)",
                                    onClick = viewModel::startReady,
                                    loading = ui.acting
                                )
                            }
                        }
                    }
                    if (ui.isOrganizer && t.runMode == "parallel" && t.status == TournamentStatus.ONGOING) {
                        val waiting = ui.bracket.filter {
                            !it.isBye && it.homeName != null && it.awayName != null && (it.status == "ready" || it.status == "scheduled")
                        }
                        if (waiting.isNotEmpty()) {
                            item {
                                val candidates = buildList {
                                    if (t.organizerIsReferee && t.organizerId != null) add(t.organizerId to "Aniga (abaabule)")
                                    ui.moderators.forEach { add(it.userId to it.name) }
                                }
                                RefereeAssignCard(
                                    matches = waiting,
                                    candidates = candidates,
                                    onPick = viewModel::setReferee,
                                    enabled = !ui.acting
                                )
                            }
                        }
                    }
                    if (ui.isOrganizer) {
                        organizerPanel(
                            t = t,
                            requests = ui.requests,
                            inviteCode = ui.inviteCode,
                            acting = ui.acting,
                            onRespond = viewModel::respond,
                            onSetPrivate = viewModel::setPrivate,
                            moderators = ui.moderators,
                            usesOwnLivekit = ui.usesOwnLivekit,
                            onAddReferee = viewModel::addReferee,
                            onRemoveReferee = viewModel::removeReferee,
                            onSetRegistrationClosed = viewModel::setRegistrationClosed
                        )
                        if (t.status == TournamentStatus.OPEN || t.status == TournamentStatus.ONGOING) {
                            item { com.egerony.app.feature.plans.FeaturedOrderCard(t) }
                        }
                    }
                    joinSection(
                        t = t,
                        teams = ui.myTeams,
                        hasAccount = ui.hasAccount,
                        acting = ui.acting,
                        selectedTeamId = selectedTeamId,
                        onSelectTeam = { selectedTeamId = it },
                        onJoin = { viewModel.join(if (t.game == Game.SPORT) selectedTeamId else null) },
                        onLeave = viewModel::leave,
                        onRegisterTeam = onRegisterTeam,
                        onCreateAccount = { onCreateAccount(t.game) },
                        onCancelRequest = viewModel::cancelRequest,
                        waitlistPos = ui.waitlistPos
                    )
                }
                1 -> bracketSection(ui.bracket, ui.standings) { bracketPick = it }
                else -> {
                    if (ui.entries.isEmpty()) {
                        item { EmptyHint("Weli cidna kuma biirin.") }
                    } else {
                        itemsIndexed(ui.entries, key = { _, e -> e.id }) { index, entry ->
                            EgCard(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = EgGreen,
                                        modifier = Modifier.width(32.dp)
                                    )
                                    AvatarImage(entry.photoUrl, entry.name, 36.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = EgTextPrimary
                                    )
                                    com.egerony.app.core.i18n.Countries.find(entry.country)?.let { c ->
                                        Text("${c.flag} ${c.name(com.egerony.app.core.i18n.LangState.lang)} \u2022 ${c.code}", color = EgTextMuted, fontSize = 12.sp)
                                    }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun InfoCard(t: Tournament) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameBadge(t.game, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                Text(t.game.title, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
            }
            TournamentStatusChip(t)
        }
        Spacer(Modifier.height(12.dp))
        InfoLine("Ka qaybgalayaal", tournamentCountText(t))
        InfoLine(
            "Nooca",
            when (t.format) {
                "round_robin" -> "Round Robin" + if (t.rrLegs == 2) " (laba wareeg)" else ""
                "groups_knockout" -> "Round Robin + Knockout" + if (t.rrLegs == 2) " (laba wareeg)" else ""
                else -> "Knockout"
            }
        )
        if (t.startsAt != null) InfoLine("Bilaabmaya", formatDateTime(t.startsAt))
        if (!t.description.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(t.description, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
    }
}

/**
 * Join rules:
 *  - Sports: the Join button only appears if the user has a registered team.
 *  - Digital games: the Join button only appears once the user has an account for that game.
 */
private fun LazyListScope.joinSection(
    t: Tournament,
    teams: List<SportTeam>,
    hasAccount: Boolean,
    acting: Boolean,
    selectedTeamId: String?,
    onSelectTeam: (String) -> Unit,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
    onRegisterTeam: () -> Unit,
    onCreateAccount: () -> Unit,
    onCancelRequest: () -> Unit = {},
    waitlistPos: Int? = null
) {
    val isOpen = t.status == TournamentStatus.OPEN
    val full = t.maxParticipants?.let { t.participantCount >= it } == true
    val joinText = if (full) "Ku biir liiska sugitaanka" else "Ku biir tartanka"
    when {
        t.myRequestStatus == "waitlisted" && isOpen && !t.joinedByMe -> {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "\u23F3 Waxaad ku jirtaa liiska sugitaanka" + (waitlistPos?.let { " (#$it)" } ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                        color = EgTextPrimary
                    )
                    Text(
                        "Tartanku waa buuxaa. Goob marka ay banaanaato, qofka ugu horreeya ayaa la geliyaa" +
                            (if (t.requiresApproval) " (abaabuluhu wuu aqbalayaa)." else " si toos ah.") + " Waan ku ogaysiinaynaa.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                }
            }
            item { WideOutlinedButton(text = "Ka bax liiska", onClick = onCancelRequest, contentColor = EgLiveRed) }
        }
        t.joinedByMe && isOpen -> item {
            WideOutlinedButton(text = "Ka bax tartanka", onClick = onLeave, contentColor = EgLiveRed)
        }
        t.joinedByMe -> item {
            Text(
                "Waad ku jirtaa tartankan.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgGreen
            )
        }
        t.myRequestStatus == "pending" && isOpen -> {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Codsigaaga waa la gudbiyay",
                        style = MaterialTheme.typography.titleMedium,
                        color = EgTextPrimary
                    )
                    Text(
                        "Marka lagu aqbalo ayaan ku soo ogaysiinaynaa.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                }
            }
            item { WideOutlinedButton(text = "Jooji codsiga", onClick = onCancelRequest, contentColor = EgLiveRed) }
        }
        !isOpen -> item {
            Text(
                "Diiwaan gelinta tartankan way xiran tahay.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted
            )
        }
        t.game == Game.SPORT && teams.isEmpty() -> {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Tartankan waxaa ku biiri kara kooxo diiwaan gashan. Marka hore diiwaan geli kooxdaada.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                }
            }
            item { WideOutlinedButton(text = "Diiwaan geli koox", onClick = onRegisterTeam) }
        }
        t.game == Game.SPORT -> {
            item { SectionTitle("Dooro kooxdaada") }
            items(teams, key = { team -> team.id }) { team ->
                val selected = team.id == selectedTeamId
                val shape = RoundedCornerShape(16.dp)
                EgCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, if (selected) EgGreen else EgOutline, shape),
                    onClick = { onSelectTeam(team.id) }
                ) {
                    Text(team.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                    Text(
                        "${team.players.size} ciyaartoy \u2022 Tababare: ${team.coachName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
            }
            item {
                WideButton(
                    text = joinText,
                    onClick = onJoin,
                    loading = acting,
                    enabled = selectedTeamId != null
                )
            }
            item { LinkText("Diiwaan geli koox cusub", onRegisterTeam) }
        }
        hasAccount -> item {
            WideButton(text = joinText, onClick = onJoin, loading = acting)
        }
        else -> {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Si aad ugu biirto tartankan, marka hore samee ${t.game.title} account.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                }
            }
            item {
                WideOutlinedButton(text = "Samee ${t.game.title} account", onClick = onCreateAccount)
            }
        }
    }
}

private fun roundName(round: Int, total: Int): String = when (total - round) {
    0 -> "Final"
    1 -> "Semi Final"
    2 -> "Quarter Final"
    else -> "Round of ${1 shl (total - round + 1)}"
}

private fun LazyListScope.bracketSection(bracket: List<BracketMatch>, standings: List<StandingRow>, onMatch: (BracketMatch) -> Unit) {
    if (bracket.isEmpty()) {
        item {
            EmptyHint("Bracket-ka weli lama samayn. Waxaa sameeya abaabulaha marka uu tartanka bilaabo.")
        }
        return
    }
    val league = bracket.filter { it.stage != "knockout" }
    val knock = bracket.filter { it.stage == "knockout" }

    // Standings tables (Round Robin / groups)
    standings.groupBy { it.groupNo }.toSortedMap(compareBy { it ?: 0 }).forEach { (g, rows) ->
        item(key = "table_${g ?: 0}") {
            SectionTitle(if (g == null) "Jaantuska (Table)" else "Kooxda ${('A' + (g - 1))}")
            StandingsTable(rows)
        }
    }
    // League / group matches per matchday
    val byGroup = league.groupBy { it.groupNo }
    byGroup.keys.sortedBy { it ?: 0 }.forEach { g ->
        val rounds = byGroup.getValue(g).groupBy { it.round }
        rounds.keys.sorted().forEach { r ->
            item(key = "lr_${g ?: 0}_$r") {
                SectionTitle((if (g != null) "Kooxda ${('A' + (g - 1))} · " else "") + "Wareegga $r")
            }
            items(rounds.getValue(r), key = { m -> m.id }) { m -> BracketMatchCard(m, onMatch) }
        }
    }
    // Knockout rounds
    if (knock.isNotEmpty()) {
        val min = knock.minOf { it.round }
        val total = knock.maxOf { it.round } - min + 1
        val byRound = knock.groupBy { it.round }
        byRound.keys.sorted().forEach { round ->
            item(key = "round_$round") { SectionTitle(roundName(round - min + 1, total)) }
            items(byRound.getValue(round), key = { m -> m.id }) { m -> BracketMatchCard(m, onMatch) }
        }
    }
}

@Composable
private fun StandingsTable(rows: List<StandingRow>) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("#", style = MaterialTheme.typography.labelMedium, color = EgTextMuted, modifier = Modifier.width(22.dp))
            Text("Ciyaartoy", style = MaterialTheme.typography.labelMedium, color = EgTextMuted, modifier = Modifier.weight(1f))
            listOf("P", "W", "D", "L", "GD", "Pts").forEach {
                Text(it, style = MaterialTheme.typography.labelMedium, color = EgTextMuted,
                    modifier = Modifier.width(if (it == "GD" || it == "Pts") 34.dp else 24.dp))
            }
        }
        rows.forEach { r ->
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${r.rank}", style = MaterialTheme.typography.bodyMedium, color = EgTextMuted, modifier = Modifier.width(22.dp))
                Text(r.name, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                listOf(r.played, r.won, r.drawn, r.lost, r.gd).forEachIndexed { i, v ->
                    Text("$v", style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary,
                        modifier = Modifier.width(if (i == 4) 34.dp else 24.dp))
                }
                Text("${r.points}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold,
                    color = EgTextPrimary, modifier = Modifier.width(34.dp))
            }
        }
    }
}

@Composable
private fun BracketMatchCard(m: BracketMatch, onClick: (BracketMatch) -> Unit) {
    EgCard(modifier = Modifier.fillMaxWidth().clickable { onClick(m) }) {
        BracketSide(name = m.homeName, score = m.homeScore, won = m.homeWon)
        Spacer(Modifier.height(6.dp))
        BracketSide(
            name = m.awayName,
            score = m.awayScore,
            won = m.awayWon,
            emptyLabel = if (m.isBye) "Bye" else "Sugaya..."
        )
        if (m.scheduledAt != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = formatDateTime(m.scheduledAt),
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
    }
}

@Composable
private fun BracketSide(name: String?, score: Int?, won: Boolean, emptyLabel: String = "Sugaya...") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name ?: emptyLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (won) FontWeight.ExtraBold else FontWeight.Medium,
            color = when {
                name == null -> EgTextMuted
                won -> EgGreen
                else -> EgTextPrimary
            },
            modifier = Modifier.weight(1f)
        )
        Text(
            text = score?.toString() ?: "-",
            style = MaterialTheme.typography.titleMedium,
            color = if (won) EgGreen else EgTextPrimary
        )
    }
}


/** The organizer's panel: Public / Private, the invite link, and the join requests (Aqbal / Diid). */
private fun LazyListScope.organizerPanel(
    t: Tournament,
    requests: List<com.egerony.app.data.tournament.JoinRequest>,
    inviteCode: String?,
    acting: Boolean,
    onRespond: (String, Boolean) -> Unit,
    onSetPrivate: (Boolean) -> Unit,
    moderators: List<com.egerony.app.data.tournament.Moderator> = emptyList(),
    usesOwnLivekit: Boolean = false,
    onAddReferee: (String) -> Unit = {},
    onRemoveReferee: (String) -> Unit = {},
    onSetRegistrationClosed: (Boolean) -> Unit = {}
) {
    if (t.status == TournamentStatus.CANCELLED) return
    // Referees: the people who run the matches (goals, results) together with / instead of the organizer.
    item {
        var refQuery by rememberSaveable { mutableStateOf("") }
        EgCard(modifier = Modifier.fillMaxWidth()) {
            Text("Referee-yada", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
            Text(
                when {
                    usesOwnLivekit && !t.organizerIsReferee ->
                        "Tartankan wuxuu ku socdaa LiveKit-kaaga, markaa referee-yada Koobkit kuma jiraan. " +
                            "Ku dar referee (KoobKit ID-giisa 890...) ka hor intaadan tartanka bilaabin, haddii kale ciyaaraha cidna ma maamuli karto."
                    usesOwnLivekit ->
                        "Tartankan wuxuu ku socdaa LiveKit-kaaga; referee-yada Koobkit kuma jiraan. Adigaa referee ah, waxaad kale oo ku dari kartaa username."
                    else ->
                        "Ku dar qof (KoobKit ID-giisa 890...) inuu kaaga caawiyo maamulka ciyaaraha: goal-ka iyo natiijada."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted
            )
            Spacer(Modifier.height(8.dp))
            moderators.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(m.name, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (!acting) onRemoveReferee(m.userId) }) { Text("Ka saar", color = EgLiveRed) }
                }
            }
            com.egerony.app.core.ui.EgTextField(
                value = refQuery,
                onValueChange = { refQuery = it },
                label = "KoobKit ID-ga referee-ga (890...) ama @username"
            )
            Spacer(Modifier.height(8.dp))
            WideButton(
                text = "Ku dar referee",
                onClick = { onAddReferee(refQuery); refQuery = "" },
                loading = acting
            )
            if (t.status == TournamentStatus.OPEN) {
                Spacer(Modifier.height(12.dp))
                WideOutlinedButton(
                    text = if (t.registrationClosed) "Fur diiwaan gelinta" else "Xir diiwaan gelinta",
                    onClick = { if (!acting) onSetRegistrationClosed(!t.registrationClosed) }
                )
            }
        }
    }
    item {
        EgCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                if (t.isPrivate) "Tartankan waa Private" else "Tartankan waa Public",
                style = MaterialTheme.typography.titleMedium,
                color = EgTextPrimary
            )
            Text(
                if (t.isPrivate) "Kaliya dadka link-ga helay ayaa arki kara oo ku biiri kara."
                else "Qof walba wuu arkaa; ku biirista waxay u baahan tahay oggolaanshahaaga.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted
            )
            Spacer(Modifier.height(10.dp))
            WideOutlinedButton(
                text = if (t.isPrivate) "Ka dhig Public" else "Ka dhig Private (link keliya)",
                onClick = { if (!acting) onSetPrivate(!t.isPrivate) }
            )
            if (t.isPrivate && inviteCode != null) {
                val context = androidx.compose.ui.platform.LocalContext.current
                Spacer(Modifier.height(10.dp))
                Text("Code: $inviteCode", style = MaterialTheme.typography.titleMedium, color = EgGreen)
                Spacer(Modifier.height(6.dp))
                WideButton(
                    text = "Wadaag link-ga",
                    onClick = {
                        val text = "Ku soo biir tartanka \"${t.name}\" ee Koobkit.\n" +
                            "Koobkit > Menu > Link, ku qor code-kan: $inviteCode\n" +
                            "ama fur: egerony://t/$inviteCode"
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "Wadaag link-ga"))
                    }
                )
            }
        }
    }
    val waiting = requests.filter { it.status == "waitlisted" }
    if (waiting.isNotEmpty()) {
        item { SectionTitle("Liiska sugitaanka (${waiting.size})") }
        item {
            EgCard(modifier = Modifier.fillMaxWidth()) {
                waiting.reversed().forEachIndexed { i, r ->
                    Text("${i + 1}. ${r.display}", style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Goob marka ay banaanaato (qof baxay ama tirada la kordhiyay) ugu horreeya ayaa la geliyaa.",
                    style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                )
            }
        }
    }
    val pending = requests.filter { it.status == "pending" }
    if (pending.isNotEmpty()) {
        item { SectionTitle("Codsiyada (${pending.size})") }
        items(pending, key = { r -> "req_" + r.id }) { r ->
            EgCard(modifier = Modifier.fillMaxWidth()) {
                Text(r.display, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                if (!r.username.isNullOrBlank()) {
                    Text("@" + r.username, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                }
                Spacer(Modifier.height(8.dp))
                WideButton(text = "Aqbal", onClick = { onRespond(r.id, true) }, loading = acting)
                Spacer(Modifier.height(6.dp))
                WideOutlinedButton(text = "Diid", onClick = { onRespond(r.id, false) }, contentColor = EgLiveRed)
            }
        }
    }
}
