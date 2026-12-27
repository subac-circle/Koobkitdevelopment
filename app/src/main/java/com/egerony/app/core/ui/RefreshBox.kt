package com.egerony.app.core.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pull down to refresh + a soft spring "bounce" when you scroll past the end of the list.
 * [onRefresh] only starts the reload; the spinner is shown for a short moment (the screens reload in the background).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    content: @Composable BoxScope.() -> Unit
) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            onRefresh()
            scope.launch {
                delay(900)
                refreshing = false
            }
        },
        modifier = modifier
    ) {
        BounceEnd(content)
    }
}

/** Past the END of the list the content follows the finger a little, then springs back. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BounceEnd(content: @Composable BoxScope.() -> Unit) {
    var offsetY by remember { mutableFloatStateOf(0f) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // scrolling back while bounced: first give the stretch back
                if (offsetY < 0f && available.y > 0f) {
                    val give = minOf(available.y, -offsetY)
                    offsetY += give
                    return Offset(0f, give)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f) {
                    offsetY = (offsetY + available.y * 0.5f).coerceAtLeast(-MAX_BOUNCE_PX)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (offsetY != 0f) {
                    animate(
                        initialValue = offsetY,
                        targetValue = 0f,
                        // quick at first, then slowing down smoothly (no wobble)
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 170f)
                    ) { value, _ -> offsetY = value }
                }
                return Velocity.Zero
            }
        }
    }
    // the system's own stretch / glow is switched off so the two effects do not fight
    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(connection)
                .graphicsLayer { translationY = offsetY },
            content = content
        )
    }
}

private const val MAX_BOUNCE_PX = 260f
