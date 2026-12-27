package com.egerony.app.core.ui

import com.egerony.app.core.i18n.t
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import com.egerony.app.core.theme.EgTeal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.R
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgGold
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.ThemeState
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.GamePubg
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.data.model.AppNotification
import com.egerony.app.data.model.Game
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.core.util.GENERIC_ERROR_MESSAGE
import com.egerony.app.core.util.NO_INTERNET_MESSAGE
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.model.TournamentStatus

@Composable
fun EgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun EgLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.logo_koobkit),
        contentDescription = "Koobkit",
        modifier = modifier.size(size)
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.t(),
        style = MaterialTheme.typography.titleMedium,
        color = EgTextPrimary,
        modifier = modifier
    )
}

@Composable
fun StatusChip(text: String, background: Color, contentColor: Color = Color.White) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = contentColor)
    }
}

@Composable
fun LiveChip() {
    StatusChip(text = "LIVE", background = EgLiveRed)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = EgGreen, contentColor = EgOnGreen)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun PillTabs(
    items: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) EgGreen else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label.t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) EgOnGreen else EgTextMuted
                )
            }
        }
    }
}

@Composable
fun GameBadge(game: Game, size: Dp = 44.dp) {
    val shape = RoundedCornerShape(size / 4)
    Image(
        painter = painterResource(game.iconRes()),
        contentDescription = game.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .border(1.dp, game.accent(), shape)
    )
}

/**
 * A big home-screen card (Koobkit design): cream in light mode, deep green in dark mode, with an orange wedge at the
 * lower right, the game picture, a bold title + subtitle and a round chevron button.
 */
@Composable
fun FeatureCard(
    title: String,
    subtitle: String,
    emoji: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconRes: Int? = null
) {
    val dark = ThemeState.isDark
    val shape = RoundedCornerShape(28.dp)
    val fill = if (dark) {
        Brush.horizontalGradient(listOf(Color(0xFF0E2A1D), Color(0xFF15402B), Color(0xFF0B1A12)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFFFAF6ED), Color(0xFFF4EDDC), Color(0xFFEADFC4)))
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .drawBehind {
                // the orange wedge at the lower right
                val wedge = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.88f, size.height)
                    lineTo(size.width, size.height * 0.16f)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(wedge, Color(0xFFF26A1E))
            }
            .border(1.dp, if (dark) Color(0xFF2B6B46) else Color(0xFFE2D9BF), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(EgSurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            if (iconRes != null) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(text = emoji, fontSize = 30.sp)
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = EgTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (dark) EgGold else EgTextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (dark) Color(0xFF1A2A22) else Color(0xFFFCEBDD)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "\u203A",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = if (dark) Color.White else EgAccent
            )
        }
    }
}

@Composable
fun GameCard(game: Game, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FeatureCard(
        title = game.title,
        subtitle = game.subtitle,
        emoji = game.emoji,
        accent = game.cardEnd(),
        onClick = onClick,
        modifier = modifier,
        iconRes = game.iconRes()
    )
}

@Composable
fun TournamentStatusChip(tournament: Tournament) {
    when {
        tournament.joinedByMe -> StatusChip("Waad ku jirtaa", EgGreen, EgOnGreen)
        tournament.status == TournamentStatus.OPEN -> StatusChip("Furan", EgGreen.copy(alpha = 0.25f), EgGreen)
        tournament.status == TournamentStatus.ONGOING -> StatusChip("Socda", GamePubg, Color.White)
        tournament.status == TournamentStatus.FINISHED -> StatusChip("Dhammaaday", EgOutline, EgTextMuted)
        tournament.status == TournamentStatus.CANCELLED -> StatusChip("La joojiyay", EgOutline, EgTextMuted)
        else -> StatusChip("Draft", EgOutline, EgTextMuted)
    }
}

/** "0/10 ciyaartoy \u2022 harsan 10" (or just the count when there is no limit). */
fun tournamentCountText(t: Tournament): String {
    val noun = if (t.game == Game.SPORT) "kooxo" else "ciyaartoy"
    val max = t.maxParticipants ?: return "${t.participantCount} $noun"
    val left = (max - t.participantCount).coerceAtLeast(0)
    return "${t.participantCount}/$max $noun \u2022 harsan $left"
}

@Composable
fun TournamentRow(
    tournament: Tournament,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    TournamentCard(tournament, onClick, modifier, onLongClick)
}

/** Horizontally scrolling filter chips (fits many options on a phone). */
@Composable
fun ScrollableChips(
    items: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(if (isSelected) EgGreen else EgSurface)
                    .border(1.dp, if (isSelected) EgGreen else EgOutline, shape)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) EgOnGreen else EgTextMuted
                )
            }
        }
    }
}

/** Round photo, or the first letter of [name] when there is no photo. */
@Composable
fun AvatarImage(url: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(EgSurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            // saved on the phone (disk + memory): the picture is shown from the cache and does not need the internet each time
            val context = androidx.compose.ui.platform.LocalContext.current
            val request = remember(url) {
                coil.request.ImageRequest.Builder(context)
                    .data(url)
                    .diskCacheKey(url)
                    .memoryCacheKey(url)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.firstOrNull()?.uppercase() ?: "?",
                color = EgGreen,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

/** Spinner while loading the first time, otherwise error + retry. Use when data == null. */
/** A calm full-width message: a round icon, a title, one or two clear sentences and a retry button. */
@Composable
private fun StateMessage(emoji: String, title: String, body: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(38.dp))
                .background(EgSurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Text(text = emoji, fontSize = 34.sp)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = EgTextPrimary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = EgTextMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        WideButton(text = "Isku day mar kale", onClick = onRetry)
    }
}

/**
 * While loading: a spinner. After a failure: "Internet ma jiro" (with what to do) or a short clear sentence.
 * Technical details are never shown here (see ErrorLog).
 */
@Composable
fun LoadingOrError(loading: Boolean, error: String?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (loading) {
            SkeletonList(count = 3, modifier = Modifier.padding(horizontal = 0.dp))
        } else if (error == null || error == NO_INTERNET_MESSAGE) {
            StateMessage(
                emoji = "\uD83D\uDCE1",
                title = "Internet ma jiro",
                body = "Xogtan weli kuma jirto taleefankaaga. Isku xir internet hal mar; kadibna waxaa lagu kaydin doonaa si aad u aragto xitaa offline.",
                onRetry = onRetry
            )
        } else {
            StateMessage(
                emoji = "\u26A0\uFE0F",
                title = "Cilad ayaa dhacday",
                body = if (error == GENERIC_ERROR_MESSAGE) "Fadlan isku day mar kale. Haddii ay sii socoto, la xiriir taageerada." else error,
                onRetry = onRetry
            )
        }
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    val text = text.t()
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = EgTextMuted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp)
    )
}

@Composable
fun NotificationRow(item: AppNotification, modifier: Modifier = Modifier) {
    EgCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(EgSurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Text(text = item.kind.emoji, fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary
                )
                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.timeAgo,
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
    }
}
