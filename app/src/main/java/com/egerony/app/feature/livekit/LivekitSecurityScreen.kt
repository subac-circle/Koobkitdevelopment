package com.egerony.app.feature.livekit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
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
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.theme.ThemeState
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.PollEffect
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.livekit.LivekitRepository
import com.egerony.app.data.livekit.LkWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Amniga Koobkit": every LiveKit security warning (someone else tried to use my project) and usage warning (70 / 80 / 90 / 95 / 100 %). */
data class LivekitSecurityUi(
    val loading: Boolean = true,
    val items: List<LkWarning> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null
)

class LivekitSecurityViewModel(private val repo: LivekitRepository) : ViewModel() {
    private val _ui = MutableStateFlow(LivekitSecurityUi())
    val ui: StateFlow<LivekitSecurityUi> = _ui.asStateFlow()

    private var markedRead = false

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            try {
                repo.checkUsage()
                val list = repo.warnings()
                _ui.update { it.copy(loading = false, items = list) }
                if (!markedRead && list.any { !it.isRead }) {
                    markedRead = true
                    // the red number on the icon goes away once the person has opened this screen
                    repo.markWarningsRead()
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(loading = false, error = ex.toUserMessage()) }
            }
        }
    }

    /** itIsMe = true: that was my other account, move the LiveKit to it. false: not me, report it (that account is blocked). */
    fun resolve(claimId: String, itIsMe: Boolean) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null, info = null) }
            try {
                repo.resolveClaim(claimId, itIsMe)
                _ui.update {
                    it.copy(
                        busy = false,
                        info = if (itIsMe) "LiveKit-ga waa loo wareejiyay akoonka kale."
                        else "Waa la soo sheegay: akoonkaas waa laga xannibay LiveKit."
                    )
                }
                refresh()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                _ui.update { it.copy(busy = false, error = ex.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                LivekitSecurityViewModel(app.container.livekitRepository)
            }
        }
    }
}

private enum class Severity { CRITICAL, WARNING, SAFE }

private fun severityOf(w: LkWarning): Severity = when (w.kind) {
    "claim_request" -> if (w.claimStatus == null || w.claimStatus == "pending") Severity.CRITICAL else Severity.SAFE
    "usage_100" -> Severity.CRITICAL
    "transferred", "reported" -> Severity.SAFE
    else -> Severity.WARNING // attempt, usage_70 / 80 / 90 / 95
}

private fun pillText(w: LkWarning): String = when (severityOf(w)) {
    Severity.CRITICAL -> "Digniin Muhim ah"
    Severity.SAFE -> "La Xalliyey"
    Severity.WARNING -> if (w.kind.startsWith("usage_")) "Isticmaal" else "Amni"
}

private fun timeText(iso: String): String = try {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MMM dd, yyyy \u2022 hh:mm a", Locale.ENGLISH))
} catch (_: Exception) {
    iso.take(16).replace('T', ' ')
}

@Composable
fun LivekitSecurityScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LivekitSecurityViewModel = viewModel(factory = LivekitSecurityViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    PollEffect(intervalMs = 20_000L, enabled = !ui.busy) { viewModel.refresh() }
    var dialogFor by remember { mutableStateOf<LkWarning?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(
            title = "Amniga Koobkit",
            onBack = onBack,
            actions = {
                Box(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(EgGreen.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = EgGreen, modifier = Modifier.size(24.dp))
                }
            }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Fariimo digniin ah oo ku saabsan amniga akoonkaaga",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            FormMessage(ui.error, ui.info)
            when {
                ui.loading -> Text("Waa la soo rarayaa...", color = EgTextMuted)
                ui.items.isEmpty() -> Text(
                    "Digniin ma jirto. Haddii qof isku dayo inuu LiveKit-gaaga isticmaalo, ama aad gaarto 70% xadka, halkan ayaad ku arkaysaa.",
                    style = MaterialTheme.typography.bodyMedium, color = EgTextMuted
                )
                else -> ui.items.forEach { w ->
                    WarningCard(
                        w = w,
                        onAction = {
                            if (w.kind == "claim_request" && severityOf(w) == Severity.CRITICAL && w.claimId != null) dialogFor = w
                            else onBack()
                        }
                    )
                }
            }
            InfoFooter()
            Spacer(Modifier.height(20.dp))
        }
    }

    val d = dialogFor
    if (d != null && d.claimId != null) {
        val who = listOfNotNull(d.requester?.let { "@$it" }, d.requesterEmail).joinToString("  \u2022  ")
        AlertDialog(
            onDismissRequest = { dialogFor = null },
            title = { Text("Ma adigaa isku dayay?") },
            text = {
                Text(
                    (if (who.isNotBlank()) "Akoon: $who\n\n" else "") +
                        "Akoon kale ayaa isku dayay inuu isticmaalo LiveKit-gaaga.\n\n" +
                        "\u2022 Haddii uu yahay akoonkaaga kale: riix \"Haa, waa aniga\" (LiveKit-ga waa laga saaray akoonkan, waxaana loo wareejiyay akoonkaas).\n" +
                        "\u2022 Haddii aadan aqoon: riix \"Maya, soo sheeg\" (akoonkaas waa la xannibayaa) kadibna beddel Key iyo Secret-ka LiveKit-gaaga."
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.resolve(d.claimId!!, true); dialogFor = null }) { Text("Haa, waa aniga") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.resolve(d.claimId!!, false); dialogFor = null }) {
                    Text("Maya, soo sheeg", color = EgLiveRed)
                }
            }
        )
    }
}

