package com.egerony.app.core.i18n

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Lang(val code: String, val label: String) {
    SO("so", "Soomaali"), EN("en", "English"), AR("ar", "\u0627\u0644\u0639\u0631\u0628\u064A\u0629");

    companion object { fun from(code: String?): Lang = entries.firstOrNull { it.code == code } ?: SO }
}

/**
 * The app language (Somali by default, English, Arabic) and the player's country (ISO-2).
 * Both are Compose state, so the screens repaint at once when they change. Saved on the phone and synced to the profile
 * (set_my_locale). [dirty] = changed on this phone and not yet sent to the server.
 */
object LangState {
    private var prefs: SharedPreferences? = null

    var lang: Lang by mutableStateOf(Lang.SO)
        private set
    var country: String? by mutableStateOf(null)
        private set
    var dirty: Boolean = false
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("koobkit_locale", Context.MODE_PRIVATE)
        prefs = p
        lang = Lang.from(p.getString("lang", null))
        country = p.getString("country", null)
        dirty = p.getBoolean("dirty", false)
    }

    fun changeLang(l: Lang) { lang = l; dirty = true; save() }
    fun changeCountry(iso2: String?) { country = iso2; dirty = true; save() }
    fun markSynced() { dirty = false; save() }

    /** Values that come from the server (only used when nothing is waiting to be sent). */
    fun adopt(serverLang: String?, serverCountry: String?) {
        if (dirty) return
        if (serverLang != null) lang = Lang.from(serverLang)
        if (serverCountry != null) country = serverCountry
        save(keepDirty = false)
    }

    private fun save(keepDirty: Boolean = true) {
        prefs?.edit()?.putString("lang", lang.code)?.putString("country", country)?.putBoolean("dirty", if (keepDirty) dirty else false)?.apply()
    }
}

private val EN_ALL: Map<String, String> by lazy { EN_TEXT + EN_MORE }
private val AR_ALL: Map<String, String> by lazy { AR_TEXT + AR_MORE }
private val NUMBER = Regex("\\d+")

fun translate(s: String, lang: Lang): String {
    if (s.isEmpty()) return s
    val m = when (lang) { Lang.SO -> SO_TEXT; Lang.EN -> EN_ALL; Lang.AR -> AR_ALL }
    m[s]?.let { return it }
    if (s.any { it.isDigit() }) {
        // "3/4 Players" -> template "#/# Players" (numbers are kept)
        val nums = ArrayList<String>()
        val tpl = NUMBER.replace(s) { nums.add(it.value); "#" }
        val t = m[tpl] ?: return s
        val sb = StringBuilder()
        var i = 0
        for (c in t) { if (c == '#' && i < nums.size) sb.append(nums[i++]) else sb.append(c) }
        return sb.toString()
    }
    return s
}

/** Translates a screen text (the text written in the code is the Somali / source text). Unknown texts stay as they are. */
@Composable
fun String.t(): String = translate(this, LangState.lang)

/** Same, for a text that has all three versions written next to it. */
@Composable
fun tr(so: String, en: String, ar: String): String = when (LangState.lang) { Lang.SO -> so; Lang.EN -> en; Lang.AR -> ar }
