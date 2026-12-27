package com.egerony.app.feature.follow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.data.follow.Follow
import com.egerony.app.data.model.MatchHeader

/** "Raac" buttons for the two teams and the league of a match (football alerts go to followers). */
@Composable
fun FollowBar(
    header: MatchHeader,
    follows: List<Follow>,
    error: String?,
    onToggle: (type: String, refId: String, name: String, logo: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    // Older server versions do not send ids: then there is nothing to follow.
    if (header.homeId.isBlank() || header.awayId.isBlank()) return

    fun on(type: String, id: String) = follows.any { it.type == type && it.refId == id }

    EgCard(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Raac ogeysiisyada",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = EgTextPrimary
        )
        Text(
            text = "Bilaabmid, goolal iyo natiijo ayaad helaysaa.",
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FollowPill(
                label = header.homeName,
                selected = on("team", header.homeId),
                onClick = { onToggle("team", header.homeId, header.homeName, header.homeLogo) },
                modifier = Modifier.weight(1f)
            )
            FollowPill(
                label = header.awayName,
                selected = on("team", header.awayId),
                onClick = { onToggle("team", header.awayId, header.awayName, header.awayLogo) },
                modifier = Modifier.weight(1f)
            )
        }
        if (header.leagueId.isNotBlank() && header.leagueName.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            FollowPill(
                label = header.leagueName,
                selected = on("league", header.leagueId),
                onClick = { onToggle("league", header.leagueId, header.leagueName, null) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(text = error, style = MaterialTheme.typography.bodySmall, color = EgLiveRed)
        }
    }
}

@Composable
private fun FollowPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) EgGreen else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (selected) EgGreen else EgOutline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = (if (selected) "\uD83D\uDD14 " else "+ ") + label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) EgOnGreen else EgTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
