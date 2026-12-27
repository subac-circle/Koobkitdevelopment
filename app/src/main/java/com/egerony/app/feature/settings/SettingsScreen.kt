package com.egerony.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.data.follow.Follow
import com.egerony.app.feature.follow.FollowsViewModel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.theme.ThemeMode
import com.egerony.app.core.theme.ThemeState
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.SectionTitle

/** Settings. For now: which notifications the user wants (more settings arrive in Phase 9). */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit = {},
    onAccountDeleted: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
    followsViewModel: FollowsViewModel = viewModel(factory = FollowsViewModel.Factory)
) {
    val follows by followsViewModel.items.collectAsStateWithLifecycle()
    val followError by followsViewModel.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { followsViewModel.refresh() }
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Settings", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SectionTitle("Muuqaalka (Theme)") }
            item {
                Text(
                    text = "Dooro Light mode ama Dark mode. Doorashadaada waa la xasuustaa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
            item {
                PillTabs(
                    items = listOf("\u2600\uFE0F Light mode", "\uD83C\uDF19 Dark mode"),
                    selected = if (ThemeState.isDark) 1 else 0,
                    onSelect = { i -> ThemeState.set(if (i == 1) ThemeMode.DARK else ThemeMode.LIGHT) }
                )
            }

            item { SectionTitle("Luqadda iyo Wadanka") }
            item { com.egerony.app.core.i18n.LocaleSettings(sync = true) }

            item { SectionTitle("Ogeysiisyada") }
            item {
                Text(
                    text = "Dooro noocyada aad rabto. Ogeysiis aad damisay lama abuuro (Alerts iyo push midna).",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
            if (error != null) {
                item { Text(text = error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EgLiveRed) }
            }

            item { Text("Tartamada", style = MaterialTheme.typography.labelLarge, color = EgTextMuted) }
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    ToggleRow(
                        title = "Ciyaaraha tartankaaga",
                        subtitle = "Diyaar, waqti, LIVE, natiijo, xusuusin 10 daqiiqo ka hor",
                        checked = prefs.tournamentMatches,
                        enabled = loaded,
                        onChange = { v -> viewModel.change { it.copy(tournamentMatches = v) } }
                    )
                    ToggleRow(
                        title = "Wararka tartanka",
                        subtitle = "Bilaabmay, dhammaaday, ku biirid, la joojiyay",
                        checked = prefs.tournamentUpdates,
                        enabled = loaded,
                        onChange = { v -> viewModel.change { it.copy(tournamentUpdates = v) } }
                    )
                }
            }

            item { Text("Kubadda cagta", style = MaterialTheme.typography.labelLarge, color = EgTextMuted) }
            item {
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    ToggleRow(
                        title = "Bilaabmidda ciyaarta",
                        subtitle = "Marka ciyaar kooxdaada ay bilaabanto",
                        checked = prefs.footballStart,
                        enabled = loaded,
                        onChange = { v -> viewModel.change { it.copy(footballStart = v) } }
                    )
                    ToggleRow(
                        title = "Goolasha",
                        subtitle = "Marka gool la dhaliyo",
                        checked = prefs.footballGoals,
                        enabled = loaded,
                        onChange = { v -> viewModel.change { it.copy(footballGoals = v) } }
                    )
                    ToggleRow(
                        title = "Natiijada dhammaadka",
                        subtitle = "Marka ciyaarta ay dhammaato",
                        checked = prefs.footballResults,
                        enabled = loaded,
                        onChange = { v -> viewModel.change { it.copy(footballResults = v) } }
                    )
                }
            }
            item {
                Text(
                    text = "Ogeysiisyada kubadda cagta waxay u socdaan kooxaha iyo league-yada aad raacdo. Raac: Live Sports \u2192 fur ciyaar \u2192 badhanka \"Raac\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }

            item { SectionTitle("Akoonkaaga") }
            item { AccountSection(onOpenPrivacy = onOpenPrivacy, onDeleted = onAccountDeleted) }

            item { SectionTitle("Kooxahayga iyo league-yada") }
            if (followError != null) {
                item { Text(text = followError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EgLiveRed) }
            }
            if (follows.isEmpty()) {
                item { EmptyHint("Weli wax ma raacin.") }
            } else {
                item {
                    EgCard(modifier = Modifier.fillMaxWidth()) {
                        follows.forEach { f ->
                            FollowRow(f, onRemove = { followsViewModel.remove(f.type, f.refId) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = EgTextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EgOnGreen,
                checkedTrackColor = EgGreen,
                uncheckedThumbColor = EgTextMuted,
                uncheckedTrackColor = EgSurfaceHigh,
                uncheckedBorderColor = EgOutline
            )
        )
    }
}

@Composable
private fun FollowRow(f: Follow, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            if (f.logo != null) {
                AsyncImage(model = f.logo, contentDescription = f.name, modifier = Modifier.size(32.dp))
            } else {
                Text(text = if (f.type == "league") "\uD83C\uDFC6" else "\u26BD", fontSize = 18.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = f.name, style = MaterialTheme.typography.bodyLarge, color = EgTextPrimary)
            Text(
                text = if (f.type == "league") "League" else "Koox",
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
        }
        IconButton(onClick = onRemove) {
            Icon(imageVector = Icons.Filled.Close, contentDescription = "Ka saar", tint = EgTextMuted)
        }
    }
}
