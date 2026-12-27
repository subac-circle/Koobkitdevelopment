package com.egerony.app.core.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.data.update.UpdateChecker

/**
 * "Version cusub ayaa diyaar ah" dialog. It checks once when the person is signed in (at most every 6 hours);
 * "Hubi cusboonaysiin" in About shows the same dialog.
 */
@Composable
fun UpdatePrompt(checker: UpdateChecker, signedIn: Boolean) {
    val context = LocalContext.current
    val info by checker.available.collectAsStateWithLifecycle()

    LaunchedEffect(signedIn) {
        if (signedIn) checker.check()
    }

    val update = info ?: return
    AlertDialog(
        onDismissRequest = { checker.dismiss() },
        title = { Text("Version cusub ayaa diyaar ah") },
        text = {
            Column {
                Text("Koobkit ${update.version} ayaa diyaar ah. Adiga waxaad haysataa ${checker.currentVersion()}.")
                if (update.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(update.notes, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Soo deji APK-ga, kadibna fur si aad u rakibto (waxaad haysataa xogtaada).",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.APK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    Toast.makeText(context, "Lama furi karo browser-ka.", Toast.LENGTH_SHORT).show()
                }
                checker.hide()
            }) { Text("Soo deji") }
        },
        dismissButton = {
            TextButton(onClick = { checker.dismiss() }) { Text("Dambe") }
        }
    )
}
