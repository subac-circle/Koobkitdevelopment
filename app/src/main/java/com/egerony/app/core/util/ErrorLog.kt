package com.egerony.app.core.util

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The technical side of an error (class + message) is NOT shown on screens any more: people only see a clear
 * sentence. The last few technical errors are kept here so that About > "Faahfaahinta farsamada" can show and copy
 * them when a problem has to be reported.
 */
object ErrorLog {
    private const val MAX = 20
    private val items = ArrayDeque<String>()

    @Synchronized
    fun record(t: Throwable) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = time + "  " + code(t) + "  " + t.javaClass.simpleName + ": " + (t.message ?: "").replace('\n', ' ').take(300)
        items.addFirst(line)
        while (items.size > MAX) items.removeLast()
        Log.w("Koobkit", line)
    }

    /** Short stable code (K-XXXX) of an error kind: the same class + message always gives the same code, so a report can be matched. */
    fun code(t: Throwable): String {
        val key = t.javaClass.simpleName + ":" + (t.message ?: "").replace(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F-]{27}"), "").take(80)
        return "K-" + (key.hashCode() and 0xFFFF).toString(16).uppercase().padStart(4, '0')
    }

    @Synchronized
    fun text(): String = items.joinToString("\n")

    @Synchronized
    fun clear() = items.clear()
}