@Composable
private fun WarningCard(w: LkWarning, onAction: () -> Unit) {
    val dark = ThemeState.isDark
    val sev = severityOf(w)
    val accent = when (sev) {
        Severity.CRITICAL -> Color(0xFFE63950)
        Severity.WARNING -> Color(0xFFF2C230)
        Severity.SAFE -> Color(0xFF22B866)
    }
    val fill = when (sev) {
        Severity.CRITICAL -> if (dark) Color(0xFF2A1118) else Color(0xFFFDE8EC)
        Severity.WARNING -> if (dark) Color(0xFF2A2410) else Color(0xFFFCF6E3)
        Severity.SAFE -> if (dark) Color(0xFF0E2418) else Color(0xFFEAF8F0)
    }
    val pillBg = when (sev) {
        Severity.CRITICAL -> Color(0xFFE63950)
        Severity.WARNING -> Color(0xFFF6D04D)
        Severity.SAFE -> Color(0xFFBDEFD1)
    }
    val pillFg = if (sev == Severity.CRITICAL) Color.White else Color(0xFF2B3A22)
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .border(1.dp, accent, shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            when (sev) {
                Severity.CRITICAL -> ShieldGlyph(accent, "!")
                Severity.SAFE -> ShieldGlyph(accent, "\u2713")
                Severity.WARNING -> TriangleGlyph(accent)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pillText(w),
                        color = pillFg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(pillBg)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "\uD83D\uDD52 " + timeText(w.createdAt),
                        color = EgTextMuted,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(w.title, color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text(w.body, color = EgTextPrimary, style = MaterialTheme.typography.bodyMedium)
                val who = listOfNotNull(w.requester?.let { "@$it" }, w.requesterEmail).joinToString("  \u2022  ")
                if (w.kind == "claim_request" && who.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Akoon: $who", color = EgTextMuted, fontSize = 13.sp)
                }
            }
        }
        if (sev != Severity.SAFE) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = if (dark) 0.22f else 0.20f))
                    .clickable(onClick = onAction)
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("\uD83D\uDEE1\uFE0F  ", fontSize = 16.sp)
                Text(
                    text = if (w.kind == "claim_request") "Hubi Amniga Akoonka" else "Tixgeli Digniintan",
                    color = EgTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }
    }
}

@Composable
private fun ShieldGlyph(color: Color, symbol: String) {
    Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val p = Path().apply {
                moveTo(w * 0.5f, 0f)
                lineTo(w * 0.94f, h * 0.15f)
                lineTo(w * 0.94f, h * 0.52f)
                cubicTo(w * 0.94f, h * 0.78f, w * 0.72f, h * 0.93f, w * 0.5f, h)
                cubicTo(w * 0.28f, h * 0.93f, w * 0.06f, h * 0.78f, w * 0.06f, h * 0.52f)
                lineTo(w * 0.06f, h * 0.15f)
                close()
            }
            drawPath(p, color)
        }
        Text(symbol, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun TriangleGlyph(color: Color) {
    Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val p = Path().apply {
                moveTo(w * 0.5f, h * 0.10f)
                lineTo(w * 0.92f, h * 0.88f)
                lineTo(w * 0.08f, h * 0.88f)
                close()
            }
            drawPath(p, color)
            drawPath(p, color, style = Stroke(width = w * 0.10f, join = StrokeJoin.Round))
        }
        Text(
            "!",
            color = Color(0xFF3A2E12),
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}

@Composable
private fun InfoFooter() {
    val dark = ThemeState.isDark
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (dark) Color(0xFF0E2418) else Color(0xFFE3F3EA))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(EgGreen),
            contentAlignment = Alignment.Center
        ) {
            Text("i", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(14.dp))
        Text(
            "Haddii aadan garanayn digniintan, fadlan beddel password-kaaga si aad u ilaaliso akoonkaaga.",
            color = EgTextPrimary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
