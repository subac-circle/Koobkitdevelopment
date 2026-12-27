package com.egerony.app.feature.sport

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.WideButton
import com.egerony.app.data.model.SportPlayer
import kotlin.math.roundToInt

private val CaptainBlue = Color(0xFF2F8BFF)

@Composable
fun TeamLineupScreen(
    teamId: String,
    onBack: () -> Unit,
    onNewTeam: () -> Unit,
    onManage: () -> Unit,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TeamLineupViewModel = viewModel(
        key = "lineup_$teamId",
        factory = TeamLineupViewModel.factory(teamId)
    )
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val team = ui.team

    LaunchedEffect(teamId) { viewModel.load() }

    Column(modifier = modifier.fillMaxSize()) {
        // ---- top bar with the 3-dots menu ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = EgTextPrimary)
            }
            Text(
                text = team?.name ?: "Koox",
                style = MaterialTheme.typography.titleLarge,
                color = EgTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                Text(
                    text = "\u22EE",
                    fontSize = 26.sp,
                    color = EgTextPrimary,
                    modifier = Modifier
                        .clickable { menuOpen = true }
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Chat") },
                        onClick = {
                            menuOpen = false
                            onOpenChat()
                        }
                    )
                    if (ui.isCoach) {
                        DropdownMenuItem(
                            text = { Text("Manage team") },
                            onClick = {
                                menuOpen = false
                                onManage()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("New team") },
                            onClick = {
                                menuOpen = false
                                onNewTeam()
                            }
                        )
                    }
                }
            }
        }

        if (team == null) {
            LoadingOrError(ui.loading, ui.error, onRetry = viewModel::load)
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (ui.isCoach) "Tababare: ${team.coachName}" else "Tababare: ${team.coachName} \u2022 Waxaad ku jirtaa kooxdan (aragti keliya)",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted
            )

            // ---- formation ----
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sportFormations.forEach { f ->
                    val on = f == ui.formation
                    Text(
                        text = f,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) Color.Black else EgTextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (on) EgGreen else EgSurface)
                            .border(1.dp, if (on) EgGreen else EgOutline, RoundedCornerShape(50))
                            .then(if (ui.isCoach) Modifier.clickable { viewModel.setFormation(f) } else Modifier)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // ---- pitch ----
            if (team.players.isEmpty()) {
                EmptyHint("Kooxdan ciyaartoy ma laha.")
            } else {
                EditablePitch(
                    players = team.players,
                    pos = ui.pos,
                    editable = ui.isCoach,
                    onMove = viewModel::move,
                    onTap = { selectedId = it }
                )
                if (ui.isCoach) {
                    Text(
                        text = "Jiid ciyaartoyga si aad u dhaqaajiso. Taabo si aad u geliso kayd.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
            }

            // ---- bench ----
            val bench = team.players.filter { !ui.pos.containsKey(it.id) }
            SectionTitle("Kayd (${bench.size})", modifier = Modifier.fillMaxWidth())
            if (bench.isEmpty()) {
                Text("Kayd ma jiro.", style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    bench.forEach { p ->
                        LineupChip(p, if (ui.isCoach) Modifier.clickable { selectedId = p.id } else Modifier)
                    }
                }
            }

            FormMessage(ui.error, ui.message)
            if (ui.isCoach) {
                WideButton(
                    text = "Kaydi lineup-ka",
                    onClick = viewModel::save,
                    loading = ui.saving,
                    enabled = ui.dirty
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    // ---- actions for a tapped player ----
    val picked = team?.players?.firstOrNull { it.id == selectedId }
    if (team != null && picked != null) {
        val onPitch = ui.pos.containsKey(picked.id)
        val close = { selectedId = null }
        if (onPitch) {
            AlertDialog(
                onDismissRequest = close,
                title = { Text(picked.name) },
                text = { Text("Booska: ${picked.position}") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.toBench(picked.id)
                        close()
                    }) { Text("U rar kayd") }
                },
                dismissButton = { TextButton(onClick = close) { Text("Jooji") } }
            )
        } else if (ui.pos.size < MAX_STARTERS) {
            AlertDialog(
                onDismissRequest = close,
                title = { Text(picked.name) },
                text = { Text("Booska: ${picked.position}") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.bringOn(picked.id, null)
                        close()
                    }) { Text("Geli goobta") }
                },
                dismissButton = { TextButton(onClick = close) { Text("Jooji") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Beddel ${picked.name}") },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text("Dooro ciyaartoyga uu bedelayo:", color = EgTextMuted)
                        team.players.filter { ui.pos.containsKey(it.id) }.forEach { s ->
                            TextButton(onClick = {
                                viewModel.bringOn(picked.id, s.id)
                                close()
                            }) { Text("${s.name} (${s.position})") }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = close) { Text("Jooji") } }
            )
        }
    }
}

