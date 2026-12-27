package com.egerony.app.feature.plans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.model.Tournament
import com.egerony.app.data.plans.PaymentInfo
import com.egerony.app.data.plans.PlansRepository
import com.egerony.app.data.plans.usd
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FeaturedUi(
    val info: PaymentInfo = PaymentInfo(),
    val method: String = "evc",
    val reference: String = "",
    val days: Int = 3,
    val busy: Boolean = false,
    val error: String? = null,
    val sent: Boolean = false
)

class FeaturedOrderViewModel(private val repo: PlansRepository, private val tournamentId: String) : ViewModel() {
    private val _ui = MutableStateFlow(FeaturedUi())
    val ui: StateFlow<FeaturedUi> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { repo.paymentInfo() }.onSuccess { i -> _ui.update { it.copy(info = i) } }
        }
    }

    fun days(d: Int) = _ui.update { it.copy(days = d) }
    fun method(m: String) = _ui.update { it.copy(method = m) }
    fun reference(r: String) = _ui.update { it.copy(reference = r) }

    fun send() {
        val s = _ui.value
        if (s.busy) return
        if (s.reference.trim().length < 3) {
            _ui.update { it.copy(error = "Qor lambarka rasiidka ama magaca diraya.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, error = null) }
            try {
                repo.requestFeatured(tournamentId, s.days, s.method, s.reference)
                _ui.update { it.copy(busy = false, sent = true, reference = "") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, error = e.toUserMessage()) }
            }
        }
    }
}

/** Organizer card on the tournament page: pay to be shown at the top of Home for N days. */
@Composable
fun FeaturedOrderCard(t: Tournament) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: FeaturedOrderViewModel = viewModel(
        key = "featured-" + t.id,
        factory = viewModelFactory { initializer { FeaturedOrderViewModel(app.container.plansRepository, t.id) } }
    )
    val ui by vm.ui.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }

    EgCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("\u2B50 Soo bandhig tartanka", color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            if (t.isFeaturedNow()) {
                Text("Hadda waa la soo bandhigayaa ilaa ${t.featuredUntil.orEmpty().take(10)}.", color = EgSuccess, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Text("Tartankaagu wuxuu ka muuqan doonaa meesha ugu sarreysa Home.", color = EgTextMuted, fontSize = 13.sp)
            }
            if (ui.sent) {
                Text("Codsigaaga waa la diray. Marka lacagta la hubiyo ayuu soo muuqan doonaa.", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (!open) {
                GoldButton(text = if (t.isFeaturedNow()) "Kordhi muddada" else "Soo bandhig", onClick = { open = true }, height = 44.dp)
            } else {
                Text("Immisa maalmood?", color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 3, 7, 14, 30).forEach { d -> KkChip(text = "$d", selected = ui.days == d, onClick = { vm.days(d) }) }
                }
                PaymentForm(
                    instructions = ui.info.instructions,
                    total = usd(ui.info.featuredDayCents * ui.days),
                    method = ui.method, onMethod = vm::method,
                    reference = ui.reference, onReference = vm::reference
                )
                ui.error?.let { Text(it, color = EgLiveRed, fontSize = 13.sp) }
                GoldButton(text = if (ui.busy) "Waa la dirayaa..." else "Dir codsiga", onClick = vm::send, enabled = !ui.busy, height = 46.dp)
            }
        }
    }
}
