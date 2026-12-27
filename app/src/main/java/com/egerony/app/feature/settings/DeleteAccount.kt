package com.egerony.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.profile.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeleteAccountUi(val busy: Boolean = false, val error: String? = null)

class DeleteAccountViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val _ui = MutableStateFlow(DeleteAccountUi())
    val ui: StateFlow<DeleteAccountUi> = _ui.asStateFlow()

    fun clearError() = _ui.update { it.copy(error = null) }

    fun delete(onDone: () -> Unit) {
        if (_ui.value.busy) return
        viewModelScope.launch {
            _ui.update { DeleteAccountUi(busy = true) }
            try {
                repo.deleteMyAccount()
                _ui.update { DeleteAccountUi() }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { DeleteAccountUi(error = e.toUserMessage()) }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as KoobkitApplication
                DeleteAccountViewModel(app.container.profileRepository)
            }
        }
    }
}

/** Settings > Akoonkaaga: Privacy Policy + delete my account (asks to type TIRTIR first). */
@Composable
fun AccountSection(
    onOpenPrivacy: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DeleteAccountViewModel = viewModel(factory = DeleteAccountViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }

    EgCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPrivacy).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Privacy Policy", color = EgTextPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("\u203A", color = EgTextMuted)
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { asking = true }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tirtir akoonka", color = EgLiveRed, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        }
    }
    if (ui.error != null && !asking) {
        Text(ui.error.orEmpty(), color = EgLiveRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { if (!ui.busy) { asking = false; typed = ""; viewModel.clearError() } },
            title = { Text("Tirtir akoonka?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Akoonkaaga iyo xogtaada oo dhan (fariimaha, ciyaaraha, raacitaanka, ogeysiisyada) si buuxda ayaa la tirtiri doonaa. Tan dib looma celin karo.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("Si aad u xaqiijiso, qor TIRTIR:", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        enabled = !ui.busy
                    )
                    if (ui.error != null) {
                        Text(ui.error.orEmpty(), color = EgLiveRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = typed.trim().uppercase() == "TIRTIR" && !ui.busy,
                    onClick = { viewModel.delete(onDone = { asking = false; typed = ""; onDeleted() }) }
                ) { Text(if (ui.busy) "Waa la tirtirayaa..." else "Tirtir", color = EgLiveRed) }
            },
            dismissButton = {
                TextButton(enabled = !ui.busy, onClick = { asking = false; typed = ""; viewModel.clearError() }) { Text("Jooji") }
            }
        )
    }
}
