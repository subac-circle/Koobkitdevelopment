package com.egerony.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentCard

/**
 * The finished-tournament card (Menu > History > Dhamaaday, Menu > Tartamadayda > Dhamaaday):
 * "Dhamaaday" mark on top (the red LIVE mark instead while a match is live), the final as profile A vs profile B with the
 * score, the winner and the prize, then the numbers: how long it lasted, how many watched, watch time, follows, joined.
 */
@Composable
fun FinishedTournamentCard(
    t: Tournament,
    card: TournamentCard?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    live: Boolean = false
) {
    EgCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (live) {
                LiveBadge()
            } else {
                Text(
                    text = "Dhamaaday",
                    color = EgOnGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(EgGreen)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = t.name,
                style = MaterialTheme.typography.titleSmall,
                color = EgTextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))

        if (card != null && card.hasFinal) {
            // A vs B: profile of A, the score, profile of B
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Side(card.homePhoto, card.homeName.orEmpty(), card.homeUsername, modifier = Modifier.weight(1f))
                Text(
                    text = "${card.homeScore ?: 0} - ${card.awayScore ?: 0}",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = EgTextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Side(card.awayPhoto, card.awayName.orEmpty(), card.awayUsername, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            if (!card.winnerName.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("\uD83C\uDFC6 Guuleystaha: ", color = EgTextMuted, fontSize = 13.sp)
                    Text(card.winnerName, color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (card.prizeCents > 0) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "\uD83D\uDCB0 " + money(card.prizeCents),
                            color = EgAccent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("\u23F1", card.durationMin?.let { "$it daq" } ?: "-", "Mudada")
                Stat("\uD83D\uDC41", card.viewersTotal.toString(), "Daawaday")
                Stat("\u25B6", minutesText(card.watchMinutes), "Watch time")
                Stat("\u2795", card.followsGained.toString(), "Follows")
                Stat("\uD83D\uDC65", card.joined.toString(), "Ku soo biiray")
            }
        } else {
            Text(
                text = "Natiijada lama helin. Ku soo biiray: ${card?.joined ?: t.participantCount}",
                color = EgTextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun Side(photo: String?, name: String, username: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AvatarImage(url = photo, name = name, size = 56.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = name,
            color = EgTextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!username.isNullOrBlank()) {
            Text(text = "@$username", color = EgTextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Stat(icon: String, value: String, label: String) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(EgSurfaceHigh)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "$icon $value", color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
        Text(text = label, color = EgTextMuted, fontSize = 9.sp, maxLines = 1)
    }
}

private fun money(cents: Int): String = "$" + String.format(java.util.Locale.US, "%.2f", cents / 100.0)

private fun minutesText(min: Int): String =
    if (min >= 60) "${min / 60}h ${(min % 60).toString().padStart(2, '0')}m" else "$min daq"
