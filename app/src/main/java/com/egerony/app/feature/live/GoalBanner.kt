package com.egerony.app.feature.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgGreen
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Total time the banner needs (the caller clears the text after this). */
const val GOAL_BANNER_TOTAL_MS = 4_800L

/**
 * A goal message that drops from the top like a notification, but only inside Koobkit (never in the notification bar).
 * It stays 3 s, then its sides gather towards the middle, and then it goes back up and disappears.
 */
@Composable
fun GoalBanner(text: String?) {
    var shown by remember { mutableStateOf("") }
    val width = remember { Animatable(1f) }
    val lift = remember { Animatable(-1f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        shown = text
        width.snapTo(1f)
        lift.snapTo(-1f)
        alpha.snapTo(0f)
        coroutineScope {
            launch { lift.animateTo(0f, tween(350)) }
            launch { alpha.animateTo(1f, tween(350)) }
        }
        delay(3_000)
        width.animateTo(0.22f, tween(500))
        coroutineScope {
            launch { lift.animateTo(-1.6f, tween(450)) }
            launch { alpha.animateTo(0f, tween(450)) }
        }
    }
    if (alpha.value <= 0f) return
    Box(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp)) {
        Text(
            text = "\u26BD $shown",
            color = Color.Black,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(width.value)
                .graphicsLayer {
                    translationY = lift.value * (size.height + 96.dp.toPx())
                    this.alpha = alpha.value
                }
                .background(EgGreen, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}
