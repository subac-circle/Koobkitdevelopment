package com.egerony.app.data.chat

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

/** Records a voice note as small mono AAC (.m4a, about 4 KB per second). */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    /** Returns false when the microphone could not be started (busy, no permission...). */
    fun start(): Boolean {
        cancel()
        val target = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(32_000)
            r.setAudioSamplingRate(22_050)
            r.setAudioChannels(1)
            r.setOutputFile(target.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = target
            startedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            try {
                r.release()
            } catch (_: Exception) {
            }
            target.delete()
            false
        }
    }

    /** Stops and returns the file with its length in milliseconds, or null if it failed. */
    fun stop(): Pair<File, Long>? {
        val r = recorder ?: return null
        val f = file ?: return null
        recorder = null
        file = null
        val ms = SystemClock.elapsedRealtime() - startedAt
        return try {
            r.stop()
            r.release()
            f to ms
        } catch (e: Exception) {
            try {
                r.release()
            } catch (_: Exception) {
            }
            f.delete()
            null
        }
    }

    fun cancel() {
        val r = recorder
        val f = file
        recorder = null
        file = null
        if (r != null) {
            try {
                r.stop()
            } catch (_: Exception) {
            }
            try {
                r.release()
            } catch (_: Exception) {
            }
        }
        f?.delete()
    }
}
