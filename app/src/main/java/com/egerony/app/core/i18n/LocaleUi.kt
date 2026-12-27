package com.egerony.app.core.i18n

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.PillTabs
import kotlinx.coroutines.launch

/** Language chips + country row. Used at sign-up, in Settings and in Edit profile. [sync] = also send to the server (signed-in users). */
@Composable
fun LocaleSettings(sync: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = (context.applicationContext as KoobkitApplication).container.profileRepository
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf(false) }
    fun push() {
        if (!sync) return
        scope.launch {
            try { repo.setMyLocale(LangState.country, LangState.lang.code); LangState.markSynced() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { /* sent again at next start */ }
        }
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Luqadda".t(), color = EgTextPrimary, fontWeight = FontWeight.Bold)
        PillTabs(
            items = Lang.entries.map { it.label },
            selected = LangState.lang.ordinal,
            onSelect = { i -> LangState.changeLang(Lang.entries[i]); push() }
        )
        Text("Wadankaaga".t(), color = EgTextPrimary, fontWeight = FontWeight.Bold)
        val c = Countries.find(LangState.country)
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, EgOutline, RoundedCornerShape(14.dp))
                .clickable { picker = true }.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(c?.flag ?: "\uD83C\uDF0D", fontSize = 24.sp)
            Spacer(Modifier.width(12.dp))
            Text(
                if (c != null) "${c.name(LangState.lang)} (${c.code})" else "Dooro wadankaaga".t(),
                color = if (c != null) EgTextPrimary else EgTextMuted, modifier = Modifier.weight(1f)
            )
            Text("\u25BE", color = EgGreen, fontSize = 18.sp)
        }
    }
    if (picker) CountryPickerDialog(onDismiss = { picker = false }, onPick = { LangState.changeCountry(it.iso2); picker = false; push() })
}

@Composable
fun CountryPickerDialog(onDismiss: () -> Unit, onPick: (Country) -> Unit) {
    var q by remember { mutableStateOf("") }
    val lang = LangState.lang
    val list = remember(q, lang) {
        val s = q.trim().lowercase()
        if (s.isEmpty()) Countries.all
        else Countries.all.filter { it.en.lowercase().contains(s) || it.so.lowercase().contains(s) || it.ar.contains(s) || it.code.lowercase() == s || it.iso2.lowercase() == s }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EgSurface,
        title = { Text("Dooro wadankaaga".t(), color = EgTextPrimary) },
        text = {
            Column {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Raadi wadan".t()) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.padding(top = 8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    items(list, key = { it.iso2 }) { c ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(c.flag, fontSize = 22.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name(lang), color = EgTextPrimary, modifier = Modifier.weight(1f))
                            Text(c.code, color = EgTextMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xidh".t(), color = EgGreen) } }
    )
}
