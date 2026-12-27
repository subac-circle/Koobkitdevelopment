package com.egerony.app.feature.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.MainTopBar

/** About > Waxa cusub: everything that changed, newest first. Back arrow at the top left. */
@Composable
fun WhatsNewScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Waxa cusub", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(AboutInfo.WHATS_NEW) { index, line ->
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    // each line starts with its version, e.g. "1.0.0: ..."
                    val colon = line.indexOf(':')
                    val version = if (colon in 1..12) line.substring(0, colon) else null
                    val text = if (version != null) line.substring(colon + 1).trim() else line
                    if (version != null) {
                        Text(
                            text = "v$version" + if (index == 0) "  \u2022  cusub" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = EgTextPrimary
                        )
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted,
                        modifier = Modifier.padding(top = if (version != null) 4.dp else 0.dp)
                    )
                }
            }
        }
    }
}
