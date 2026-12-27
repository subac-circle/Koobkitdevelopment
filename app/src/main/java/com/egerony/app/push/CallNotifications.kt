package com.egerony.app.push

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.egerony.app.R
import com.egerony.app.feature.call.CallActivity

/** Notifications of a call: the incoming ring (full-screen on a locked phone) and the ongoing-call bar. */
object CallNotifications {
    const val CHANNEL_RING = "egerony_call_v1"
    const val CHANNEL_ONGOING = "egerony_call_ongoing_v1"
    const val ID_INCOMING = 4201
    const val ID_ONGOING = 4202
    const val ID_LIVE_CAMERA = 4203
    const val ACTION_DECLINE = "com.egerony.app.CALL_DECLINE"
    const val ACTION_HANGUP = "com.egerony.app.CALL_HANGUP"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val sound = Uri.parse("android.resource://${context.packageName}/${R.raw.call_ring}")
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val ring = NotificationChannel(CHANNEL_RING, "Wicitaannada (ring)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Marka qof ku soo wado voice / video call"
            setSound(sound, attributes)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 700, 500, 700, 500)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(ring)
        val ongoing = NotificationChannel(CHANNEL_ONGOING, "Wicitaan socda", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Muujinaya wicitaanka hadda socda"
        }
        manager.createNotificationChannel(ongoing)
    }

    private fun openCall(
        context: Context,
        answer: Boolean,
        callId: String? = null,
        name: String = "",
        avatar: String? = null,
        video: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (answer) intent.putExtra(CallActivity.EXTRA_ANSWER, true)
        // the call travels with the intent: if Android closed the app's process, the screen can still be rebuilt
        if (callId != null) {
            intent.putExtra(CallActivity.EXTRA_CALL_ID, callId)
                .putExtra(CallActivity.EXTRA_NAME, name)
                .putExtra(CallActivity.EXTRA_AVATAR, avatar)
                .putExtra(CallActivity.EXTRA_VIDEO, video)
        }
        return PendingIntent.getActivity(
            context, if (answer) 2 else 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun receiver(context: Context, action: String, code: Int, callId: String? = null): PendingIntent =
        PendingIntent.getBroadcast(
            context, code,
            Intent(context, CallActionReceiver::class.java).setAction(action)
                .putExtra(CallActivity.EXTRA_CALL_ID, callId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Rings with the channel sound, repeating until answered / declined / cancelled (FLAG_INSISTENT), and opens full-screen when the phone is locked. */
    @SuppressLint("MissingPermission")
    fun showIncoming(context: Context, callId: String, name: String, avatar: String?, video: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val open = openCall(context, false, callId, name, avatar, video)
        val notification = NotificationCompat.Builder(context, CHANNEL_RING)
            .setSmallIcon(R.drawable.ic_chat_call)
            .setContentTitle(name)
            .setContentText(if (video) "Incoming video call…" else "Incoming voice call…")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(60_000)
            .setFullScreenIntent(open, true)
            .setContentIntent(open)
            .addAction(0, "Reject", receiver(context, ACTION_DECLINE, 3, callId))
            .addAction(0, "Accept", openCall(context, true, callId, name, avatar, video))
            .build()
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        NotificationManagerCompat.from(context).notify(ID_INCOMING, notification)
    }

    fun cancelIncoming(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_INCOMING)
    }

    /** Shown while the phone camera is live in a physical-sport match. */
    fun liveCamera(context: Context): Notification {
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 5, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_live)
            .setContentTitle("Kaamaradda ciyaarta waa live")
            .setContentText("Daawadayaashu way ku arkayaan. Taabo si aad ugu noqoto app-ka.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(open)
            .build()
    }

    private fun openGroupCall(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 6,
            Intent(context, com.egerony.app.feature.call.GroupCallActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun ongoing(context: Context, name: String, video: Boolean, group: Boolean = false): Notification =
        NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_chat_call)
            .setContentTitle(name.ifBlank { "Koobkit" })
            .setContentText(if (group) "Wicitaan kooxeed socda" else if (video) "Video call socda" else "Voice call socda")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(if (group) openGroupCall(context) else openCall(context, false))
            .addAction(0, if (group) "Ka bax" else "Hang up", receiver(context, ACTION_HANGUP, 4))
            .build()
}
