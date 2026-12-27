package com.egerony.app.core.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.util.formatEpochMs

/** True while the phone has no internet. */
@Composable
fun rememberOffline(): Boolean {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as KoobkitApplication).container }
    val online by container.connectivity.isOnline.collectAsStateWithLifecycle()
    return !online
}

/**
 * "Cusboonaysiintii u dambeysay: 3 Dec, 10:21" for the saved list [key] (an OfflineCache key).
 * Put it in an item only when [rememberOffline] is true (an empty item would still add list spacing).
 */
@Composable
fun LastUpdatedHint(key: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as KoobkitApplication).container }
    val at = container.offlineCache.savedAt(key) ?: return
    Text(
        text = "Cusboonaysiintii u dambeysay: ${formatEpochMs(at)}",
        style = MaterialTheme.typography.bodySmall,
        color = EgTextMuted,
        modifier = modifier.fillMaxWidth()
    )
}
