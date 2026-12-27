package com.egerony.app.feature.livesports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.data.model.Lineup
import com.egerony.app.data.model.LineupPlayer
import com.egerony.app.data.model.MatchDetail

private val HomeRing = EgGreen
private val AwayRing = Color(0xFF58B7FF)
private val YellowCard = Color(0xFFFFD43B)

// ---------- placing players on the pitch ----------
// The free source gives each starter a position code (G, CD-L, CM-R, RF, F ...) and the formation
// text (e.g. 3-4-2-1). Codes are ordered back to front, then left to right, then cut into rows
// using the formation numbers. If the numbers do not add up, rows are grouped by line instead.

private fun depthOf(pos: String): Double {
    val p = pos.uppercase()
    return when {
        p == "G" || p == "GK" -> 0.0
        p == "SW" -> 0.8
        p.startsWith("CD") || p in setOf("LB", "RB", "D", "CB", "LCB", "RCB") -> 1.0
        p == "LWB" || p == "RWB" -> 1.6
        p.startsWith("DM") || p == "CDM" -> 2.5
        p.startsWith("AM") || p == "CAM" -> 4.0
        p.startsWith("CF") || p in setOf("LF", "RF", "LW", "RW") -> 5.0
        p in setOf("F", "ST", "S", "FW") -> 6.0
        else -> 3.0 // CM, LM, RM, M and anything unknown: midfield
    }
}

/** Negative = left side (when the team attacks upward), positive = right side. */
private fun lateralOf(pos: String): Int {
    val p = pos.uppercase()
    return when {
        p in setOf("LB", "LM", "LWB", "LF", "LW", "LCB") -> -2
        p in setOf("RB", "RM", "RWB", "RF", "RW", "RCB") -> 2
        p.endsWith("-L") -> -1
        p.endsWith("-R") -> 1
        else -> 0
    }
}

/** Rows from the goalkeeper (first) to the forwards (last), each row ordered left to right. */
private fun buildRows(lineup: Lineup): List<List<LineupPlayer>> {
    val starters = lineup.players.filter { it.starter }
    if (starters.isEmpty()) return emptyList()
    val gk = starters.filter { depthOf(it.position) == 0.0 }.take(1)
    val outfield = starters.filter { it !in gk }
        .sortedWith(compareBy<LineupPlayer>({ depthOf(it.position) }, { lateralOf(it.position) }))

    val sizes = lineup.formation?.split("-")?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
    val lines: List<List<LineupPlayer>> =
        if (sizes.isNotEmpty() && sizes.sum() == outfield.size) {
            var from = 0
            sizes.map { n -> outfield.subList(from, from + n).also { from += n } }
        } else {
            listOf(
                outfield.filter { depthOf(it.position) <= 1.6 },
                outfield.filter { depthOf(it.position) > 1.6 && depthOf(it.position) < 5.0 },
                outfield.filter { depthOf(it.position) >= 5.0 }
            ).filter { it.isNotEmpty() }
        }
    val rows = mutableListOf<List<LineupPlayer>>()
    if (gk.isNotEmpty()) rows += listOf(gk)
    lines.forEach { line -> rows += line.sortedBy { lateralOf(it.position) } }
    return rows
}

// ---------- screen part ----------

internal fun LazyListScope.lineupsTab(d: MatchDetail) {
    if (d.home == null && d.away == null) {
        item { EmptyHint("Lineup-ka weli lama sii deyn. Inta badan wuxuu soo baxaa ~1 saac ka hor ciyaarta.") }
        return
    }
    item(key = "pitch") { Pitch(d) }
    item(key = "subs_home") { SubsCard(d.header.homeName, d.home, HomeRing) }
    item(key = "subs_away") { SubsCard(d.header.awayName, d.away, AwayRing) }
}

@Composable
private fun Pitch(d: MatchDetail) {
    val shape = RoundedCornerShape(20.dp)
    // Home on top (goalkeeper at the top), away at the bottom (goalkeeper at the bottom).
    // The home side is mirrored so that both teams' left/right match what you see on TV.
    val homeRows = d.home?.let { buildRows(it) }.orEmpty().map { it.reversed() }
    val awayRows = d.away?.let { buildRows(it) }.orEmpty().reversed()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, EgOutline, shape)
            .pitchBackground()
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TeamHeader(d.header.homeName, d.header.homeLogo, d.home?.formation, HomeRing)
        if (homeRows.isEmpty()) NoLineup() else homeRows.forEach { PitchRow(it, HomeRing) }
        Spacer(Modifier.height(22.dp))
        if (awayRows.isEmpty()) NoLineup() else awayRows.forEach { PitchRow(it, AwayRing) }
        TeamHeader(d.header.awayName, d.header.awayLogo, d.away?.formation, AwayRing)
    }
}

