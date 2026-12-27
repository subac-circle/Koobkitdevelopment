package com.egerony.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted

/** Thin strip shown while the phone is offline. */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    Text(
        text = "Internet ma jiro \u2022 xogta la kaydiyay ayaa la muujinayaa",
        style = MaterialTheme.typography.bodySmall,
        color = EgTextMuted,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(EgSurfaceHigh)
            .padding(vertical = 6.dp, horizontal = 12.dp)
    )
}
