package com.egerony.app.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun KoobkitTheme(content: @Composable () -> Unit) {
    val scheme = if (ThemeState.isDark) {
        darkColorScheme(
            primary = EgGreen,
            onPrimary = EgOnGreen,
            secondary = EgTeal,
            onSecondary = Color.White,
            tertiary = EgAccent,
            onTertiary = Color.White,
            background = EgBackground,
            onBackground = EgTextPrimary,
            surface = EgSurface,
            onSurface = EgTextPrimary,
            surfaceVariant = EgSurfaceHigh,
            onSurfaceVariant = EgTextMuted,
            outline = EgOutline,
            error = EgLiveRed
        )
    } else {
        lightColorScheme(
            primary = EgGreen,
            onPrimary = EgOnGreen,
            secondary = EgTeal,
            onSecondary = Color.White,
            tertiary = EgAccent,
            onTertiary = Color.White,
            background = EgBackground,
            onBackground = EgTextPrimary,
            surface = EgSurface,
            onSurface = EgTextPrimary,
            surfaceVariant = EgSurfaceHigh,
            onSurfaceVariant = EgTextMuted,
            outline = EgOutline,
            error = EgLiveRed
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = EgTypography,
        content = content
    )
}
