package com.egerony.app.feature.accounts

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.ui.AvatarImage
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.WideButton

@Composable
fun GameAccountScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GameAccountFormViewModel = viewModel(factory = GameAccountFormViewModel.Factory)
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val game = viewModel.game

    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var prefilled by rememberSaveable { mutableStateOf(false) }

    // Fill the form once with the existing account (when editing).
    LaunchedEffect(ui.existing) {
        val e = ui.existing
        if (e != null && !prefilled) {
            name = e.name
            phone = e.phone.orEmpty()
            prefilled = true
        }
    }
    LaunchedEffect(ui.done) { if (ui.done) onDone() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photoUri = uri
    }

    val title = if (game != null) "${game.title} account" else "Account"
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = title, onBack = onBack)

        if (game == null) {
            FormMessage(ui.error, null)
            return@Column
        }
        if (ui.loading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) { CircularProgressIndicator(color = EgGreen) }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AvatarImage(
                url = photoUri?.toString() ?: ui.existing?.photoUrl,
                name = name.ifBlank { game.title },
                size = 96.dp
            )
            LinkText(
                text = "Dooro sawir (ikhtiyaari)",
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
            Text(
                text = "Geli magaca aad ku ciyaarto ${game.title}. Magacan ayaa lagu muujin doonaa tartamada.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted,
                textAlign = TextAlign.Center
            )
            EgTextField(
                value = name,
                onValueChange = { name = it },
                label = "Magaca ${game.title}"
            )
            EgTextField(
                value = phone,
                onValueChange = { phone = it },
                label = "Lambar (ikhtiyaari)",
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
                onImeDone = { viewModel.save(name, phone, photoUri) }
            )
            FormMessage(ui.error, null)
            WideButton(
                text = if (ui.existing != null) "Kaydi" else "Create",
                onClick = { viewModel.save(name, phone, photoUri) },
                loading = ui.saving
            )
        }
    }
}
