package com.egerony.app.feature.splash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import com.egerony.app.core.theme.EgBackground

/**
 * No intro video any more (removed in 0.18.0). This is only a blank gate shown for the
 * instant it takes to learn the sign-in state; it then calls [onFinished] immediately.
 */
@Composable
fun SplashScreen(isReady: Boolean, onFinished: () -> Unit) {
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(isReady) {
        if (isReady) currentOnFinished()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EgBackground)
    )
}
