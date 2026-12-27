package com.egerony.app.feature.livekit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.egerony.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.livekit.LivekitRepository
import com.egerony.app.data.livekit.LkDashboard
import com.egerony.app.data.livekit.PoolItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val LIVEKIT_SITE = "https://cloud.livekit.io"

data class LivekitUi(
    val loading: Boolean = true,
    /** A normal user: his own project's dashboard (null = none saved yet, show the form). */
    val dashboard: LkDashboard? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** Owner only: Koobkit's pool of LiveKit projects, and which one the dashboard shows. */
    val isOwner: Boolean = false,
    val pool: List<PoolItem> = emptyList(),
    val selectedId: String? = null,
    /** Unread security warnings (the number on the top-right icon). */
    val unread: Int = 0
)

class LivekitViewModel(private val repo: LivekitRepository) : ViewModel() {
    private val _ui = MutableStateFlow(LivekitUi())
    val ui: StateFlow<LivekitUi> = _ui.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                repo.checkUsage()
                val n = repo.unreadWarnings()
                _ui.update { it.copy(unread = n) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) { }
        }
        viewModelScope.launch {
            try {
                val owner = _ui.value.isOwner || repo.isOwner()
                if (owner) {
                    val pool = repo.pool()
                    _ui.update {
                        val keep = it.selectedId?.takeIf { id -> pool.any { p -> p.id == id } }
                        it.copy(loading = false, isOwner = true, pool = pool, selectedId = keep ?: pool.firstOrNull()?.id)
                    }
                    return@launch
                }
                val d = repo.dashboard()
                _ui.update { it.copy(loading = false, dashboard = d) }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    fun select(id: String) = _ui.update { it.copy(selectedId = id) }

    fun save(name: String, url: String, key: String, secret: String) {
        if (url.isBlank() || key.isBlank() || secret.isBlank()) {
            _ui.update { it.copy(error = "Buuxi saddexda meelood: URL, API Key iyo Secret.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.save(url.trim(), key.trim(), secret.trim(), name = name.trim())
                _ui.update { it.copy(saving = false, info = "La kaydiyay. Tartamadaada LIVE-ka hadda LiveKit-kaaga ayay isticmaalayaan.") }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.message ?: ex.toUserMessage()) }
            }
        }
    }

    fun addToPool(label: String, url: String, key: String, secret: String) {
        if (url.isBlank() || key.isBlank() || secret.isBlank()) {
            _ui.update { it.copy(error = "Buuxi saddexda meelood: URL, API Key iyo Secret.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.addToPool(label.trim(), url.trim(), key.trim(), secret.trim())
                _ui.update { it.copy(saving = false, info = "Waa lagu daray pool-ka Koobkit.") }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.message ?: ex.toUserMessage()) }
            }
        }
    }

    fun removeFromPool(id: String) {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.removeFromPool(id)
                _ui.update { it.copy(saving = false, info = "Waa laga saaray pool-ka.") }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                val m = ex.message.orEmpty()
                _ui.update {
                    it.copy(
                        saving = false,
                        error = if ("in use by a live match" in m) "Hadda ciyaar LIVE ah ayaa isticmaalaysa. Waa la damiyay; mar dambe ka saar."
                        else ex.toUserMessage()
                    )
                }
                refresh()
            }
        }
    }

    fun setPoolActive(id: String, active: Boolean) {
        viewModelScope.launch {
            try {
                repo.setPoolActive(id, active)
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(error = ex.toUserMessage()) }
            }
        }
    }

    fun delete() {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null, info = null) }
            try {
                repo.delete()
                _ui.update { it.copy(saving = false, dashboard = null, info = "LiveKit-kaaga waa la tirtiray.") }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(saving = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                LivekitViewModel(app.container.livekitRepository)
            }
        }
    }
}

