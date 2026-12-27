package com.egerony.app.feature.plans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedTextField
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.KkChip

val PAYMENT_METHODS = listOf("evc" to "EVC Plus", "zaad" to "Zaad", "sahal" to "Sahal", "other" to "Kale")

/** Payment instructions (written by the owner) + method + reference. Shared by the plan order and the featured order. */
@Composable
fun PaymentForm(
    instructions: String,
    total: String,
    method: String,
    onMethod: (String) -> Unit,
    reference: String,
    onReference: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Wadarta: $total", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            if (instructions.isBlank()) "Lacagta u dir lambarka lagu sheegay, kadib halkan ku qor lambarka rasiidka (reference)." else instructions,
            color = EgTextMuted,
            fontSize = 13.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PAYMENT_METHODS.forEach { (k, label) -> KkChip(text = label, selected = method == k, onClick = { onMethod(k) }) }
        }
        OutlinedTextField(
            value = reference,
            onValueChange = { onReference(it.take(80)) },
            label = { Text("Lambarka rasiidka / magaca diraya") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
        Text("Lacagtu gacan ayaa loo hubiyaa; marka la ansixiyo ayaa Plan-kaaga/Soo bandhigga la furayaa.", color = EgTextMuted, fontSize = 12.sp)
    }
}

fun orderStatusLabel(s: String) = when (s) {
    "approved" -> "La ansixiyay"
    "rejected" -> "La diiday"
    else -> "Sugaya"
}
