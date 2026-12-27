package com.egerony.app.feature.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.MainTopBar

/** Menu > Settings > Privacy Policy. The text lives in [PrivacyText]. */
@Composable
fun PrivacyScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Privacy Policy", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("La cusboonaysiiyay: ${PrivacyText.UPDATED}", color = EgTextMuted, style = MaterialTheme.typography.bodySmall)
            Text(PrivacyText.INTRO, color = EgTextPrimary, style = MaterialTheme.typography.bodyMedium)
            PrivacyText.SECTIONS.forEach { (title, items) ->
                Text(title, color = EgGreen, style = MaterialTheme.typography.titleMedium)
                items.forEach { Text("\u2022 $it", color = EgTextPrimary, style = MaterialTheme.typography.bodyMedium) }
            }
            Text("", modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}
