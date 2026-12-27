package com.egerony.app.feature.call

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.egerony.app.R
import com.egerony.app.data.call.CallEnd
import com.egerony.app.data.call.CallManager
import com.egerony.app.data.call.CallPhase
import com.egerony.app.data.call.CallUi
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack

private val NeonGreen = Color(0xFFF05D30)
private val AcceptGreen = Color(0xFF00C853)
private val RejectRed = Color(0xFFE53935)
private val SubtleBlue = Color(0xFF8FA3B8)

@Composable
fun CallScreen(
    manager: CallManager,
    autoAccept: Boolean,
    onAutoAcceptDone: () -> Unit,
    onClose: () -> Unit
) {
    val ui by manager.ui.collectAsState()
    val remote by manager.remoteVideo.collectAsState()
    val local by manager.localVideo.collectAsState()
    val context = LocalContext.current

    val needed = remember(ui.video) {
        if (ui.video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    }
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.isNotEmpty() && granted.values.all { it }) {
            manager.accept()
        } else {
            Toast.makeText(context, "Ogolaanshaha makarafoonka/kamaradda ayaa loo baahan yahay", Toast.LENGTH_LONG).show()
            manager.decline()
        }
    }
    val accept: () -> Unit = {
        val ok = needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (ok) manager.accept() else askPermissions.launch(needed)
    }

    LaunchedEffect(Unit) { manager.onUiVisible() }
    LaunchedEffect(ui.phase) {
        if (ui.phase == CallPhase.IDLE) onClose()
    }
    LaunchedEffect(autoAccept, ui.phase) {
        if (autoAccept && ui.phase == CallPhase.INCOMING) {
            onAutoAcceptDone()
            accept()
        }
    }
    // Back keeps an ongoing call running (the notification brings the screen back); it does not hang up.
    BackHandler(enabled = ui.phase == CallPhase.ACTIVE || ui.phase == CallPhase.CONNECTING) { onClose() }

    val room = manager.currentRoom
    val remoteTrack = remote
    val showRemoteVideo = ui.phase == CallPhase.ACTIVE && ui.video && remoteTrack != null && room != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF020A07), Color(0xFF04120C), Color(0xFF020A07))))
    ) {
        if (showRemoteVideo && room != null && remoteTrack != null) {
            VideoSurface(room, remoteTrack, mirror = false, modifier = Modifier.fillMaxSize())
        } else {
            Backdrop()
        }

        Column(
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StatusLine(ui)
            if (showRemoteVideo) {
                Text(
                    text = ui.peerName,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
                PulsingAvatar(
                    name = ui.peerName,
                    url = ui.peerAvatar,
                    pulsing = ui.phase == CallPhase.INCOMING || ui.phase == CallPhase.CALLING || ui.phase == CallPhase.RINGING
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    text = ui.peerName,
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(if (ui.video) R.drawable.ic_chat_videocam else R.drawable.ic_chat_call),
                        contentDescription = null,
                        tint = SubtleBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = subtitle(ui), color = SubtleBlue, fontSize = 18.sp)
                }
                Spacer(Modifier.weight(1.4f))
            }
            Controls(ui, manager, accept)
        }

        // my own camera, small, top right
        val localTrack = local
        if (ui.phase == CallPhase.ACTIVE && ui.video && localTrack != null && room != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .systemBarsPadding()
                    .padding(top = 56.dp, end = 12.dp)
                    .size(width = 104.dp, height = 148.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(2.dp, NeonGreen, RoundedCornerShape(14.dp))
            ) {
                VideoSurface(room, localTrack, mirror = true, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

private fun subtitle(ui: CallUi): String =
    if (ui.outgoing) {
        if (ui.video) "Video call" else "Voice call"
    } else {
        if (ui.video) "Incoming video call…" else "Incoming voice call…"
    }

private fun statusText(ui: CallUi): String = when (ui.phase) {
    CallPhase.INCOMING -> "Ringing"
    CallPhase.CALLING -> "Calling…"
    CallPhase.RINGING -> "Ringing…"
    CallPhase.CONNECTING -> "Connecting…"
    CallPhase.ACTIVE -> "%02d:%02d".format(ui.seconds / 60, ui.seconds % 60)
    CallPhase.ENDED -> when (ui.end) {
        CallEnd.DECLINED -> "Call declined"
        CallEnd.NO_ANSWER -> "No answer"
        CallEnd.FAILED -> ui.note ?: "Call failed"
        else -> "Call ended"
    }
    CallPhase.IDLE -> ""
}

@Composable
private fun StatusLine(ui: CallUi) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 56.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (ui.phase == CallPhase.INCOMING || ui.phase == CallPhase.RINGING || ui.phase == CallPhase.CALLING) {
            Icon(
                painterResource(R.drawable.ic_chat_call),
                contentDescription = null,
                tint = NeonGreen,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text = statusText(ui), color = Color(0xFFC9D6E2), fontSize = 18.sp)
    }
}

@Composable
private fun Controls(ui: CallUi, manager: CallManager, accept: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp, top = 12.dp)) {
        when (ui.phase) {
            CallPhase.INCOMING -> Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                RoundAction(R.drawable.ic_call_end, "Reject", RejectRed) { manager.decline() }
                RoundAction(R.drawable.ic_chat_call, "Accept", AcceptGreen) { accept() }
            }
            CallPhase.CALLING, CallPhase.RINGING, CallPhase.CONNECTING -> Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                RoundAction(R.drawable.ic_call_end, if (ui.phase == CallPhase.CONNECTING) "End" else "Cancel", RejectRed) {
                    manager.hangup()
                }
            }
            CallPhase.ACTIVE -> Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Toggle(
                        icon = if (ui.micOn) R.drawable.ic_chat_mic else R.drawable.ic_call_mic_off,
                        label = if (ui.micOn) "Mute" else "Unmute",
                        highlight = !ui.micOn
                    ) { manager.toggleMic() }
                    Toggle(icon = R.drawable.ic_call_speaker, label = "Speaker", highlight = ui.speakerOn) {
                        manager.toggleSpeaker()
                    }
                    if (ui.video) {
                        Toggle(
                            icon = if (ui.cameraOn) R.drawable.ic_chat_videocam else R.drawable.ic_call_videocam_off,
                            label = if (ui.cameraOn) "Camera" else "Camera off",
                            highlight = !ui.cameraOn
                        ) { manager.toggleCamera() }
                        Toggle(icon = R.drawable.ic_call_flip, label = "Flip", highlight = false) { manager.flipCamera() }
                    }
                }
                Spacer(Modifier.height(24.dp))
                RoundAction(R.drawable.ic_call_end, "End", RejectRed) { manager.hangup() }
            }
            CallPhase.ENDED -> if (ui.end == CallEnd.DECLINED || ui.end == CallEnd.NO_ANSWER) {
                // the reject / no-answer sound is playing (up to 15 s): Cancel stops it
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RoundAction(R.drawable.ic_call_end, "Cancel", Color(0xFF4B5853)) { manager.dismissEnded() }
                }
            } else {
                Spacer(Modifier.height(96.dp))
            }
            else -> Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun RoundAction(icon: Int, label: String, color: Color, size: Dp = 76.dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(size + 22.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(color)
                    .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(size * 0.45f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(text = label, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
private fun Toggle(icon: Int, label: String, highlight: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(60.dp)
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
        Text(text = label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}

/** Big round picture with a green ring and (while it rings) waves going outwards. */
@Composable
private fun PulsingAvatar(name: String, url: String?, pulsing: Boolean) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "wave"
    )
    Box(modifier = Modifier.size(300.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = size.minDimension / 2f
            val stroke = Stroke(width = 2.dp.toPx())
            if (pulsing) {
                for (i in 0..2) {
                    val f = (progress + i / 3f) % 1f
                    drawCircle(
                        color = NeonGreen.copy(alpha = (1f - f) * 0.35f),
                        radius = maxR * (0.80f + 0.20f * f),
                        style = stroke
                    )
                }
            } else {
                drawCircle(NeonGreen.copy(alpha = 0.18f), radius = maxR * 0.9f, style = stroke)
            }
        }
        Box(
            modifier = Modifier
                .size(236.dp)
                .clip(CircleShape)
                .background(Color(0xFF0F1B17))
                .border(
                    4.dp,
                    Brush.linearGradient(listOf(Color(0xFF8CFFB8), AcceptGreen)),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.trim().take(1).uppercase().ifEmpty { "?" },
                color = NeonGreen,
                fontSize = 96.sp,
                fontWeight = FontWeight.Bold
            )
            if (!url.isNullOrBlank()) {
                AsyncImage(
                    model = url,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** Dark background with two green glowing curves in the corners (like the design). */
@Composable
private fun Backdrop() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val top = Path().apply {
            moveTo(0f, h * 0.13f)
            cubicTo(w * 0.10f, h * 0.07f, w * 0.26f, h * 0.05f, w * 0.34f, 0f)
        }
        val bottom = Path().apply {
            moveTo(w, h * 0.70f)
            cubicTo(w * 0.86f, h * 0.76f, w * 0.72f, h * 0.80f, w * 0.60f, h * 0.88f)
            cubicTo(w * 0.50f, h * 0.94f, w * 0.40f, h * 0.98f, w * 0.28f, h)
        }
        for (path in listOf(top, bottom)) {
            drawPath(path, NeonGreen.copy(alpha = 0.10f), style = Stroke(width = 22.dp.toPx(), cap = StrokeCap.Round))
            drawPath(path, NeonGreen.copy(alpha = 0.22f), style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round))
            drawPath(path, NeonGreen.copy(alpha = 0.85f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun VideoSurface(room: Room, track: VideoTrack, mirror: Boolean, modifier: Modifier) {
    key(track) {
        AndroidView(
            factory = { ctx ->
                TextureViewRenderer(ctx).also { renderer ->
                    room.initVideoRenderer(renderer)
                    if (mirror) setMirror(renderer)
                    track.addRenderer(renderer)
                }
            },
            onRelease = { renderer -> track.removeRenderer(renderer) },
            modifier = modifier
        )
    }
}

/** By name (reflection) so a different LiveKit version cannot break the build; without it the picture is just not mirrored. */
private fun setMirror(renderer: Any) {
    try {
        renderer.javaClass.getMethod("setMirror", java.lang.Boolean.TYPE).invoke(renderer, true)
    } catch (_: Throwable) {
    }
}
