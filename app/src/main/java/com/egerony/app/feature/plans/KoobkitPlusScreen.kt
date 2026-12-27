package com.egerony.app.feature.plans

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.ui.platform.LocalContext
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkSectionHeader
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.plans.MyPlan
import com.egerony.app.data.plans.PaymentInfo
import com.egerony.app.data.plans.PaymentOrder
import com.egerony.app.data.plans.PlanRow
import com.egerony.app.data.plans.PlansRepository
import com.egerony.app.data.plans.usd
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlusUi(
    val loading: Boolean = true,
    val error: String? = null,
    val myPlan: MyPlan? = null,
    val plans: List<PlanRow> = emptyList(),
    val info: PaymentInfo = PaymentInfo(),
    val orders: List<PaymentOrder> = emptyList(),
    val selected: String? = null,
    val months: Int = 1,
    val method: String = "evc",
    val reference: String = "",
    val busy: Boolean = false,
    val message: String? = null,
    val formError: String? = null
)

class PlusViewModel(private val repo: PlansRepository) : ViewModel() {
    private val _ui = MutableStateFlow(PlusUi())
    val ui: StateFlow<PlusUi> = _ui.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val plan = repo.myPlan()
                val plans = repo.plans()
                val info = runCatching { repo.paymentInfo() }.getOrDefault(PaymentInfo())
                val orders = runCatching { repo.myOrders() }.getOrDefault(emptyList())
                _ui.update { it.copy(loading = false, myPlan = plan, plans = plans, info = info, orders = orders) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    fun select(id: String?) = _ui.update { it.copy(selected = id, formError = null, message = null) }
    fun months(m: Int) = _ui.update { it.copy(months = m) }
    fun method(m: String) = _ui.update { it.copy(method = m) }
    fun reference(r: String) = _ui.update { it.copy(reference = r) }

    fun send() {
        val s = _ui.value
        val plan = s.selected ?: return
        if (s.busy) return
        if (s.reference.trim().length < 3) {
            _ui.update { it.copy(formError = "Qor lambarka rasiidka ama magaca diraya.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, formError = null) }
            try {
                repo.requestPlan(plan, s.months, s.method, s.reference)
                val orders = runCatching { repo.myOrders() }.getOrDefault(s.orders)
                _ui.update {
                    it.copy(busy = false, selected = null, reference = "", orders = orders,
                        message = "Codsigaaga waa la diray. Waxaa la ansixin doonaa marka lacagta la hubiyo.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = false, formError = e.toUserMessage()) }
            }
        }
    }
}

@Composable
fun KoobkitPlusScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: PlusViewModel = viewModel(factory = viewModelFactory { initializer { PlusViewModel(app.container.plansRepository) } })
    val ui by vm.ui.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(EgBackground)) {
        KkTopBar(title = "Koobkit Plus", onBack = onBack)
        val plan = ui.myPlan
        if (plan == null) {
            LoadingOrError(loading = ui.loading, error = ui.error, onRetry = vm::load)
            return@Column
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ui.message?.let { Text(it, color = EgSuccess, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            MyPlanCard(plan)

            KkSectionHeader("Xulo Plan")
            ui.plans.filter { it.priceCents > 0 }.forEach { p ->
                PlanCard(p, current = plan.plan == p.id, selected = ui.selected == p.id, onPick = { vm.select(if (ui.selected == p.id) null else p.id) })
                if (ui.selected == p.id) {
                    EgCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Immisa bilood?", color = EgTextPrimary, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 3, 6, 12).forEach { m -> KkChip(text = "$m", selected = ui.months == m, onClick = { vm.months(m) }) }
                            }
                            PaymentForm(
                                instructions = ui.info.instructions,
                                total = usd(p.priceCents * ui.months),
                                method = ui.method, onMethod = vm::method,
                                reference = ui.reference, onReference = vm::reference
                            )
                            ui.formError?.let { Text(it, color = EgLiveRed, fontSize = 13.sp) }
                            GoldButton(text = if (ui.busy) "Waa la dirayaa..." else "Dir codsiga", onClick = vm::send, enabled = !ui.busy)
                        }
                    }
                }
            }

            if (ui.orders.isNotEmpty()) {
                KkSectionHeader("Codsiyadaydii")
                ui.orders.forEach { OrderRow(it) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MyPlanCard(p: MyPlan) {
    EgCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Plan-kaaga", color = EgTextMuted, fontSize = 12.sp)
            Text(if (p.isOwner) "Owner" else p.name, color = EgGreen, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            if (p.unlimited) {
                Text(if (p.isOwner) "Xad ma leh." else "LiveKit-kaaga ayaad leedahay — xad ma leh.", color = EgTextPrimary, fontSize = 14.sp)
            } else {
                val t = p.maxTournamentsMonth
                Text("Tartamada bishan: ${p.usedTournaments} / ${t?.toString() ?: "\u221E"}", color = EgTextPrimary, fontSize = 14.sp)
                Text("Ciyaartoy ugu badan: ${p.maxPlayers?.toString() ?: "\u221E"}", color = EgTextPrimary, fontSize = 14.sp)
                Text("Daawadayaal ugu badan: ${p.maxViewers?.toString() ?: "\u221E"}", color = EgTextPrimary, fontSize = 14.sp)
            }
            p.expiresAt?.let { Text("Wuu dhacayaa: ${it.take(10)}", color = EgTextMuted, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun PlanCard(p: PlanRow, current: Boolean, selected: Boolean, onPick: () -> Unit) {
    EgCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(usd(p.priceCents) + " / bil", color = EgGreen, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("Tartamo bishii: ${p.maxTournamentsMonth?.toString() ?: "xad la'aan"}", color = EgTextMuted, fontSize = 13.sp)
            Text("Ciyaartoy: ${p.maxPlayers?.toString() ?: "xad la'aan"}", color = EgTextMuted, fontSize = 13.sp)
            Text("Daawadayaal: ${p.maxViewers?.toString() ?: "xad la'aan"}", color = EgTextMuted, fontSize = 13.sp)
            GoldButton(
                text = if (selected) "Xidh" else if (current) "Cusboonaysii" else "Dalbo",
                onClick = onPick, height = 44.dp
            )
        }
    }
}

@Composable
fun OrderRow(o: PaymentOrder) {
    EgCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val what = if (o.kind == "featured") "Soo bandhig · ${o.days ?: 0} maalin" else "Plan ${o.plan.orEmpty()} · ${o.months ?: 0} bil"
                Text(what, color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("${usd(o.amountCents)} · ${o.createdAt.orEmpty().take(10)}", color = EgTextMuted, fontSize = 12.sp)
                if (!o.note.isNullOrBlank()) Text(o.note, color = EgTextMuted, fontSize = 12.sp)
            }
            val c = when (o.status) { "approved" -> EgSuccess; "rejected" -> EgLiveRed; else -> EgGreen }
            Text(
                orderStatusLabel(o.status), color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
