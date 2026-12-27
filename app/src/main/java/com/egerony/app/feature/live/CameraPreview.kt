package com.egerony.app.feature.live

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.egerony.app.R
import com.egerony.app.core.ui.LiveChip
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack

/**
 * What the camera person sees while filming: his own camera picture (the same picture the viewers get),
 * the LIVE chip, how many people are connected, and a button to flip front / back camera.
 */
@Composable
fun CameraPreview(
    room: Room,
    track: VideoTrack,
    viewers: Int,
    onFlip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(360.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
    ) {
        key(track) {
            AndroidView(
                factory = { ctx ->
                    TextureViewRenderer(ctx).also { renderer ->
                        room.initVideoRenderer(renderer)
                        setFitScaling(renderer)
                        track.addRenderer(renderer)
                    }
                },
                onRelease = { renderer -> track.removeRenderer(renderer) },
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(modifier = Modifier.align(Alignment.TopStart).padding(10.dp)) { LiveChip() }
        Text(
            text = "\uD83D\uDC41 $viewers",
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onFlip),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.ic_call_flip),
                contentDescription = "Flip camera",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** Show the WHOLE picture (letterbox), by reflection so another LiveKit version cannot break the build. */
private fun setFitScaling(renderer: Any) {
    try {
        val scalingType = Class.forName("livekit.org.webrtc.RendererCommon\$ScalingType")
        val fit = scalingType.enumConstants?.firstOrNull { it.toString() == "SCALE_ASPECT_FIT" } ?: return
        renderer.javaClass.getMethod("setScalingType", scalingType).invoke(renderer, fit)
    } catch (_: Throwable) {
    }
}
