package com.egerony.app.feature.tournaments

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.DarkButton
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkInfoPill
import com.egerony.app.core.ui.KkStatus
import com.egerony.app.core.ui.KkStatusPill
import com.egerony.app.core.ui.entryLabel
import com.egerony.app.core.ui.formatLabel
import com.egerony.app.core.ui.joinedLabel
import com.egerony.app.core.ui.thumbRes
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus

/** The state shown on a card: LIVE wins over the stored status. */
fun tournamentKkStatus(t: Tournament, liveIds: Set<String>): KkStatus = when {
    t.id in liveIds -> KkStatus.LIVE
    t.status == TournamentStatus.ONGOING -> KkStatus.ONGOING
    t.status == TournamentStatus.FINISHED -> KkStatus.FINISHED
    else -> KkStatus.OPEN
}

private fun prizeLabel(t: Tournament): String = t.prizeText?.takeIf { it.isNotBlank() } ?: entryLabel(t)

/** Big banner (swipe left / right): the most active tournaments, LIVE ones first. */
@Composable
fun TournamentHeroPager(items: List<Tournament>, liveIds: Set<String>, onOpen: (String) -> Unit) {
    if (items.isEmpty()) return
    val pager = rememberPagerState(pageCount = { items.size })
    Column {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { page ->
            HeroCard(items[page], tournamentKkStatus(items[page], liveIds), onOpen = { onOpen(items[page].id) })
        }
        if (items.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(items.size) { i ->
                    val on = pager.currentPage == i
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .height(6.dp)
                            .width(if (on) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (on) EgGreen else EgOutline)
                    )
                }
            }
        }
    }
}

/** Big trophy card (also used for tournaments that are open to join). */
@Composable
fun TournamentHeroCard(t: Tournament, onOpen: () -> Unit) = HeroCard(t, tournamentKkStatus(t, emptySet()), onOpen)

@Composable
private fun HeroCard(t: Tournament, status: KkStatus, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(shape)
            .border(1.5.dp, EgGoldBorder, shape)
            .clickable(onClick = onOpen)
    ) {
        Image(
            painter = painterResource(R.drawable.tourn_hero_banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.CenterEnd,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(EgBackground.copy(alpha = 0.95f), EgBackground.copy(alpha = 0.6f), Color.Transparent))
            )
        )
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KkStatusPill(status, label = if (status == KkStatus.LIVE) "LIVE NOW" else null)
            Text(
                t.name,
                color = EgGreen,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(0.62f)
            )
            Text("\uD83C\uDFC6 " + prizeLabel(t), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                "\uD83D\uDC65 " + joinedLabel(t) + " Players" + (t.startsAt?.let { "  \u2022  " + formatDateTime(it) } ?: ""),
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            GoldButton(
                text = when {
                    status == KkStatus.LIVE -> "Watch Now"
                    t.joinedByMe || status != KkStatus.OPEN -> "View"
                    else -> "Join Now"
                },
                onClick = onOpen,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth(0.55f)
            )
        }
    }
}

/** One tournament row: game picture, status, name, short line, prize / players / date, and the action. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TournamentListCard(
    t: Tournament,
    status: KkStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, if (status == KkStatus.LIVE) EgGoldBorder else EgOutline, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(t.game.thumbRes()),
            contentDescription = t.game.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(84.dp).clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            KkStatusPill(status)
            Text(
                (if (t.isPrivate) "\uD83D\uDD12 " else "") + t.name,
                color = EgTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                t.description?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() } ?: formatLabel(t.format),
                color = EgTextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "\uD83C\uDFC6 " + prizeLabel(t) + "   \uD83D\uDC65 " + joinedLabel(t) + (t.startsAt?.let { "   \uD83D\uDCC5 " + formatDateTime(it) } ?: ""),
                color = EgTextPrimary.copy(alpha = 0.85f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            status == KkStatus.LIVE -> DarkButton("Watch \u25B6", onClick = onClick, height = 40.dp)
            status == KkStatus.OPEN && !t.joinedByMe -> GoldButton("Join \u203A", onClick = onClick, height = 40.dp)
            else -> DarkButton("View", onClick = onClick, height = 40.dp)
        }
    }
}
