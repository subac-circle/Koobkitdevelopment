package com.egerony.app.data.call

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.egerony.app.push.CallNotifications

/**
 * Foreground service that keeps the microphone (and the camera in a video call) working while the call
 * runs in the background. CallManager starts it once the call is accepted and stops it when the call ends.
 */
class CallService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val video = intent?.getBooleanExtra(EXTRA_VIDEO, false) == true
        val name = intent?.getStringExtra(EXTRA_NAME).orEmpty()
        val group = intent?.getBooleanExtra(EXTRA_GROUP, false) == true
        val notification = CallNotifications.ongoing(this, name, video, group)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                val camera = checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (video && camera) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                startForeground(CallNotifications.ID_ONGOING, notification, type)
            } else {
                startForeground(CallNotifications.ID_ONGOING, notification)
            }
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_VIDEO = "video"
        const val EXTRA_NAME = "name"
        const val EXTRA_GROUP = "group"
    }
}
