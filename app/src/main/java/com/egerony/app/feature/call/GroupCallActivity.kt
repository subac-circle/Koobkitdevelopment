package com.egerony.app.feature.call

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.KoobkitTheme

/** The group call screen. Closing it (back) does not leave the call; "Ka bax" does. */
class GroupCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val manager = (application as KoobkitApplication).container.groupCallManager
        setContent {
            KoobkitTheme {
                GroupCallScreen(manager = manager, onClose = { finish() })
            }
        }
    }
}
