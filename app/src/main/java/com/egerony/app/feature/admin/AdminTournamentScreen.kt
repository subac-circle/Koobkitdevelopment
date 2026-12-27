package com.egerony.app.feature.admin

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.ui.TournamentStatusChip
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.ui.tournamentCountText
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.TournamentDetailsInput
import com.egerony.app.data.model.AdminUser
import com.egerony.app.data.model.BracketMatch
import com.egerony.app.data.model.TournamentStatus
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private fun roundName(round: Int, total: Int): String = when (total - round) {
    0 -> "Final"
    1 -> "Semi Final"
    2 -> "Quarter Final"
    else -> "Round of ${1 shl (total - round + 1)}"
}

private fun statusLabel(status: String) = when (status) {
    "ready" -> "Diyaar"
    "scheduled" -> "La qorshay"
    "live" -> "LIVE"
    "finished" -> "Dhammaaday"
    "cancelled" -> "La joojiyay"
    else -> "Sugaya"
}

/** Android's own date + time dialogs; returns an ISO offset string for the database. */
private fun pickDateTime(context: Context, onPicked: (iso: String, label: String) -> Unit) {
    val now = LocalDateTime.now()
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    val zoned = ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, ZoneId.systemDefault())
                    onPicked(
                        zoned.toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                        zoned.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
                    )
                },
                now.hour, now.minute, true
            ).show()
        },
        now.year, now.monthValue - 1, now.dayOfMonth
    ).show()
}

