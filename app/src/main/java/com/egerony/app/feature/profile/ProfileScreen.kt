package com.egerony.app.feature.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.GameBadge
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PillTabs
import com.egerony.app.core.ui.SectionTitle
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.data.model.Game
import com.egerony.app.data.profile.AppRole
import com.egerony.app.feature.accounts.GameAccountsViewModel

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenAccount: (Game) -> Unit,
    onCreateTournament: () -> Unit,
    onManageTournaments: () -> Unit,
    onManageUsers: () -> Unit,
    onManageTeams: () -> Unit,
    onManageOrders: () -> Unit = {},
    onOpenReferee: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory),
    accountsVm: GameAccountsViewModel =
        viewModel(key = "profile_accounts", factory = GameAccountsViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val accounts by accountsVm.state.collectAsStateWithLifecycle()
    val profile = ui.profile
    val clipboard = LocalClipboardManager.current
    var showUsernameDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.load()
        accountsVm.refresh()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) viewModel.uploadAvatar(uri)
    }

    if (showUsernameDialog && profile != null) {
        UsernameDialog(
            current = profile.username,
            saving = ui.saving,
            onSave = { v ->
                viewModel.setUsername(v)
                showUsernameDialog = false
            },
            onDismiss = { showUsernameDialog = false }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Beddel profile", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                profile == null && ui.loading -> {
                    Spacer(Modifier.height(48.dp))
                    CircularProgressIndicator(color = EgGreen)
                }
                profile == null -> {
                    Spacer(Modifier.height(32.dp))
                    FormMessage(ui.error, null)
                    WideButton(text = "Isku day mar kale", onClick = viewModel::load)
                }
                else -> {
                    var name by remember(profile) { mutableStateOf(profile.displayName) }
                    var phone by remember(profile) { mutableStateOf(profile.phone.orEmpty()) }

                    AvatarImage(profile.avatarUrl, profile.displayName, 96.dp)
                    if (ui.uploadingAvatar) {
                        CircularProgressIndicator(color = EgGreen, modifier = Modifier.height(24.dp))
                    } else {
                        LinkText(
                            text = if (profile.avatarUrl == null) "Soo geli sawir (gallery)" else "Beddel sawirka",
                            onClick = {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                    Text(
                        text = profile.email.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted,
                        textAlign = TextAlign.Center
                    )
                    if (profile.username.isNotBlank()) {
                        Text(
                            text = "@${profile.username}",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgGreen,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clickable {
                                    clipboard.setText(AnnotatedString(profile.username))
                                    viewModel.showInfo("Username-ka waa la koobiyeeyay.")
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Taabo username-ka si aad u koobiyeyso",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted,
                            textAlign = TextAlign.Center
                        )
                        LinkText(text = "Beddel username", onClick = { showUsernameDialog = true })
                    }
                    if (profile.koobId.isNotBlank()) {
                        Text(
                            text = "KoobKit ID: ${profile.koobId}",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgGreen,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clickable {
                                    clipboard.setText(AnnotatedString(profile.koobId))
                                    viewModel.showInfo("ID-ga waa la koobiyeeyay.")
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Text(
                            text = "Lambarkaaga gaarka ah. Taabo si aad u koobiyeyso; dadka kale ayaa kugu raadin kara chat-ka iyo referee-ga.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                    RoleChip(profile.role)

                    var editing by remember(profile) { mutableStateOf(false) }
                    var saveClicked by remember { mutableStateOf(false) }
                    // after a successful save the fields lock again and the button turns into an edit icon
                    LaunchedEffect(ui.saving, ui.info) {
                        if (saveClicked && !ui.saving && ui.error == null && ui.info != null) { editing = false; saveClicked = false }
                    }
                    EgTextField(value = name, onValueChange = { name = it }, label = "Magaca", enabled = editing)
                    EgTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = "Taleefan (ikhtiyaari)",
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done,
                        enabled = editing,
                        onImeDone = { saveClicked = true; viewModel.save(name, phone) }
                    )
                    FormMessage(ui.error, ui.info)
                    if (editing) {
                        WideButton(
                            text = "Kaydi",
                            onClick = { saveClicked = true; viewModel.save(name, phone) },
                            loading = ui.saving
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("\u270F\uFE0F", fontSize = 22.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("Beddel magaca / lambarka", color = EgGreen, fontWeight = FontWeight.Bold)
                        }
                    }

                    // ---- same settings as Menu > Settings: light / dark, language, country ----
                    Spacer(Modifier.height(8.dp))
                    SectionTitle("Muuqaalka (Theme)")
                    PillTabs(
                        items = listOf("\u2600\uFE0F Light mode", "\uD83C\uDF19 Dark mode"),
                        selected = if (com.egerony.app.core.theme.ThemeState.isDark) 1 else 0,
                        onSelect = { i -> com.egerony.app.core.theme.ThemeState.set(if (i == 1) com.egerony.app.core.theme.ThemeMode.DARK else com.egerony.app.core.theme.ThemeMode.LIGHT) }
                    )
                    SectionTitle("Luqadda iyo Wadanka")
                    com.egerony.app.core.i18n.LocaleSettings(sync = true)

                    // ---- Game accounts ----
                    Spacer(Modifier.height(8.dp))
                    SectionTitle("Game accounts", modifier = Modifier.fillMaxWidth())
                    Game.entries.filter { it.needsAccount }.forEach { game ->
                        val account = accounts.data?.firstOrNull { it.game == game }
                        EgCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenAccount(game) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GameBadge(game, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        game.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = EgTextPrimary
                                    )
                                    Text(
                                        text = account?.name ?: "Weli ma jiro. Taabo si aad u samayso.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EgTextMuted
                                    )
                                }
                                Text("\u203A", fontSize = 22.sp, color = EgTextMuted)
                            }
                        }
                    }

                    // ---- Referee panel (referees only; the owner's tools are in Menu > Admin panel) ----
                    if (profile.role == AppRole.REFEREE) {
                        Spacer(Modifier.height(8.dp))
                        SectionTitle("Referee", modifier = Modifier.fillMaxWidth())
                        WideOutlinedButton(text = "Referee panel", onClick = onOpenReferee)
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun RoleChip(role: AppRole) {
    val (label, color) = when (role) {
        AppRole.OWNER -> "Admin" to Color(0xFFD99A12)
        AppRole.REFEREE -> "Referee" to Color(0xFF2F5BFF)
        AppRole.USER -> "Ciyaartoy" to EgOutline
    }
    StatusChip(text = label, background = color)
}

@Composable
private fun UsernameDialog(
    current: String,
    saving: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Beddel username") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EgTextField(
                    value = value,
                    onValueChange = { v ->
                        value = v.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(20)
                    },
                    label = "Username (3-20: a-z 0-9 _)",
                    imeAction = ImeAction.Done,
                    onImeDone = { onSave(value) }
                )
                Text(
                    "Waxaad beddeli kartaa 7 maalmood mar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EgTextMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }, enabled = !saving) { Text("Kaydi") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Jooji") } }
    )
}