@Composable
fun LivekitScreen(
    onBack: () -> Unit,
    onOpenWarnings: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LivekitViewModel = viewModel(factory = LivekitViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // the numbers keep themselves fresh while the screen is open
    PollEffect(intervalMs = 15_000L, enabled = !ui.saving) { viewModel.refresh() }
    var showProjects by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        MainTopBar(
            title = "LiveKit-kaaga",
            onBack = onBack,
            actions = { WarningBell(count = ui.unread, onClick = onOpenWarnings) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                ui.loading -> Text("Waa la soo rarayaa...", color = EgTextMuted)
                ui.isOwner -> OwnerContent(ui, viewModel, showProjects, onToggleProjects = { showProjects = !showProjects })
                ui.dashboard != null -> {
                    Dashboard(ui.dashboard!!)
                    DeleteButton(ui.saving) { viewModel.delete() }
                }
                else -> LivekitForm(
                    intro = "Samee project LiveKit (livekit.io) oo bilaash ah, kadibna halkan ku geli saddexda xog. " +
                        "Ka dib marka aad Kaydiso, furayaasha dib uma muuqdaan.",
                    button = "Kaydi", saving = ui.saving, withName = true,
                    onSubmit = { n, u, k, s -> viewModel.save(n, u, k, s) }
                )
            }
            FormMessage(ui.error, ui.info)
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ----------------------------------------------------------------------------------------------- owner

@Composable
private fun OwnerContent(ui: LivekitUi, vm: LivekitViewModel, showProjects: Boolean, onToggleProjects: () -> Unit) {
    val selected = ui.pool.firstOrNull { it.id == ui.selectedId }
    if (ui.pool.isEmpty()) {
        Text(
            "Weli waxba pool-ka kuma jiraan: Koobkit wuxuu isticmaalayaa LiveKit-ka caadiga ah. Ku dar LiveKit project-kaaga ugu horreeya.",
            style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
        )
    }
    if (selected != null) {
        Dashboard(
            LkDashboard(
                selected.label.ifBlank { selected.host }, selected.host, selected.active,
                selected.minutes, selected.limitMinutes, selected.gb, selected.limitGb,
                selected.players, selected.referees, selected.viewers
            )
        )
        WideOutlinedButton(
            text = if (selected.active) "Dami project-kan" else "Daar project-kan",
            onClick = { vm.setPoolActive(selected.id, !selected.active) }
        )
        DeleteButton(ui.saving, text = "Ka saar pool-ka") { vm.removeFromPool(selected.id) }
    }
    OutlinedButton(
        onClick = onToggleProjects,
        modifier = Modifier.fillMaxWidth().height(46.dp),
        border = BorderStroke(1.dp, EgGreen)
    ) {
        Text(if (showProjects) "Xir projects" else "Projects (${ui.pool.size})", color = EgGreen)
    }
    if (showProjects) {
        ui.pool.forEach { p ->
            val isSel = p.id == ui.selectedId
            EgCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { vm.select(p.id) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${p.label.ifBlank { p.host }}${if (p.active) "" else " (la damiyay)"}",
                            style = MaterialTheme.typography.titleSmall, color = EgTextPrimary
                        )
                        Text(
                            "${p.host}  •  ${p.usedPct}%",
                            style = MaterialTheme.typography.bodySmall, color = EgTextMuted
                        )
                    }
                    if (isSel) Text("✔", color = EgGreen, fontSize = 20.sp)
                }
            }
        }
        Text("Ku dar LiveKit cusub", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
        Text(
            "Ku dar 4–9 project. Ciyaar kasta waxay u dhegtaa mid (kan ugu yar isticmaalka); marka mid buuxsamo, " +
                "ciyaaraha cusub waxay u wareegaan kan kale, ciyaar LIVE ah ma joogsato.",
            style = MaterialTheme.typography.bodySmall, color = EgTextMuted
        )
        LivekitForm(
            intro = null, button = "Ku dar pool-ka", saving = ui.saving, withName = true,
            onSubmit = { n, u, k, s -> vm.addToPool(n, u, k, s) }
        )
    } else if (ui.pool.isEmpty()) {
        LivekitForm(
            intro = null, button = "Ku dar pool-ka", saving = ui.saving, withName = true,
            onSubmit = { n, u, k, s -> vm.addToPool(n, u, k, s) }
        )
    }
}

// ----------------------------------------------------------------------------------------------- form

@Composable
private fun LivekitForm(
    intro: String?,
    button: String,
    saving: Boolean,
    withName: Boolean,
    onSubmit: (name: String, url: String, key: String, secret: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    var secret by rememberSaveable { mutableStateOf("") }
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (intro != null) Text(intro, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
        if (withName) EgTextField(value = name, onValueChange = { name = it }, label = "Magac (ikhtiyaar)")
        EgTextField(value = url, onValueChange = { url = it }, label = "LiveKit URL (wss://...)")
        EgTextField(value = key, onValueChange = { key = it }, label = "API Key")
        EgTextField(
            value = secret, onValueChange = { secret = it }, label = "API Secret",
            isPassword = true, imeAction = ImeAction.Done
        )
        WideButton(
            text = button,
            onClick = {
                onSubmit(name, url, key, secret)
                url = ""; key = ""; secret = ""; name = ""
            },
            loading = saving
        )
        OutlinedButton(
            onClick = { runCatching { uri.openUri(LIVEKIT_SITE) } },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            border = BorderStroke(1.dp, EgGreen)
        ) { Text("furLivekit.com  ›", color = EgTextPrimary, fontWeight = FontWeight.Bold) }
    }
}

// ----------------------------------------------------------------------------------------------- dashboard

@Composable
private fun Dashboard(d: LkDashboard) {
    // project card
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("☁", fontSize = 34.sp, color = EgGreen)
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Project", style = MaterialTheme.typography.labelMedium, color = EgTextMuted)
                Text(d.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, fontWeight = FontWeight.Bold)
                if (d.host != d.name) Text(d.host, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
            }
            StatusPill(if (d.active) "Active" else "Off", d.active)
        }
    }
    // usage (estimate)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        UsageCard(
            title = "Daqiiqado", value = "${d.minutes} / ${d.limitMinutes}",
            fraction = d.minutes.toFloat() / d.limitMinutes.coerceAtLeast(1), modifier = Modifier.weight(1f)
        )
        UsageCard(
            title = "Data Transfer", value = "${d.gb} / ${d.limitGb}GB",
            fraction = (d.gb / d.limitGb.coerceAtLeast(1)).toFloat(), modifier = Modifier.weight(1f)
        )
    }
    Text(
        "Isticmaalka waa qiyaas (bishan) ee ciyaaraha Koobkit; LiveKit dashboard-kiisa ayaa ah kan rasmiga ah.",
        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
    )
    // who is live now
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Active Live", style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, fontWeight = FontWeight.Bold)
                Text("Dadka ku jira LIVE-ka hadda", style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
            }
            val live = d.players + d.referees + d.viewers > 0
            StatusPill(if (live) "Live" else "Idle", live)
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LiveCount(d.players, "Players")
            LiveCount(d.referees, "Referees")
            LiveCount(d.viewers, "Viewers")
        }
    }
}

