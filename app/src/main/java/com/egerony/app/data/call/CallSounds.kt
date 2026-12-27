package com.egerony.app.data.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/** Plays the ring (looping) and the one-shot call sounds. One sound at a time. */
class CallSounds(private val context: Context) {
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stop() }

    /** [ringtone] true = the phone that is being called (ringtone volume); false = the caller hears the ring-back. */
    fun loopRing(resId: Int, ringtone: Boolean) {
        play(resId, true, if (ringtone) AudioAttributes.USAGE_NOTIFICATION_RINGTONE else AudioAttributes.USAGE_MEDIA)
    }

    fun playOnce(resId: Int) {
        play(resId, false, AudioAttributes.USAGE_MEDIA)
    }

    /** Repeats the sound for at most [maxMs] in total, then stops (the "up to 15 seconds" sounds). */
    fun playWindow(resId: Int, maxMs: Long) {
        play(resId, true, AudioAttributes.USAGE_MEDIA)
        if (player != null) handler.postDelayed(stopRunnable, maxMs)
    }

    private fun play(resId: Int, loop: Boolean, usage: Int) {
        stop()
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val p = MediaPlayer.create(context, resId, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE) ?: return
            p.isLooping = loop
            if (!loop) {
                p.setOnCompletionListener { done ->
                    try {
                        done.release()
                    } catch (_: Exception) {
                    }
                    if (player === done) player = null
                }
            }
            p.start()
            player = p
        } catch (_: Exception) {
            player = null
        }
    }

    fun stop() {
        handler.removeCallbacks(stopRunnable)
        val p = player ?: return
        player = null
        try {
            p.stop()
        } catch (_: Exception) {
        }
        try {
            p.release()
        } catch (_: Exception) {
        }
    }
}
