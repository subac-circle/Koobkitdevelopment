package com.egerony.app.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.egerony.app.KoobkitApplication

/** Buttons of the call notifications that work without opening the app (Reject, Hang up). */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = (context.applicationContext as KoobkitApplication).container.callManager
        when (intent.action) {
            CallNotifications.ACTION_DECLINE ->
                manager.declineCall(intent.getStringExtra(com.egerony.app.feature.call.CallActivity.EXTRA_CALL_ID))
            CallNotifications.ACTION_HANGUP -> {
                manager.hangup()
                (context.applicationContext as KoobkitApplication).container.groupCallManager.leave()
            }
        }
    }
}