@Composable
private fun StatusPill(text: String, on: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(if (on) EgGreen.copy(alpha = 0.18f) else EgSurfaceHigh, RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(Modifier.size(9.dp).background(if (on) EgGreen else EgTextMuted, CircleShape))
        Spacer(Modifier.size(6.dp))
        Text(text, color = if (on) EgGreen else EgTextMuted, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    }
}

@Composable
private fun UsageCard(title: String, value: String, fraction: Float, modifier: Modifier = Modifier) {
    val f = fraction.coerceIn(0f, 1f)
    EgCard(modifier = modifier) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EgTextMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { f },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = if (f >= 0.8f) EgLiveRed else EgGreen,
            trackColor = EgOutline,
            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
        )
    }
}

@Composable
private fun LiveCount(n: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(n.toString(), color = EgTextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
    }
}

@Composable
private fun DeleteButton(busy: Boolean, text: String = "Tirtir LiveKit", onConfirm: () -> Unit) {
    var ask by rememberSaveable { mutableStateOf(false) }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Ma hubtaa?") },
            text = { Text("Tani waxay tirtirtaa LiveKit project-kan Koobkit-ga ku jira. Haddii aadan u baahnayn oo keliya.") },
            confirmButton = { TextButton(onClick = { ask = false; onConfirm() }) { Text("Tirtir", color = EgLiveRed) } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Jooji") } }
        )
    }
    WideOutlinedButton(text = text, onClick = { if (!busy) ask = true }, contentColor = EgLiveRed)
    Text(
        "Tani waxay tirtirtaa LiveKit project-kan Koobkit-ga ku jira; haddii aadan u baahnayn.",
        style = MaterialTheme.typography.bodySmall, color = EgTextMuted
    )
}

@Suppress("unused")
private val keepColor = Color.Unspecified


/** The small warning icon at the top right: opens "Amniga Koobkit"; the red number = unread warnings. */
@Composable
private fun WarningBell(count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(end = 8.dp)
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_lk_warning),
            contentDescription = "Amniga Koobkit",
            modifier = Modifier.size(38.dp)
        )
        if (count > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF53B0A))
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (count > 9) "9+" else count.toString(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
