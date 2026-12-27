package com.egerony.app.feature.call

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.egerony.app.KoobkitApplication

private class PendingCall(val convId: String, val video: Boolean, val name: String, val avatar: String?)

/**
 * Returns a function that starts a call to the other person of a private chat. It first asks for the microphone
 * (and the camera for a video call) when they are not allowed yet, then starts the call.
 */
@Composable
fun rememberCallLauncher(): (convId: String, video: Boolean, name: String, avatar: String?) -> Unit {
    val context = LocalContext.current
    val manager = remember(context) { (context.applicationContext as KoobkitApplication).container.callManager }
    var pending by remember { mutableStateOf<PendingCall?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val p = pending
        pending = null
        if (p != null) {
            if (granted.isNotEmpty() && granted.values.all { it }) {
                manager.startOutgoing(p.convId, p.video, p.name, p.avatar)
            } else {
                Toast.makeText(context, "Ogolaanshaha makarafoonka/kamaradda ayaa loo baahan yahay", Toast.LENGTH_LONG).show()
            }
        }
    }
    return remember(manager, ask) {
        { convId, video, name, avatar ->
            val needed = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            else arrayOf(Manifest.permission.RECORD_AUDIO)
            if (needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
                manager.startOutgoing(convId, video, name, avatar)
            } else {
                pending = PendingCall(convId, video, name, avatar)
                ask.launch(needed)
            }
        }
    }
}
