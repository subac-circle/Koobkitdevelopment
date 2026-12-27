package com.egerony.app.core.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { LIGHT, DARK }

/**
 * Light / dark mode chosen by the user (Menu > Settings). Default = DARK (black + gold design).
 * [mode] is Compose state: every colour in Color.kt reads it, so the whole app repaints when it changes.
 * The choice is saved on the phone (SharedPreferences "koobkit_theme").
 */
object ThemeState {
    private const val PREFS = "koobkit_theme"
    /** New key in 1.8.0: everybody starts on the new black + gold DARK design once; the choice is kept after that. */
    private const val KEY = "mode_v2"

    private var prefs: SharedPreferences? = null

    var mode: ThemeMode by mutableStateOf(ThemeMode.DARK)
        private set

    val isDark: Boolean get() = mode == ThemeMode.DARK

    /** Call once from Application.onCreate (before any screen is drawn). */
    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        mode = if (p.getString(KEY, null) == ThemeMode.LIGHT.name) ThemeMode.LIGHT else ThemeMode.DARK
    }

    fun set(newMode: ThemeMode) {
        mode = newMode
        prefs?.edit()?.putString(KEY, newMode.name)?.apply()
    }
}
