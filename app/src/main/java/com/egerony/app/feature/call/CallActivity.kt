package com.egerony.app.feature.call

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.KoobkitTheme

/**
 * The call screen (incoming and outgoing). Own activity so a ringing call can open over the lock screen.
 * It only draws what CallManager says; closing it does not end the call.
 */
class CallActivity : ComponentActivity() {

    private val autoAccept = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        autoAccept.value = intent?.getBooleanExtra(EXTRA_ANSWER, false) == true
        val manager = (application as KoobkitApplication).container.callManager
        restoreFrom(intent)
        setContent {
            KoobkitTheme {
                CallScreen(
                    manager = manager,
                    autoAccept = autoAccept.value,
                    onAutoAcceptDone = { autoAccept.value = false },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        restoreFrom(intent)
        if (intent.getBooleanExtra(EXTRA_ANSWER, false)) autoAccept.value = true
    }

    /**
     * Opened from the ringing notification after Android had closed the app's process: the call state is gone,
     * so it is rebuilt from what the notification carries (the server is asked right after if it still rings).
     */
    private fun restoreFrom(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_CALL_ID) ?: return
        (application as KoobkitApplication).container.callManager.restoreIncoming(
            id,
            intent.getBooleanExtra(EXTRA_VIDEO, false),
            intent.getStringExtra(EXTRA_NAME).orEmpty(),
            intent.getStringExtra(EXTRA_AVATAR)
        )
    }

    companion object {
        const val EXTRA_ANSWER = "answer"
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_NAME = "name"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_AVATAR = "avatar"
    }
}
