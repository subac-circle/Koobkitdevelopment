package com.egerony.app.data.live

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.egerony.app.push.CallNotifications

/**
 * Foreground service while the camera person films a physical-sport match, so the camera (and microphone)
 * keep working if the screen turns off or the app is left for a moment. Started / stopped by LiveController.
 */
class LiveCameraService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mic = intent?.getBooleanExtra(EXTRA_MIC, false) == true
        val notification = CallNotifications.liveCamera(this)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                if (mic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(CallNotifications.ID_LIVE_CAMERA, notification, type)
            } else {
                startForeground(CallNotifications.ID_LIVE_CAMERA, notification)
            }
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_MIC = "mic"
    }
}
