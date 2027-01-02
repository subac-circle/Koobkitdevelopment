package com.egerony.app.core.theme

import androidx.compose.ui.graphics.Color

/**
 * Koobkit palette. Two sets (light = default, dark); the old names (EgBackground, EgSurface, ...) are kept as
 * properties that read the current set, so every screen follows the chosen mode at once.
 */
private class EgPalette(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val green: Color,
    val greenDark: Color,
    val onGreen: Color,
    val accent: Color,
    val gold: Color
)

private val LightPalette = EgPalette(
    background = Color(0xFFF3F7FF),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE3ECFB),
    outline = Color(0xFFC3D4F2),
    textPrimary = Color(0xFF071D42),
    textMuted = Color(0xFF4B5F86),
    green = Color(0xFFFFB900),       // PRIMARY = gold (old name kept so every screen follows)
    greenDark = Color(0xFFB37F00),   // deep gold
    onGreen = Color(0xFF071D42),     // text on gold = dark navy
    accent = Color(0xFF1765D8),
    gold = Color(0xFFB37F00)
)

/** New look (2027): navy 071D42 / 061B50, gold FFB900 (primary), green 00D52D (success / live), blue 1765D8, white text. */
private val DarkPalette = EgPalette(
    background = Color(0xFF071D42),
    surface = Color(0xFF082460),     // 061B50 lifted towards 1765D8
    surfaceHigh = Color(0xFF0E3380),
    outline = Color(0xFF1E4A9E),     // thin blue border
    textPrimary = Color(0xFFFFFFFF),
    textMuted = Color(0xFFA9B8D6),
    green = Color(0xFFFFB900),       // PRIMARY = gold
    greenDark = Color(0xFFB37F00),
    onGreen = Color(0xFF071D42),
    accent = Color(0xFFFFB900),
    gold = Color(0xFFFFD04D)
)

private val palette: EgPalette get() = if (ThemeState.isDark) DarkPalette else LightPalette

val EgAccent: Color get() = palette.accent            // orange: "More...", chevrons, highlights
val EgCoral = Color(0xFFE65747)                       // softer coral red
val EgTeal: Color get() = palette.greenDark           // deep green: gradients, secondary
val EgTealDark = Color(0xFF061B50)
val EgBrown: Color get() = palette.greenDark
val EgGold: Color get() = palette.gold

val EgBackground: Color get() = palette.background
val EgSurface: Color get() = palette.surface
val EgSurfaceHigh: Color get() = palette.surfaceHigh
val EgOutline: Color get() = palette.outline

/** Main (primary) colour: GOLD (name kept from the old green theme). Buttons, selected tabs, switches. */
val EgGreen: Color get() = palette.green
val EgOnGreen: Color get() = palette.onGreen
val EgTextPrimary: Color get() = palette.textPrimary
val EgTextMuted: Color get() = palette.textMuted
val EgLiveRed = Color(0xFFFF3030)

val GameEfootball = Color(0xFF2F5BFF)
val GamePubg = Color(0xFFD99A12)
val GameFcMobile = Color(0xFF1FB755)
val GameSport = Color(0xFFD62D3A)
val GameFreeFire = Color(0xFFFF6A00)
val LiveSportsPurple = Color(0xFF7A3FF2)

/** Green is ONLY for meaningful states: online, success, available (never a brand colour). */
val EgSuccess = Color(0xFF00D52D)
val EgInfoBlue = Color(0xFF1765D8)
/** Gold glow / border helpers for the black + gold look. */
val EgGoldBorder: Color get() = EgGreen.copy(alpha = 0.55f)
val EgGoldSoft: Color get() = EgGreen.copy(alpha = 0.14f)
