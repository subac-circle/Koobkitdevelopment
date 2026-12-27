package com.egerony.app.feature.invite

import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkTopBar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.data.model.Game
import com.egerony.app.data.tournament.InvitePreview
import com.egerony.app.data.tournament.TournamentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Takes a pasted message, "egerony://t/CODE" or the bare 8-character code. */
fun extractInviteCode(raw: String): String? {
    val text = raw.trim()
    Regex("egerony://t/([A-Za-z0-9]{8})").find(text)?.let { return it.groupValues[1].uppercase() }
    Regex("(?i)code:?\\s*([A-Za-z0-9]{8})").find(text)?.let { return it.groupValues[1].uppercase() }
    val plain = text.filter { it.isLetterOrDigit() }
    return if (plain.length == 8) plain.uppercase() else null
}

data class InviteUi(
    val loading: Boolean = false,
    val joining: Boolean = false,
    val preview: InvitePreview? = null,
    val code: String? = null,
    val error: String? = null,
    /** Set when the user is in: open this tournament. */
    val joinedId: String? = null
)

class InviteViewModel(private val repo: TournamentRepository) : ViewModel() {
    private val _ui = MutableStateFlow(InviteUi())
    val ui: StateFlow<InviteUi> = _ui.asStateFlow()

    fun check(raw: String, autoJoin: Boolean = false) {
        val code = extractInviteCode(raw)
        if (code == null) {
            _ui.update { it.copy(error = "Code-ku waa 8 xaraf. Ku qor code-ka ama ku dhaji fariinta oo dhan.", preview = null) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null, preview = null, code = code) }
            try {
                val p = repo.previewInvite(code)
                _ui.update {
                    it.copy(
                        loading = false, preview = p,
                        error = if (p == null) "Link-gan / code-kan ma jiro ama waa la beddelay." else null
                    )
                }
                // a tapped link (chat / browser): already in -> open it, open for entries -> join at once
                if (autoJoin && p != null) {
                    if (p.joined) _ui.update { it.copy(joinedId = p.id) }
                    else if (p.status == "open") join()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun join() {
        val code = _ui.value.code ?: return
        viewModelScope.launch {
            _ui.update { it.copy(joining = true, error = null) }
            try {
                val id = repo.joinByCode(code)
                _ui.update { it.copy(joining = false, joinedId = id) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(joining = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun consumeJoined() = _ui.update { it.copy(joinedId = null) }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                InviteViewModel(app.container.tournamentRepository)
            }
        }
    }
}

@Composable
fun InviteScreen(
    initialCode: String?,
    onBack: () -> Unit,
    onOpenTournament: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InviteViewModel = viewModel(factory = InviteViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(initialCode.orEmpty()) }

    LaunchedEffect(initialCode) {
        if (!initialCode.isNullOrBlank()) viewModel.check(initialCode, autoJoin = true)
    }
    LaunchedEffect(ui.joinedId) {
        ui.joinedId?.let {
            viewModel.consumeJoined()
            onOpenTournament(it)
        }
    }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val shareText = "Kula soo biir KoobKit: ciyaar, tartan oo guuleyso! Raadi \"KoobKit\" oo soo deji appka."
    fun share(pkg: String?) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
            if (pkg != null) setPackage(pkg)
        }
        try {
            context.startActivity(
                (if (pkg == null) Intent.createChooser(send, "Share") else send).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(context, "App-kaas lagama helin taleefankan.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkTopBar(title = "Link (casuumaad)", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.invite_hero),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(230.dp)
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = EgTextPrimary, fontWeight = FontWeight.Bold)) {
                        append("Haddii abaabuluhu kuu soo diray link ama code tartan Private ah,\n")
                    }
                    withStyle(SpanStyle(color = EgTextMuted)) { append("halkaan ku qor. Waxaad toos ugu biirayaa.") }
                },
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                leadingIcon = { Text("\uD83D\uDD17", fontSize = 18.sp) },
                placeholder = { Text("Code ama link", color = EgTextMuted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.check(text) }),
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EgGreen,
                    unfocusedBorderColor = EgGoldBorder,
                    focusedContainerColor = EgSurface,
                    unfocusedContainerColor = EgSurface,
                    focusedTextColor = EgTextPrimary,
                    unfocusedTextColor = EgTextPrimary,
                    cursorColor = EgGreen
                ),
                modifier = Modifier.fillMaxWidth()
            )
            GoldButton(
                text = if (ui.loading) "Hubinayaa..." else "Hubi",
                onClick = { viewModel.check(text) },
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth(),
                height = 56.dp
            )
            FormMessage(ui.error, null)

            ui.preview?.let { p ->
                val game = Game.fromId(p.game)
                EgCard(modifier = Modifier.fillMaxWidth()) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                    Text(
                        "${game?.title ?: p.game} \u2022 Abaabule: ${p.organizer}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                    Text(
                        "Ka qaybgalayaal: ${p.participantCount}" + (p.max?.let { "/$it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextPrimary
                    )
                }
                when {
                    p.joined -> WideOutlinedButton(text = "Waad ku jirtaa: fur tartanka", onClick = { onOpenTournament(p.id) })
                    p.status != "open" -> Text(
                        "Diiwaan gelinta tartankan way xiran tahay.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                    else -> WideButton(text = "Ku biir tartanka", onClick = viewModel::join, loading = ui.joining)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = EgOutline)
                Text("  Ama la wadaag  ", color = EgTextMuted, fontSize = 15.sp)
                HorizontalDivider(modifier = Modifier.weight(1f), color = EgOutline)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ShareTile("WhatsApp", "\uD83D\uDCAC", Modifier.weight(1f)) { share("com.whatsapp") }
                ShareTile("Telegram", "\u2708\uFE0F", Modifier.weight(1f)) { share("org.telegram.messenger") }
                ShareTile("Nuqul Samee", "\uD83D\uDCCB", Modifier.weight(1f)) {
                    clipboard.setText(AnnotatedString(shareText))
                    Toast.makeText(context, "Waa la koobiyeeyay.", Toast.LENGTH_SHORT).show()
                }
                ShareTile("Kale", "\u2026", Modifier.weight(1f)) { share(null) }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, EgGoldBorder, RoundedCornerShape(22.dp))
                    .background(EgSurface)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.logo_trophy_koobkit),
                    contentDescription = null,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Faa'iidooyinka", color = EgGreen, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    listOf("Ku biir tartan gaar ah", "La wadaag asxaabtaada", "Kordhi ciyaartaada").forEach {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EgGreen, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(it, color = EgTextPrimary, fontSize = 15.sp)
                        }
                    }
                }
            }
            Text(
                "KoobKit \u2013 Compete, Win, Rank",
                color = EgGreen,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun ShareTile(label: String, emoji: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, EgOutline, RoundedCornerShape(18.dp))
            .background(EgSurface)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(emoji, fontSize = 28.sp)
        Text(label, color = EgTextPrimary, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}
