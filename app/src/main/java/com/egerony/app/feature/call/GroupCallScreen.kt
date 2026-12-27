package com.egerony.app.feature.call

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.data.call.GroupCallManager
import com.egerony.app.data.call.GroupPhase
import com.egerony.app.data.call.GroupTile

private val Neon = Color(0xFFF05D30)
private val LeaveRed = Color(0xFFE53935)

@Composable
fun GroupCallScreen(manager: GroupCallManager, onClose: () -> Unit) {
    val ui by manager.ui.collectAsState()
    LaunchedEffect(ui.phase) { if (ui.phase == GroupPhase.IDLE) onClose() }
    // Back keeps the call running (the notification and the chat banner bring the screen back).
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF020A07), Color(0xFF04120C), Color(0xFF020A07))))
    ) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = ui.title.ifBlank { "Koox" },
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when (ui.phase) {
                        GroupPhase.CONNECTING -> "Wuu xirmayaa..."
                        GroupPhase.ACTIVE -> "%02d:%02d \u00B7 %d qof".format(ui.seconds / 60, ui.seconds % 60, ui.tiles.size)
                        GroupPhase.ENDED -> ui.note ?: "Wicitaanku wuu dhammaaday"
                        GroupPhase.IDLE -> ""
                    },
                    color = Color(0xFFC9D6E2),
                    fontSize = 16.sp
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(ui.tiles, key = { it.userId }) { t -> TileView(t) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundButton(
                    icon = if (ui.micOn) R.drawable.ic_chat_mic else R.drawable.ic_call_mic_off,
                    label = if (ui.micOn) "Mute" else "Unmute",
                    highlight = !ui.micOn
                ) { manager.toggleMic() }
                RoundButton(icon = R.drawable.ic_call_speaker, label = "Speaker", highlight = ui.speakerOn) {
                    manager.toggleSpeaker()
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(LeaveRed)
                            .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                            .clickable { manager.leave() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_call_end), "Ka bax", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Ka bax", color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun TileView(t: GroupTile) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            if (t.speaking) SpeakingRing()
            AvatarImage(url = t.avatarUrl, name = t.name, size = 80.dp)
            if (!t.micOn) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1B1530)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_call_mic_off), "Muted", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(
            text = if (t.isMe) "${t.name} (adiga)" else t.name,
            color = Color.White,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** A small green ring around the picture of the person who is talking: it pulses outwards while they speak. */
@Composable
private fun SpeakingRing() {
    val transition = rememberInfiniteTransition(label = "speaking")
    val p by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val maxR = size.minDimension / 2f
        val stroke = Stroke(width = 3.dp.toPx())
        drawCircle(Neon, radius = maxR * 0.80f, style = stroke)
        drawCircle(Neon.copy(alpha = (1f - p) * 0.55f), radius = maxR * (0.80f + 0.20f * p), style = stroke)
    }
}

@Composable
private fun RoundButton(icon: Int, label: String, highlight: Boolean, size: Dp = 60.dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (highlight) Color.White else Color.White.copy(alpha = 0.14f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(icon),
                contentDescription = label,
                tint = if (highlight) Color(0xFF04120C) else Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}
