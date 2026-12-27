package com.egerony.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.ThemeState
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.egerony.app.core.nav.KoobkitApp
import com.egerony.app.core.theme.KoobkitTheme
import com.egerony.app.feature.auth.AuthViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels { AuthViewModel.Factory }

    /** Set when the user taps a push notification (route comes from the FCM data payload). */
    private val pendingRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBars(ThemeState.isDark)
        window.setBackgroundDrawable(ColorDrawable(EgBackground.toArgb()))
        // On rotation the same intent is redelivered, so only handle a fresh launch.
        if (savedInstanceState == null) {
            authViewModel.handleDeepLink(intent)
            // Same for the push route: after a rotation the old intent comes back and would throw the
            // viewer out of the live screen into Alerts.
            pendingRoute.value = routeOf(intent)
        }
        setContent {
            val dark = ThemeState.isDark
            // dark mode: light icons in the status / navigation bar; light mode: dark icons
            DisposableEffect(dark) {
                applySystemBars(dark)
                window.setBackgroundDrawable(ColorDrawable(EgBackground.toArgb()))
                onDispose { }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    (if (com.egerony.app.core.i18n.LangState.lang == com.egerony.app.core.i18n.Lang.AR)
                        androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr)
            ) {
            KoobkitTheme {
                KoobkitApp(authViewModel = authViewModel, pendingRoute = pendingRoute)
                com.egerony.app.core.ui.CrashDialog()
            }
            }
        }
    }

    private fun applySystemBars(dark: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
    }

    override fun onStart() {
        super.onStart()
        // a call may be ringing even if its push message was late
        (application as KoobkitApplication).container.callManager.checkPending()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        authViewModel.handleDeepLink(intent)
        pendingRoute.value = routeOf(intent)
    }

    /** Push taps carry a "route" extra; a shared invite link egerony://t/CODE becomes "invite/CODE". */
    private fun routeOf(intent: Intent?): String? {
        val data = intent?.data
        if (data != null && data.scheme == "egerony" && data.host == "t") {
            val code = data.pathSegments.firstOrNull().orEmpty()
            if (Regex("^[A-Za-z0-9]{8}$").matches(code)) return "invite/" + code.uppercase()
        }
        return intent?.getStringExtra("route")
    }
}
