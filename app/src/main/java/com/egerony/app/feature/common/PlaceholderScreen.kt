package com.egerony.app.feature.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary

/** Titles of Menu entries that are not built yet. Key = route argument. */
val soonTitles: Map<String, String> = mapOf(
    "standings" to "Standings",
    "settings" to "Settings"
)

@Composable
fun PlaceholderScreen(titleKey: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val title = soonTitles[titleKey] ?: "Koobkit"
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = EgTextPrimary
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = EgTextPrimary
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Dhawaan",
                style = MaterialTheme.typography.headlineMedium,
                color = EgTextPrimary
            )
            Text(
                text = "Qaybtan waa la dhisayaa sub-phase-yada xiga.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
