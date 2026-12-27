package com.egerony.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import com.egerony.app.R

object NotificationChannels {
    /** Must match the channel_id sent by the send-push Edge Function. */
    const val MATCHES = "egerony_matches_v1"

    /**
     * Android fixes a channel's sound when it is first created, so a new sound needs a new id
     * (v2, v3...). The sound is res/raw/app_notification_sound.wav.
     */
    fun create(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val sound = Uri.parse("android.resource://${context.packageName}/${R.raw.app_notification_sound}")
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(
            MATCHES,
            "Match alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Ciyaaraha, jadwalka iyo natiijooyinka"
            setSound(sound, attributes)
            enableVibration(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
