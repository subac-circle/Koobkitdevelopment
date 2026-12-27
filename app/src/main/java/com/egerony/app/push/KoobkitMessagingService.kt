package com.egerony.app.push

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.egerony.app.KoobkitApplication
import com.egerony.app.MainActivity
import com.egerony.app.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class KoobkitMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        (application as KoobkitApplication).container.pushManager.onNewToken(token)
    }

    /**
     * Called when a message arrives while the app is OPEN. (When the app is closed, Android shows
     * the notification itself using the channel and sound defined in NotificationChannels.)
     */
    @SuppressLint("MissingPermission")
    override fun onMessageReceived(message: RemoteMessage) {
        // Calls are DATA-only messages (no notification block), so this always runs, even when the app is closed.
        val calls = (application as KoobkitApplication).container.callManager
        when (message.data["type"]) {
            "call_invite" -> {
                calls.onInvite(message.data)
                return
            }
            "call_stop" -> {
                calls.onStop(message.data["call_id"])
                return
            }
        }
        val content = message.notification ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val tapIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("route", message.data["route"])
        }
        val id = (message.data["notification_id"] ?: "0").hashCode()
        val pending = PendingIntent.getActivity(
            this, id, tapIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = content.body.orEmpty()
        val notification = NotificationCompat.Builder(this, NotificationChannels.MATCHES)
            .setSmallIcon(R.drawable.ic_trophy)
            .setContentTitle(content.title ?: "koobkit")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(this).notify(id, notification)
    }
}
