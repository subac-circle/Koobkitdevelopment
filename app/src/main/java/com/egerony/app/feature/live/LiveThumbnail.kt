package com.egerony.app.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.shadow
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
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LiveChip
import com.egerony.app.data.model.Game
import com.egerony.app.data.model.LiveGameMatch

private val SideBlue = Color(0xFF1E6BFF)
private val SidePurple = Color(0xFF8A2BE2)
private val VsGold = Color(0xFFFFC21A)

/**
 * "A  VS  B" poster for a LIVE match: the two competitors' pictures (blue / purple side), their names on a
 * ribbon, a VS in the middle, the game icon, the LIVE chip and the score.
 */
@Composable
fun LiveMatchThumbnail(match: LiveGameMatch, onClick: () -> Unit, modifier: Modifier = Modifier, viewers: Int? = null) {
    if (match.game == Game.EFOOTBALL || match.game == Game.FC_MOBILE) {
        EfootballLiveThumbnail(match, onClick, modifier, viewers)
        return
    }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .border(1.dp, Color(0x33FFFFFF), shape)
            .clickable(onClick = onClick)
    ) {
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
            Side(match.homePhoto, match.homeName, SideBlue, Modifier.weight(1f).fillMaxHeight())
            Side(match.awayPhoto, match.awayName, SidePurple, Modifier.weight(1f).fillMaxHeight())
        }
        // glowing divider
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxHeight()
                .width(2.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF9FD0FF), Color.Transparent)))
        )
        // VS + score
        Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "VS",
                color = VsGold,
                fontSize = 40.sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic
            )
            if (!match.isDuel) Text(
                text = "${match.homeScore} - ${match.awayScore}",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color(0xAA000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
            if (!match.sharing) {
                Text(
                    text = "Weli lama wadaagin",
                    color = Color(0xCCFFFFFF),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        if (match.iAmReferee) {
            Text(
                text = "You are the referee",
                color = Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 50.dp)
                    .background(VsGold, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
        // top row: game icon, tournament name, LIVE
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GameBadge(match.game, size = 34.dp)
            Text(
                text = match.tournamentName,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (match.game == Game.SPORT) "\uD83D\uDCF7" else "\uD83D\uDDA5",
                fontSize = 14.sp
            )
            if (viewers != null) {
                Text(
                    text = "\uD83D\uDC41 $viewers",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            LiveChip()
        }
    }
}

@Composable
private fun Side(photo: String?, name: String?, accent: Color, modifier: Modifier) {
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
            // no picture: a big initial
            Text(
                text = (name?.trim()?.firstOrNull() ?: '?').uppercase(),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        // darken the bottom so the ribbon is readable
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
        )
        // name ribbon
        Text(
            text = name ?: "-",
            color = Color.White,
            fontSize = 17.sp,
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


val EfBlue = Color(0xFF2D8CFF)
val EfRed = Color(0xFFE5242B)
val EfYellow = Color(0xFFFFE600)
val FcGreen = Color(0xFF22E04A)

/**
 * eFootball LIVE poster (blue stadium, yellow accents): the two players' REAL profile pictures in round frames
 * (blue = A, red = B), their real names on ribbons, VS and a big red "LIVE NOW". Drawn with code only (no image asset).
 */
@Composable
fun EfootballLiveThumbnail(
    match: LiveGameMatch,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewers: Int? = null,
    aspect: Float = 1.45f,
    title: String = if (match.game == Game.FC_MOBILE) "FC MOBILE" else "eFOOTBALL"
) {
    val shape = RoundedCornerShape(20.dp)
    val fc = match.game == Game.FC_MOBILE
    val accent = if (fc) FcGreen else EfYellow
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(shape)
            .border(1.dp, Color(0x55FFFFFF), shape)
            .background(Brush.verticalGradient(if (fc) listOf(Color(0xFF06223F), Color(0xFF041326), Color(0xFF020A10)) else listOf(Color(0xFF0B35B8), Color(0xFF071A66), Color(0xFF040C33))))
            .clickable(onClick = onClick)
    ) {
        val w = maxWidth
        val circle = w * 0.31f
        // grass strip + yellow lightning accents
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(listOf(Color(0xFF1B8F2E), Color(0xFF0B5A1B))),
                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height * 0.86f),
                size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.14f)
            )
            fun streak(x0: Float, x1: Float, x2: Float, x3: Float, color: Color) {
                val path = Path().apply {
                    moveTo(size.width * x0, 0f); lineTo(size.width * x1, 0f)
                    lineTo(size.width * x2, size.height * 0.28f); lineTo(size.width * x3, size.height * 0.28f); close()
                }
                drawPath(path, color)
            }
            streak(0.04f, 0.10f, 0.20f, 0.16f, accent.copy(alpha = 0.85f))
            streak(0.96f, 0.90f, 0.80f, 0.84f, accent.copy(alpha = 0.85f))
            streak(0.10f, 0.13f, 0.24f, 0.22f, EfBlue.copy(alpha = 0.6f))
            streak(0.90f, 0.87f, 0.76f, 0.78f, EfBlue.copy(alpha = 0.6f))
        }
        // top: game wordmark (text only) + tournament name
        Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = if (fc) Color.White else EfYellow,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                fontStyle = FontStyle.Italic
            )
            Text(
                text = match.tournamentName,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 36.dp)
            )
        }
        if (viewers != null) {
            Text(
                text = "\uD83D\uDC41 $viewers",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(Color(0x88000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        // the two players
        Row(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(top = 14.dp, bottom = 34.dp, start = 10.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EfPlayer(match.homePhoto, match.homeName, EfBlue, circle, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 2.dp)) {
                Text(
                    text = "VS",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic
                )
                if (!match.isDuel) Text(
                    text = "${match.homeScore} - ${match.awayScore}",
                    color = EfYellow,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 1.dp)
                )
            }
            EfPlayer(match.awayPhoto, match.awayName, EfRed, circle, Modifier.weight(1f))
        }
        // LIVE NOW
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .fillMaxWidth(0.62f)
                .shadow(8.dp, RoundedCornerShape(14.dp), ambientColor = EfYellow, spotColor = EfYellow)
                .background(Brush.verticalGradient(listOf(Color(0xFFFF3B3B), Color(0xFFC40F16))), RoundedCornerShape(14.dp))
                .border(1.5.dp, EfYellow.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
                .padding(vertical = 5.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("\u25CF ", color = Color.White, fontSize = 13.sp)
            Text("LIVE NOW", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
        }
        if (match.iAmReferee) {
            Text(
                text = "You are the referee",
                color = Color.Black,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(EfYellow, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun EfPlayer(photo: String?, name: String?, ring: Color, size: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(3.dp, ring, CircleShape)
                .background(Brush.verticalGradient(listOf(ring.copy(alpha = 0.55f), Color(0xFF061029))))
        ) {
            if (!photo.isNullOrBlank()) {
                AsyncImage(
                    model = photo,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    text = (name?.trim()?.firstOrNull() ?: '?').uppercase(),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
        Text(
            text = (name ?: "-").uppercase(),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth(0.95f)
                .background(ring.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