@Composable
fun AdminTournamentScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AdminTournamentViewModel = viewModel(factory = AdminTournamentViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var scheduling by remember { mutableStateOf<BracketMatch?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf<BracketMatch?>(null) }
    var stopReason by remember { mutableStateOf("") }
    var cancelReason by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(ui.deleted) { if (ui.deleted) onBack() }

    val t = ui.tournament
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = t?.name ?: "Tartan", onBack = onBack)
        if (t == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = viewModel::refresh)
            return@Column
        }

        val isOpen = t.status == TournamentStatus.OPEN
        var name by remember(t.id, t.name) { mutableStateOf(t.name) }
        var max by remember(t.id, t.maxParticipants) { mutableStateOf((t.maxParticipants ?: 0).toString()) }
        var details by remember(t.id) {
            mutableStateOf(
                TournamentDetailsInput(
                    description = t.description.orEmpty(), matchFormat = t.matchFormat, region = t.region,
                    rules = t.rules.orEmpty(), prizeText = t.prizeText.orEmpty(),
                    sponsorName = t.sponsorName.orEmpty(), sponsorDetails = t.sponsorDetails.orEmpty(),
                maxViewers = t.maxViewers?.toString().orEmpty(),
                runMode = t.runMode
                )
            )
        }
        val totalRounds = ui.bracket.maxOfOrNull { it.round } ?: 0
        val byRound = ui.bracket.groupBy { it.round }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.game.title, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                            Text(tournamentCountText(t), style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                        }
                        TournamentStatusChip(t)
                    }
                }
            }
            item { FormMessage(ui.error, ui.info) }

            if (isOpen) {
                item { SectionTitle("Wax ka beddel") }
                item { EgTextField(value = name, onValueChange = { name = it }, label = "Magaca tartanka") }
                item {
                    EgTextField(
                        value = max,
                        onValueChange = { max = it.filter { c -> c.isDigit() } },
                        label = "Tirada loo baahan yahay"
                    )
                }
                item { TournamentDetailsForm(value = details, onChange = { details = it }, maxParticipants = max.toIntOrNull()) }
                item {
                    WideButton(text = "Kaydi", onClick = { viewModel.edit(name, max, details) }, loading = ui.acting)
                }
                if (t.participantCount >= 2) {
                    item {
                        WideOutlinedButton(
                            text = "Samee bracket oo jadwal (${t.participantCount} ka qaybgale)",
                            onClick = viewModel::generateBracket
                        )
                    }
                }
                if (t.participantCount < 2) {
                    item {
                        Text(
                            "Bracket-ka waxaa loo baahan yahay ugu yaraan 2 ka qaybgale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted
                        )
                    }
                }
            }

            if (ui.bracket.isNotEmpty()) {
                byRound.keys.sorted().forEach { round ->
                    item(key = "h_$round") { SectionTitle(roundName(round, totalRounds)) }
                    items(byRound.getValue(round), key = { m -> m.id }) { m ->
                        AdminMatchCard(
                            match = m,
                            refereeName = ui.referees.firstOrNull { it.id == m.refereeId }?.name,
                            onSchedule = { scheduling = m },
                            onStopLive = { stopping = m },
                            busy = ui.acting
                        )
                    }
                }
            }

            if (t.status == TournamentStatus.OPEN || t.status == TournamentStatus.ONGOING) {
                item {
                    WideOutlinedButton(
                        text = "Jooji tartanka",
                        onClick = {
                            cancelReason = ""
                            confirmCancel = true
                        },
                        contentColor = EgLiveRed
                    )
                }
            }

            item {
                WideOutlinedButton(
                    text = "Tirtir tartanka",
                    onClick = { confirmDelete = true },
                    contentColor = EgLiveRed
                )
            }
        }
    }

    val match = scheduling
    if (match != null) {
        ScheduleDialog(
            match = match,
            referees = ui.referees,
            onDismiss = { scheduling = null },
            onConfirm = { iso, refereeId ->
                viewModel.schedule(match.id, iso, refereeId)
                scheduling = null
            }
        )
    }

    stopping?.let { sm ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text("Jooji LIVE-ka?") },
            text = {
                Column {
                    Text("Ciyaartu way hakanaysaa, ciyaartoygana waa la ogeysiinayaa. Abaabuluhu wuu bilaabi karaa mar kale.")
                    EgTextField(value = stopReason, onValueChange = { if (it.length <= 200) stopReason = it }, label = "Sababta (ikhtiyaari)")
                }
            },
            confirmButton = {
                TextButton(onClick = { stopping = null; viewModel.stopLive(sm.id, stopReason); stopReason = "" }) { Text("Jooji", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text("Dib u noqo") } }
        )
    }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("Jooji tartanka?") },
            text = {
                Column {
                    Text(
                        text = "Ciyaaraha furan waa la joojinayaa, ciyaartoygana dhammaantood waa la ogeysiinayaa. Tartanka waad ka arki kartaa liiska.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    EgTextField(
                        value = cancelReason,
                        onValueChange = { if (it.length <= 200) cancelReason = it },
                        label = "Sabab (ikhtiyaari)"
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    viewModel.cancel(cancelReason)
                }) { Text("Jooji", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text("Dib u noqo") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Tirtir tartanka?") },
            text = { Text("Tartanka, ka qaybgalayaasha iyo ciyaaraha dhammaan waa la tirtiri doonaa. Tan dib looma celin karo.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete()
                }) { Text("Tirtir", color = EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Jooji") } }
        )
    }
}

@Composable
private fun AdminMatchCard(
    match: BracketMatch,
    refereeName: String?,
    onSchedule: () -> Unit,
    onStopLive: () -> Unit,
    busy: Boolean
) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${match.homeName ?: "Sugaya..."}  vs  " +
                        (match.awayName ?: if (match.isBye) "Bye" else "Sugaya..."),
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary
                )
                if (match.scheduledAt != null) {
                    Text(
                        text = formatDateTime(match.scheduledAt) +
                            (refereeName?.let { " \u2022 Referee: $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
            }
            StatusChip(
                text = if (match.isBye) "Bye" else statusLabel(match.status),
                background = if (match.status == "live") EgLiveRed else EgOutline,
                contentColor = if (match.status == "live") androidx.compose.ui.graphics.Color.White else EgTextMuted
            )
        }
        if (match.status == "live") {
            WideOutlinedButton(text = "\u23F9 Jooji LIVE-ka", onClick = onStopLive, contentColor = EgLiveRed)
        }
        if (!match.isBye && (match.status == "ready" || match.status == "scheduled")) {
            LinkText(
                text = if (match.status == "ready") "Qorshee waqti & referee" else "Beddel waqtiga / referee",
                onClick = onSchedule
            )
        }
    }
}

@Composable
private fun ScheduleDialog(
    match: BracketMatch,
    referees: List<AdminUser>,
    onDismiss: () -> Unit,
    onConfirm: (iso: String, refereeId: String) -> Unit
) {
    val context = LocalContext.current
    var iso by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("Dooro taariikh & waqti") }
    var refereeId by remember { mutableStateOf(match.refereeId ?: referees.firstOrNull()?.id) }
    var menuOpen by remember { mutableStateOf(false) }
    val refereeName = referees.firstOrNull { it.id == refereeId }?.name ?: "Dooro referee"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Qorshee ciyaarta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${match.homeName} vs ${match.awayName}", color = EgTextPrimary)
                WideOutlinedButton(
                    text = label,
                    onClick = { pickDateTime(context) { i, l -> iso = i; label = l } }
                )
                Box {
                    WideOutlinedButton(text = "Referee: $refereeName", onClick = { menuOpen = true })
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        referees.forEach { r ->
                            DropdownMenuItem(
                                text = { Text(r.name) },
                                onClick = {
                                    refereeId = r.id
                                    menuOpen = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = iso != null && refereeId != null,
                onClick = { onConfirm(iso!!, refereeId!!) }
            ) { Text("Qorshee", color = EgGreen) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Jooji") } }
    )
}
