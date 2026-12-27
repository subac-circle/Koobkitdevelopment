package com.egerony.app.data.local

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Remembers the last good answer of every read, per signed-in user, in the app's private storage.
 * When a read fails (no internet, server down) the saved answer is shown instead, so profile,
 * tournaments, matches, alerts... can still be seen offline. Wiped on sign-out.
 */
class OfflineCache(context: Context, private val userId: () -> String?) {
    private val dir = File(context.filesDir, "offline_cache").apply { mkdirs() }

    @PublishedApi
    internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun fileFor(key: String): File {
        val raw = "${userId() ?: "anon"}|$key"
        val hash = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }

    @PublishedApi
    internal fun putRaw(key: String, text: String) {
        try {
            val target = fileFor(key)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                target.writeText(text)
                tmp.delete()
            }
        } catch (_: Exception) {
            // a full disk must never break the app
        }
    }

    @PublishedApi
    internal fun getRaw(key: String): String? = try {
        fileFor(key).takeIf { it.exists() }?.readText()
    } catch (_: Exception) {
        null
    }

    /** When [key] was last saved from a good answer (epoch millis), or null if there is no saved copy. */
    fun savedAt(key: String): Long? = try {
        fileFor(key).takeIf { it.exists() }?.lastModified()?.takeIf { it > 0L }
    } catch (_: Exception) {
        null
    }

    fun clearAll() {
        try {
            dir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    /** The saved answer of a read, or null. Instant (no network): used to paint a screen before the fresh data arrives. */
    inline fun <reified T> peek(key: String): T? = getRaw(key)?.let { text ->
        try {
            json.decodeFromString<T>(text)
        } catch (_: Exception) {
            null
        }
    }

    /** Saves [value] as the answer of [key] (e.g. after a local change such as "delete for me"). */
    inline fun <reified T> write(key: String, value: T) {
        try {
            putRaw(key, json.encodeToString(value))
        } catch (_: Exception) {
        }
    }

    /** Runs [fetch]; saves its result. If it fails and a saved result exists, returns that instead. */
    suspend inline fun <reified T> read(key: String, crossinline fetch: suspend () -> T): T {
        try {
            val value = fetch()
            try {
                putRaw(key, json.encodeToString(value))
            } catch (_: Exception) {
            }
            return value
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val saved = getRaw(key)?.let { text ->
                try {
                    json.decodeFromString<T>(text)
                } catch (_: Exception) {
                    null
                }
            }
            if (saved != null) return saved
            throw e
        }
    }
}
