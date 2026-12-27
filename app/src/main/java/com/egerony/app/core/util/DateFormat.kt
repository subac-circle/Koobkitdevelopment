package com.egerony.app.core.util

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

/** ISO timestamp from Postgres -> local "12 Oct, 15:00". Returns a fallback when null/invalid. */
fun formatDateTime(iso: String?, fallback: String = "Waqtiga lama cayimin"): String {
    if (iso.isNullOrBlank()) return fallback
    return try {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(dateTimeFmt)
    } catch (e: Exception) {
        fallback
    }
}

fun formatTime(iso: String?, fallback: String = "--:--"): String {
    if (iso.isNullOrBlank()) return fallback
    return try {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(timeFmt)
    } catch (e: Exception) {
        fallback
    }
}

/** ISO timestamp -> short Somali "time ago": "Hadda", "5 daq kahor", "2 saac kahor", "Shalay", "12 Oct". */
fun timeAgoSo(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return try {
        val then = OffsetDateTime.parse(iso)
        val mins = java.time.Duration.between(then, OffsetDateTime.now()).toMinutes()
        when {
            mins < 1 -> "Hadda"
            mins < 60 -> "$mins daq kahor"
            mins < 60 * 24 -> "${mins / 60} saac kahor"
            mins < 60 * 48 -> "Shalay"
            else -> then.atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        }
    } catch (e: Exception) {
        ""
    }
}

/** 392 -> "6 daq 32 ilbi", 3725 -> "1 saac 2 daq", 45 -> "45 ilbi"; null -> "-". */
fun formatDurationSo(seconds: Int?): String {
    if (seconds == null) return "-"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val sec = seconds % 60
    return when {
        h > 0 -> "$h saac $m daq"
        m > 0 -> "$m daq $sec ilbi"
        else -> "$sec ilbi"
    }
}

/** Epoch millis -> local "3 Dec, 10:21" (used for "last updated" hints). */
fun formatEpochMs(ms: Long): String =
    java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dateTimeFmt)
