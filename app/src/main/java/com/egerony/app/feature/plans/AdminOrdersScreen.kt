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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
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
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkChip
import com.egerony.app.core.ui.KkSectionHeader
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.plans.OwnerOrder
import com.egerony.app.data.plans.PaymentInfo
import com.egerony.app.data.plans.PlansRepository
import com.egerony.app.data.plans.usd
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminOrdersUi(
    val loading: Boolean = true,
    val error: String? = null,
    val status: String = "pending",
    val orders: List<OwnerOrder> = emptyList(),
    val info: PaymentInfo = PaymentInfo(),
    val busyId: String? = null,
    val message: String? = null
)

class AdminOrdersViewModel(private val repo: PlansRepository) : ViewModel() {
    private val _ui = MutableStateFlow(AdminOrdersUi())
    val ui: StateFlow<AdminOrdersUi> = _ui.asStateFlow()

    init { load() }

    fun setStatus(s: String) { _ui.update { it.copy(status = s) }; load() }

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val list = repo.ownerOrders(_ui.value.status)
                val info = runCatching { repo.paymentInfo() }.getOrDefault(_ui.value.info)
                _ui.update { it.copy(loading = false, orders = list, info = info) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    fun decide(id: String, approve: Boolean) {
        if (_ui.value.busyId != null) return
        viewModelScope.launch {
            _ui.update { it.copy(busyId = id, message = null) }
            try {
                repo.decide(id, approve, null)
                _ui.update { it.copy(busyId = null, message = if (approve) "La ansixiyay." else "La diiday.") }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busyId = null, message = e.toUserMessage()) }
            }
        }
    }

    fun saveInfo(instructions: String, dayCents: Int) {
        viewModelScope.launch {
            try {
                repo.setPaymentInfo(instructions, dayCents)
                _ui.update { it.copy(info = PaymentInfo(instructions, dayCents), message = "Waa la keydiyay.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(message = e.toUserMessage()) }
            }
        }
    }
}

@Composable
fun AdminOrdersScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    val vm: AdminOrdersViewModel = viewModel(factory = viewModelFactory { initializer { AdminOrdersViewModel(app.container.plansRepository) } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    var instructions by remember(ui.info) { mutableStateOf(ui.info.instructions) }
    var dollars by remember(ui.info) { mutableStateOf((ui.info.featuredDayCents / 100.0).toString().removeSuffix(".0")) }

    Column(Modifier.fillMaxSize().background(EgBackground)) {
        KkTopBar(title = "Dalabyada lacagta", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("pending" to "Sugaya", "approved" to "La ansixiyay", "rejected" to "La diiday").forEach { (k, l) ->
                    KkChip(text = l, selected = ui.status == k, onClick = { vm.setStatus(k) })
                }
            }
            ui.message?.let { Text(it, color = EgSuccess, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            ui.error?.let { Text(it, color = EgLiveRed, fontSize = 13.sp) }
            if (!ui.loading && ui.orders.isEmpty() && ui.error == null) Text("Dalab ma jiro.", color = EgTextMuted, fontSize = 14.sp)

            ui.orders.forEach { o ->
                EgCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val who = o.displayName?.takeIf { it.isNotBlank() } ?: o.username.orEmpty()
                        Text(who + (o.username?.let { " (@$it)" } ?: ""), color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        val what = if (o.kind == "featured") "Soo bandhig: ${o.tournamentName.orEmpty()} · ${o.days ?: 0} maalin" else "Plan ${o.plan.orEmpty()} · ${o.months ?: 0} bil"
                        Text(what, color = EgTextPrimary, fontSize = 14.sp)
                        Text("${usd(o.amountCents)} · ${o.method.uppercase()} · ${o.createdAt.orEmpty().take(10)}", color = EgTextMuted, fontSize = 12.sp)
                        Text("Rasiid: ${o.reference}", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        if (o.status == "pending") {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GoldButton(text = "Ansixi", onClick = { vm.decide(o.id, true) }, enabled = ui.busyId == null, height = 42.dp, modifier = Modifier.weight(1f))
                                WideOutlinedButton(text = "Diid", onClick = { vm.decide(o.id, false) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            KkSectionHeader("Habka lacag bixinta")
            OutlinedTextField(
                value = instructions, onValueChange = { instructions = it.take(600) },
                label = { Text("Tilmaamaha (lambarka EVC/Zaad...)") }, minLines = 3, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dollars, onValueChange = { dollars = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                label = { Text("Qiimaha Soo bandhigga maalintii ($)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            GoldButton(text = "Keydi", onClick = {
                val cents = ((dollars.toDoubleOrNull() ?: 1.0) * 100).toInt().coerceIn(0, 100000)
                vm.saveInfo(instructions.trim(), cents)
            })
            Spacer(Modifier.height(24.dp))
        }
    }
}