@Composable
private fun NoLineup() {
    Text(
        text = "Lineup-ka kooxdan weli ma jiro.",
        style = MaterialTheme.typography.bodySmall,
        color = EgTextMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
    )
}

@Composable
private fun TeamHeader(name: String, logo: String?, formation: String?, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (logo != null) {
            AsyncImage(model = logo, contentDescription = name, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (!formation.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(EgBackground.copy(alpha = 0.7f))
                    .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(text = formation, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
            }
        }
    }
}

@Composable
private fun PitchRow(players: List<LineupPlayer>, ring: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top
    ) {
        players.forEach { PlayerChip(it, ring) }
    }
}

@Composable
private fun PlayerChip(p: LineupPlayer, ring: Color) {
    Column(
        modifier = Modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(EgSurfaceHigh)
                    .border(2.dp, ring, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (p.photo != null) {
                    AsyncImage(
                        model = p.photo,
                        contentDescription = p.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = p.jersey.ifBlank { "-" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = EgTextPrimary
                    )
                }
            }
            if (p.goals > 0) {
                Badge(if (p.goals > 1) "\u26BD${p.goals}" else "\u26BD", Modifier.align(Alignment.TopEnd))
            }
            if (p.assists > 0) {
                Badge("\uD83D\uDC5F", Modifier.align(Alignment.TopStart))
            }
            if (p.red > 0) {
                CardBadge(EgLiveRed, Modifier.align(Alignment.BottomEnd))
            } else if (p.yellow > 0) {
                CardBadge(YellowCard, Modifier.align(Alignment.BottomEnd))
            }
            if (p.subbedOut) {
                Badge("\u25BC", Modifier.align(Alignment.BottomStart), color = EgLiveRed)
            }
        }
        Text(
            text = p.shortName.ifBlank { p.name },
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (p.subbedOut && p.subMinute.isNotBlank()) {
            Text(text = p.subMinute, fontSize = 10.sp, color = EgLiveRed, maxLines = 1)
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier, color: Color = EgTextPrimary) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(EgBackground.copy(alpha = 0.85f))
            .padding(horizontal = 3.dp, vertical = 1.dp)
    ) {
        Text(text = text, fontSize = 10.sp, color = color, maxLines = 1)
    }
}

@Composable
private fun CardBadge(color: Color, modifier: Modifier) {
    Box(
        modifier = modifier
            .size(width = 10.dp, height = 14.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color)
    )
}

/** Dark-green pitch with thin green lines (centre line, circle, boxes), in the app's colours. */
private fun Modifier.pitchBackground(): Modifier = this.drawBehind {
    val line = EgGreen.copy(alpha = 0.22f)
    val sw = 2.dp.toPx()
    val w = size.width
    val h = size.height
    val m = 10.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF0B2A1B), Color(0xFF07170F), Color(0xFF0B2A1B))
        )
    )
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
    val bh = h * 0.09f
    drawRect(line, Offset((w - bw) / 2, m), Size(bw, bh), style = Stroke(sw))
    drawRect(line, Offset((w - bw) / 2, h - m - bh), Size(bw, bh), style = Stroke(sw))
    val gw = w * 0.26f
    val gh = h * 0.035f
    drawRect(line, Offset((w - gw) / 2, m), Size(gw, gh), style = Stroke(sw))
    drawRect(line, Offset((w - gw) / 2, h - m - gh), Size(gw, gh), style = Stroke(sw))
}

// ---------- substitutes ----------

@Composable
private fun SubsCard(teamName: String, lineup: Lineup?, color: Color) {
    val subs = lineup?.players?.filter { !it.starter }.orEmpty()
    if (subs.isEmpty()) return
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .padding(14.dp)
    ) {
        SectionTitle("Substitutes \u2022 $teamName")
        Spacer(Modifier.height(6.dp))
        subs.forEach { p -> SubLine(p, color) }
    }
}

@Composable
private fun SubLine(p: LineupPlayer, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = p.jersey.ifBlank { "-" },
            style = MaterialTheme.typography.labelLarge,
            color = color,
            modifier = Modifier.width(32.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = p.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = EgTextPrimary
            )
            if (p.subbedIn) {
                val who = p.subbedInFor?.let { " \u2022 $it" }.orEmpty()
                Text(
                    text = "\u25B2 ${p.subMinute}$who",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgGreen
                )
            }
        }
        if (p.goals > 0) Text("\u26BD${if (p.goals > 1) p.goals else ""}", fontSize = 12.sp, color = EgTextPrimary)
        if (p.yellow > 0 && p.red == 0) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(width = 9.dp, height = 12.dp).clip(RoundedCornerShape(2.dp)).background(YellowCard))
        }
        if (p.red > 0) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(width = 9.dp, height = 12.dp).clip(RoundedCornerShape(2.dp)).background(EgLiveRed))
        }
    }
}
