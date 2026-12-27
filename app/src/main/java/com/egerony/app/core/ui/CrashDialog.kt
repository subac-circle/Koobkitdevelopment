package com.egerony.app.core.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.AlertDialog
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.egerony.app.core.util.CrashReporter

@Composable
fun CrashDialog() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashReporter.pending(context)) }
    val text = report ?: return
    fun close() {
        CrashReporter.clear(context)
        report = null
    }
    AlertDialog(
        onDismissRequest = { close() },
        title = { Text("App-ku wuu xirmay markii hore") },
        text = { Text("Koobi garee warbixinta oo u dir qofka app-ka dhisaya.") },
        confirmButton = {
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Koobkit crash", text))
                close()
            }) { Text("Koobi garee") }
        },
        dismissButton = { TextButton(onClick = { close() }) { Text("Xir") } }
    )
}
