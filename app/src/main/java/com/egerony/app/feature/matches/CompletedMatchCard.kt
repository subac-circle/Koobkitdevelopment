package com.egerony.app.feature.matches

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.core.util.formatDurationSo
import com.egerony.app.data.model.FinishedMatch

private val SideBlue = Color(0xFF1E6BFF)
private val SidePurple = Color(0xFF8A2BE2)
private val VsGold = Color(0xFFFFB900)

/**
 * "A VS B" poster of a COMPLETED match (same look as the LIVE poster) + below it: the winner, the result,
 * how long the match lasted, when it started and when it ended.
 */
@Composable
fun CompletedMatchCard(m: FinishedMatch, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val homeWon = m.winnerName != null && m.winnerName == m.homeName
    val awayWon = !homeWon && m.winnerName != null && m.winnerName == m.awayName
    val score = "${m.homeScore?.toString() ?: "-"} - ${m.awayScore?.toString() ?: "-"}"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            // two coloured halves
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(Color(0xFF0B2A6B), Color(0xFF061029))))
                )
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(Color(0xFF3A0F6B), Color(0xFF12062A))))
                )
            }
            // the two competitors
            Row(Modifier.fillMaxSize()) {
                PosterSide(m.homePhoto, m.homeName, SideBlue, homeWon, Modifier.weight(1f).fillMaxHeight())
                PosterSide(m.awayPhoto, m.awayName, SidePurple, awayWon, Modifier.weight(1f).fillMaxHeight())
            }
            // glowing divider
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF9FD0FF), Color.Transparent)))
            )
            // VS + final score
            Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "VS",
                    color = VsGold,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic
                )
                Text(
                    text = score,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Color(0xAA000000), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                )
            }
            // top row: game icon, tournament + round, COMPLETED
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GameBadge(m.game, size = 34.dp)
                Text(
                    text = "${m.tournamentName}  \u2022  Round ${m.round}",
                    color = Color.White,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StatusChip("COMPLETED", EgGreen, EgOnGreen)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val winner = (m.winnerName ?: "-") + if (m.iWon) " (adiga)" else ""
            DetailLine("\uD83C\uDFC6 Guuleystaha", winner, EgGreen, bold = true)
            DetailLine("\u26BD Natiijada", score)
            DetailLine("\u23F1 Muddada", formatDurationSo(m.durationSeconds))
            DetailLine("\u25B6 Bilaabmay", formatDateTime(m.startedAt, fallback = "-"))
            DetailLine("\u23F9 Dhamaaday", formatDateTime(m.finishedAt, fallback = "-"))
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String, valueColor: Color = EgTextPrimary, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f)
        )
    }
}

@Composable
private fun PosterSide(photo: String?, name: String?, accent: Color, won: Boolean, modifier: Modifier) {
    Box(modifier) {
        if (!photo.isNullOrBlank()) {
            AsyncImage(
                model = photo,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = (name?.trim()?.firstOrNull() ?: '?').uppercase(),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 60.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        // darken the bottom so the ribbon is readable
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
        )
        // trophy on the winner's side
        if (won) {
            Text(
                text = "\uD83C\uDFC6",
                fontSize = 26.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 44.dp)
            )
        }
        // name ribbon
        Text(
            text = name ?: "-",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .background(accent.copy(alpha = 0.92f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
