package com.egerony.app.data.update

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

/** A newer version that is ready to download. */
class UpdateInfo(val version: String, val notes: String)

sealed interface UpdateResult {
    data object UpToDate : UpdateResult
    class Available(val info: UpdateInfo) : UpdateResult
    data object Failed : UpdateResult
    /** Checked less than a few hours ago: nothing was asked from the internet. */
    data object Skipped : UpdateResult
}

@Serializable
private data class ReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    val draft: Boolean = false
)

/**
 * Asks GitHub (repo koobkit/koobkit-download, the same place the website takes the APK from) which version is the
 * newest and tells the app when it is newer than the installed one. Nothing is installed automatically: the person
 * taps "Soo deji" and the browser downloads the APK.
 */
class UpdateChecker(private val context: Context) {

    companion object {
        const val REPO = "koobkit/koobkit-download"
        const val APK_URL = "https://github.com/$REPO/releases/latest/download/koobkit.apk"
        private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
        private const val EVERY_MS = 6L * 60L * 60L * 1000L

        /** "0.47.0" is newer than "0.46.9"; missing parts count as 0 ("v0.47" == "0.47.0"). */
        fun isNewer(remote: String, current: String): Boolean {
            fun parts(v: String): List<Int> =
                v.trim().removePrefix("v").split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val r = parts(remote)
            val c = parts(current)
            for (i in 0 until maxOf(r.size, c.size)) {
                val a = r.getOrElse(i) { 0 }
                val b = c.getOrElse(i) { 0 }
                if (a != b) return a > b
            }
            return false
        }

        /** The release notes without the SHA-256 line, short enough for a dialog. */
        fun cleanNotes(body: String?): String =
            body.orEmpty().lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("SHA-256", ignoreCase = true) }
                .take(8)
                .joinToString("\n")
                .take(500)
    }

    private val prefs = context.getSharedPreferences("egerony_update", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    /** Not null while the "new version" dialog should be on screen. */
    val available: StateFlow<UpdateInfo?> = _available.asStateFlow()

    fun currentVersion(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }

    /**
     * [force] = the person pressed "Hubi cusboonaysiin": ask now and show the dialog even if this version was dismissed.
     * Otherwise it asks at most every 6 hours and respects "Dambe" for that version.
     */
    suspend fun check(force: Boolean = false): UpdateResult {
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("last_check", 0L) < EVERY_MS) return UpdateResult.Skipped

        val release = try {
            fetchLatest()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return UpdateResult.Failed
        }
        prefs.edit().putLong("last_check", now).apply()

        val remote = release.tagName.removePrefix("v").trim()
        if (release.draft || remote.isEmpty()) return UpdateResult.Failed
        if (!isNewer(remote, currentVersion())) {
            _available.value = null
            return UpdateResult.UpToDate
        }
        val info = UpdateInfo(remote, cleanNotes(release.body))
        if (force || prefs.getString("dismissed", null) != remote) _available.value = info
        return UpdateResult.Available(info)
    }

    /** "Dambe": do not show this version again by itself. */
    fun dismiss() {
        _available.value?.let { prefs.edit().putString("dismissed", it.version).apply() }
        _available.value = null
    }

    /** "Soo deji": close the dialog (it may come back next time if the update is still not installed). */
    fun hide() {
        _available.value = null
    }

    private suspend fun fetchLatest(): ReleaseDto = withContext(Dispatchers.IO) {
        val c = URL(LATEST_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "Koobkit-Android")
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            json.decodeFromString<ReleaseDto>(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }
}
