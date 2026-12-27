package com.egerony.app.core.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.egerony.app.BuildConfig
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File

/** An error in a long-running app scope is written to the error log instead of closing the app. */
val appExceptionHandler = CoroutineExceptionHandler { _, t -> ErrorLog.record(t) }

/** Keeps the last crash on the phone so it can be shown and copied on the next start. */
object CrashReporter {
    private const val FILE = "last_crash.txt"
    private const val PREFS = "koobkit_crash"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // A dropped connection inside the Realtime websocket (library thread) is NOT an app bug:
            // the socket is simply gone (weak signal, data switch, sleep). Do not close the app; Realtime and our
            // listen loops reconnect by themselves.
            if (thread.name != "main" && isNetworkDrop(error)) {
                try {
                    ErrorLog.record(error)
                } catch (_: Throwable) {
                }
                return@setDefaultUncaughtExceptionHandler
            }
            try {
                File(app.filesDir, FILE).writeText(header() + "Thread: " + thread.name + "\n" + error.stackTraceToString().take(8000))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** True when [error] (or its cause chain) is only a network failure: reset / abort / timeout / DNS / TLS. */
    internal fun isNetworkDrop(error: Throwable): Boolean {
        var t: Throwable? = error
        var depth = 0
        while (t != null && depth < 8) {
            if (t is java.io.IOException || t is java.net.SocketException || t is java.net.UnknownHostException ||
                t is javax.net.ssl.SSLException
            ) return true
            t = t.cause
            depth++
        }
        return false
    }

    private fun header(): String =
        "Koobkit " + BuildConfig.VERSION_NAME + " | Android " + Build.VERSION.RELEASE + " | " +
            Build.MANUFACTURER + " " + Build.MODEL + "\n"

    /** The report of the last crash, or null. Native crashes and freezes are read from Android (11+). */
    fun pending(context: Context): String? {
        return try {
            val file = File(context.filesDir, FILE)
            if (file.exists()) file.readText() else systemExit(context)
        } catch (_: Exception) {
            null
        }
    }

    private fun systemExit(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = context.getSystemService(ActivityManager::class.java) ?: return null
        val last = manager.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
        val bad = last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || last.reason == ApplicationExitInfo.REASON_ANR
        val seen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("seen", 0L)
        if (!bad || last.timestamp <= seen) return null
        val kind = if (last.reason == ApplicationExitInfo.REASON_ANR) "ANR (app-ka wuu istaagay)" else "Native crash"
        return header() + kind + ": " + last.description.orEmpty()
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("seen", System.currentTimeMillis()).apply()
    }
}
