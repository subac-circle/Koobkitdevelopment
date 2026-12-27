package com.egerony.app.feature.live

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.ui.LiveChip
import com.egerony.app.data.live.Link
import com.egerony.app.data.live.RemoteVideo
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import kotlinx.coroutines.delay

/**
 * Watching the players' shared screens (referee and viewers).
 * Portrait = stacked top/bottom, Landscape = side by side, Fullscreen = one video.
 * Tap the screen to show/hide controls; they hide by themselves after 5 seconds.
 */
@Composable
fun WatchContent(
    room: Room?,
    videos: List<RemoteVideo>,
    connecting: Boolean,
    error: String?,
    link: Link,
    notice: String?,
    reconnecting: Boolean,
    onRetry: () -> Unit,
    onClearNotice: () -> Unit,
    isReferee: Boolean,
    micOn: Boolean,
    onMicToggle: () -> Unit,
    /** Hearing the room (game sound + referee)? false = I muted it. */
    listening: Boolean,
    onListenToggle: () -> Unit,
    onBack: () -> Unit,
    onFinish: (() -> Unit)?,
    /** Physical sport: the source is the field camera, not a player's screen. */
    physical: Boolean = false,
    /** The referee / admin microphone is open. */
    refereeSpeaking: Boolean = false,
    /** A screen is on but no game sound arrives. */
    soundMissing: Boolean = false,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var fullscreen by rememberSaveable { mutableStateOf<Int?>(null) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    // The orientation the viewer forced with the rotate button (survives the screen re-creation).
    var forcedOrientation by rememberSaveable { mutableIntStateOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }

    // Keep the screen awake while watching.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Rotate button: works even when the phone's auto-rotate is off. Released only when leaving this screen
    // (the activity is no longer recreated on rotation, see configChanges in the manifest).
    LaunchedEffect(forcedOrientation) {
        if (activity?.requestedOrientation != forcedOrientation) {
            activity?.requestedOrientation = forcedOrientation
        }
    }
    DisposableEffect(Unit) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    // Full-screen feel: hide the system bars in landscape or when one video fills the screen.
    val immersive = landscape || fullscreen != null
    DisposableEffect(immersive, activity) {
        val window = activity?.window
        if (window != null && immersive) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
        } else {
            onDispose { }
        }
    }

    // "X wuu ka baxay" style messages disappear after 8 seconds.
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(8_000)
            onClearNotice()
        }
    }

    LaunchedEffect(controlsVisible, interaction) {
        if (controlsVisible) {
            delay(5_000)
            controlsVisible = false
        }
    }

    // The video views are "movable": turning the phone moves them between the Row and the Column layouts
    // instead of destroying and re-creating them (that made the picture reload on every rotation).
    val videoIds = videos.map { it.id }
    val cells = remember(room, videoIds) {
        videos.map { v ->
            movableContentOf<Modifier> { m -> if (room != null) VideoCell(room, v, m) }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
                interaction++
            }
    ) {
        val full = fullscreen
        when {
            room == null || videos.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = when {
                            reconnecting || link == Link.RECONNECTING -> "Xiriirka way go'ay, dib baa loo xirayaa..."
                            error != null -> error
                            connecting || room == null -> "Waa la xiriirayaa..."
                            physical -> "Kaamaraddu weli ma bilaabanin. Sug..."
                            else -> "Ciyaartoygu weli ma wadaagin shaashadda. Sug..."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    if (error != null && !reconnecting) {
                        TextButton(onClick = { onRetry() }) { Text("Dib u xir", color = EgGreen) }
                    }
                }
            }
            full != null && full in videos.indices -> {
                key(videos[full].id) {
                    cells[full](Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout))
                }
            }
            landscape -> Row(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
                videos.indices.forEach { i ->
                    key(videos[i].id) { cells[i](Modifier.weight(1f).fillMaxHeight()) }
                }
            }
            else -> Column(modifier = Modifier.fillMaxSize()) {
                videos.indices.forEach { i ->
                    key(videos[i].id) { cells[i](Modifier.weight(1f).fillMaxWidth()) }
                }
            }
        }

        // ---- top controls ----
        AnimatedVisibility(visible = controlsVisible, modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                LiveChip()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        forcedOrientation = if (landscape) {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        } else {
                            // sensor landscape: both landscape directions work (phone turned either way)
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                        interaction++
                    }) {
                        Text(if (landscape) "\u27F3 Portrait" else "\u27F3 Landscape", color = Color.White)
                    }
                    if (fullscreen != null) {
                        TextButton(onClick = { fullscreen = null; interaction++ }) {
                            Text("Labada video", color = EgGreen)
                        }
                    } else {
                        videos.forEachIndexed { i, v ->
                            TextButton(onClick = { fullscreen = i; interaction++ }) {
                                Text("\u26F6 ${v.name}", color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // ---- status banner: lost connection / a player left or stopped sharing ----
        val banner = when {
            link == Link.RECONNECTING -> "Xiriirka way go'ay, dib baa loo xirayaa..."
            reconnecting -> "Dib baa loo xirayaa..."
            else -> notice
        }
        if (banner != null) {
            Text(
                text = banner,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .background(EgLiveRed.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // ---- sound on / off for me (everyone who watches) ----
        Text(
            text = if (listening) "\uD83D\uDD0A Codka" else "\uD83D\uDD07 Codka OFF",
            color = if (listening) EgGreen else Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                .clickable { onListenToggle(); interaction++ }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )

        // ---- hints: who is speaking, and a silent screen ----
        Column(
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp, start = 12.dp, end = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (refereeSpeaking && listening) {
                Text(
                    text = "\uD83C\uDF99 Referee/Admin wuu hadlayaa",
                    color = Color.White,
                    modifier = Modifier
                        .background(EgGreen.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            if (soundMissing && listening) {
                Text(
                    text = "\uD83D\uDD07 Codka weli ma imanayo (ciyaarta ayaa laga yaabaa inay mamnuucdo)",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // ---- bottom controls (referee) ----
        if (isReferee) {
            AnimatedVisibility(visible = controlsVisible, modifier = Modifier.align(Alignment.BottomCenter)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onMicToggle(); interaction++ }) {
                        Text(
                            text = if (micOn) "\uD83C\uDF99 Mic ON" else "\uD83D\uDD07 Mic OFF",
                            color = if (micOn) EgGreen else Color.White
                        )
                    }
                    if (onFinish != null) {
                        TextButton(onClick = onFinish) {
                            Text("Jooji & dhig natiijada", color = EgLiveRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoCell(room: Room, video: RemoteVideo, modifier: Modifier) {
    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                TextureViewRenderer(ctx).also { renderer ->
                    room.initVideoRenderer(renderer)
                    setFitScaling(renderer)
                    video.track.addRenderer(renderer)
                }
            },
            onRelease = { renderer -> video.track.removeRenderer(renderer) },
            modifier = Modifier.fillMaxSize()
        )
        Text(
            text = video.name,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/**
 * Show the WHOLE picture (letterbox) instead of cropping its edges. Done by reflection on purpose: if this
 * LiveKit version names the setting differently nothing breaks, the default scaling is kept.
 */
private fun setFitScaling(renderer: Any) {
    try {
        val scalingType = Class.forName("livekit.org.webrtc.RendererCommon\$ScalingType")
        val fit = scalingType.enumConstants?.firstOrNull { it.toString() == "SCALE_ASPECT_FIT" } ?: return
        renderer.javaClass.getMethod("setScalingType", scalingType).invoke(renderer, fit)
    } catch (_: Throwable) {
        // keep the default scaling
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