@Composable
private fun EditablePitch(
    players: List<SportPlayer>,
    pos: Map<String, Pt>,
    editable: Boolean,
    onMove: (id: String, dx: Float, dy: Float) -> Unit,
    onTap: (id: String) -> Unit
) {
    val density = LocalDensity.current
    val chipW = with(density) { 64.dp.toPx() }
    val chipH = with(density) { 70.dp.toPx() }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(16.dp))
            .pitchBackground()
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        players.filter { pos.containsKey(it.id) }.forEach { p ->
            val pt = pos.getValue(p.id)
            key(p.id) {
                LineupChip(
                    player = p,
                    modifier = Modifier
                        .offset { IntOffset((pt.x * wPx - chipW / 2).roundToInt(), (pt.y * hPx - chipH / 2).roundToInt()) }
                        .then(
                            if (editable) {
                                Modifier
                                    .pointerInput(p.id) { detectTapGestures(onTap = { onTap(p.id) }) }
                                    .pointerInput(p.id, wPx, hPx) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            onMove(p.id, drag.x / wPx, drag.y / hPx)
                                        }
                                    }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}

@Composable
private fun LineupChip(player: SportPlayer, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.width(64.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(52.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(EgSurfaceHigh)
                    .border(2.dp, EgGreen, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = player.position,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = EgTextPrimary
                )
            }
            if (player.isCaptain) {
                Text(
                    text = "C",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CaptainBlue)
                        .padding(horizontal = 4.dp)
                )
            }
        }
        Text(
            text = player.name,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xAA000000))
                .padding(horizontal = 4.dp)
        )
    }
}

private fun Modifier.pitchBackground(): Modifier = this.drawBehind {
    val line = EgGreen.copy(alpha = 0.22f)
    val sw = 2.dp.toPx()
    val w = size.width
    val h = size.height
    val m = 10.dp.toPx()
    drawRect(brush = Brush.verticalGradient(listOf(Color(0xFF0B2A1B), Color(0xFF07170F), Color(0xFF0B2A1B))))
    drawRoundRect(
        color = line,
        topLeft = Offset(m, m),
        size = Size(w - 2 * m, h - 2 * m),
        cornerRadius = CornerRadius(16.dp.toPx()),
        style = Stroke(sw)
    )
    drawLine(line, Offset(m, h / 2), Offset(w - m, h / 2), sw)
    drawCircle(line, radius = 44.dp.toPx(), center = Offset(w / 2, h / 2), style = Stroke(sw))
    val bw = w * 0.52f
    val bh = h * 0.12f
    drawRect(line, Offset((w - bw) / 2, m), Size(bw, bh), style = Stroke(sw))
    drawRect(line, Offset((w - bw) / 2, h - m - bh), Size(bw, bh), style = Stroke(sw))
    val gw = w * 0.26f
    val gh = h * 0.045f
    drawRect(line, Offset((w - gw) / 2, m), Size(gw, gh), style = Stroke(sw))
    drawRect(line, Offset((w - gw) / 2, h - m - gh), Size(gw, gh), style = Stroke(sw))
}
