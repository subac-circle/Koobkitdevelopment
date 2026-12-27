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
    background = Color(0xFFFAF7EF),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFF1EBDA),
    outline = Color(0xFFE2D6B0),
    textPrimary = Color(0xFF14110A),
    textMuted = Color(0xFF6B6350),
    green = Color(0xFFF5B800),       // PRIMARY = gold (old name kept so every screen follows)
    greenDark = Color(0xFFB07F00),   // deep gold / amber
    onGreen = Color(0xFF121212),     // text on gold = near-black
    accent = Color(0xFFE59B00),
    gold = Color(0xFFB07F00)
)

private val DarkPalette = EgPalette(
    background = Color(0xFF0A0A0A),
    surface = Color(0xFF151515),
    surfaceHigh = Color(0xFF1E1E1E),
    outline = Color(0xFF3A3220),     // thin warm gold-grey border
    textPrimary = Color(0xFFF7F5EE),
    textMuted = Color(0xFF9E9A8E),
    green = Color(0xFFFFC91A),       // PRIMARY = gold
    greenDark = Color(0xFFB8860B),   // subdued gold / amber
    onGreen = Color(0xFF121212),
    accent = Color(0xFFFFB300),
    gold = Color(0xFFFFD54F)
)

private val palette: EgPalette get() = if (ThemeState.isDark) DarkPalette else LightPalette

val EgAccent: Color get() = palette.accent            // orange: "More...", chevrons, highlights
val EgCoral = Color(0xFFE65747)                       // softer coral red
val EgTeal: Color get() = palette.greenDark           // deep green: gradients, secondary
val EgTealDark = Color(0xFF3A2A05)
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
val EgSuccess = Color(0xFF22C55E)
val EgInfoBlue = Color(0xFF3B82F6)
/** Gold glow / border helpers for the black + gold look. */
val EgGoldBorder: Color get() = EgGreen.copy(alpha = 0.55f)
val EgGoldSoft: Color get() = EgGreen.copy(alpha = 0.14f)
