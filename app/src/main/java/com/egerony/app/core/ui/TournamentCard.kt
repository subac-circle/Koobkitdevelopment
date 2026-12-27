package com.egerony.app.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTeal
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.Tournament

// ------------------------------------------------------------------ labels (same words on the card and the details)

fun matchFormatLabel(code: String): String = when (code) {
    "best_of_3" -> "Best of 3"
    "best_of_5" -> "Best of 5"
    "best_of_7" -> "Best of 7"
    else -> "Best of 1"
}

fun platformLabel(code: String): String = when (code) {
    "ios_mobile" -> "iOS mobile"
    "desktop" -> "Desktop"
    else -> "Android mobile"
}

fun regionLabel(region: String): String = if (region.equals("open", ignoreCase = true)) "Open (Global)" else region

fun formatLabel(code: String): String = when (code) {
    "knockout" -> "Knockout"
    "round_robin" -> "Round Robin"
    "groups_knockout" -> "Round Robin + Knockout"
    else -> code.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** "$0 (Free)" now; a price like "$5.00" once paid tournaments exist. */
fun entryLabel(t: Tournament): String =
    if (t.isFree) "\$0 (Free)" else "\$" + String.format(java.util.Locale.US, "%.2f", t.entryFeeCents / 100.0)

/** "1/6" (or just the number when there is no limit). */
fun joinedLabel(t: Tournament): String = t.maxParticipants?.let { "${t.participantCount}/$it" } ?: "${t.participantCount}"

// ------------------------------------------------------------------ poster + card

/** The tournament picture: the game's logo on a poster in the game's colour, with the format and the status. */
@Composable
fun TournamentPoster(t: Tournament, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Brush.horizontalGradient(listOf(EgTeal, t.game.cardEnd())))
    ) {
        Image(
            painter = painterResource(t.game.thumbRes()),
            contentDescription = t.game.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(
                text = formatLabel(t.format) + "  \u2022  " + matchFormatLabel(t.matchFormat),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.sp
            )
        }
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (t.isFree) StatusChip("FREE", EgGreen, EgOnGreen) else StatusChip(entryLabel(t), Color.White, Color.Black)
            TournamentStatusChip(t)
        }
    }
}

@Composable
private fun FactPill(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = EgTextMuted,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EgSurfaceHigh)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** One tournament in a list: picture, name, how many joined, and the key facts. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TournamentCard(
    t: Tournament,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        TournamentPoster(t)
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = (if (t.isPrivate) "\uD83D\uDD12 " else "") + t.name,
                style = MaterialTheme.typography.titleMedium,
                color = EgTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Ku soo biiray " + joinedLabel(t),
                    style = MaterialTheme.typography.bodyMedium,
                    color = EgGreen,
                    fontWeight = FontWeight.SemiBold
                )
                val date = t.startsAt?.let { formatDateTime(it) }
                if (date != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(text = date, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FactPill(regionLabel(t.region))
                FactPill(platformLabel(t.platform))
                if (!t.sponsorName.isNullOrBlank()) FactPill("Sponsor: " + t.sponsorName)
            }
        }
    }
}

// ------------------------------------------------------------------ details screen

@Composable
private fun FactRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = EgTextPrimary,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f)
        )
    }
}

@Composable
private fun TextSection(title: String, body: String) {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = EgTextPrimary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
    }
}

/** Poster, key facts, description, game rules and sponsor of one tournament (items of the details list). */
fun LazyListScope.tournamentInfoItems(t: Tournament) {
    item { TournamentPoster(t, Modifier.clip(RoundedCornerShape(18.dp))) }
    item {
        EgCard(modifier = Modifier.fillMaxWidth()) {
            FactRow("Ku soo biiray", joinedLabel(t))
            FactRow("Nooca", formatLabel(t.format))
            FactRow("Platform", platformLabel(t.platform))
            FactRow("Entry fee", entryLabel(t))
            FactRow("Match format", matchFormatLabel(t.matchFormat))
            FactRow("Region", regionLabel(t.region))
            FactRow("Daawadayaasha LIVE", t.maxViewers?.let { "ugu badnaan $it qof" } ?: "Xad la'aan")
            t.startsAt?.let { FactRow("Bilow", formatDateTime(it)) }
        }
    }
    if (!t.description.isNullOrBlank()) item { TextSection("Faahfaahin", t.description) }
    if (!t.rules.isNullOrBlank()) item { TextSection("Game rules", t.rules) }
    if (!t.sponsorName.isNullOrBlank() || !t.prizeText.isNullOrBlank()) {
        item {
            EgCard(modifier = Modifier.fillMaxWidth()) {
                Text("Sponsor & abaalmarin", style = MaterialTheme.typography.titleSmall, color = EgTextPrimary, fontWeight = FontWeight.Bold)
                if (!t.prizeText.isNullOrBlank()) {
                    Spacer(Modifier.size(6.dp))
                    FactRow("Abaalmarinta", t.prizeText)
                }
                if (!t.sponsorName.isNullOrBlank()) FactRow("Sponsor", t.sponsorName)
                if (!t.sponsorDetails.isNullOrBlank()) {
                    Spacer(Modifier.size(4.dp))
                    Text(t.sponsorDetails, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
                }
            }
        }
    }
}
