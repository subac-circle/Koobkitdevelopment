package com.egerony.app.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.util.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** "Contact cusub": first name, last name and the @username. The name is shown only to me, in my chat list. */
@Composable
fun NewContactScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = remember { (context.applicationContext as KoobkitApplication).container.chatRepository }
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Contact cusub", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            EgTextField(value = first, onValueChange = { first = it.take(40) }, label = "First name")
            Spacer(Modifier.height(10.dp))
            EgTextField(value = last, onValueChange = { last = it.take(40) }, label = "Last name")
            Spacer(Modifier.height(10.dp))
            EgTextField(value = username, onValueChange = { username = it.take(40) }, label = "Username (@)")
            FormMessage(error, null)
            Spacer(Modifier.height(10.dp))
            WideButton(
                text = if (busy) "Waa la kaydinayaa..." else "Save",
                enabled = !busy && first.isNotBlank() && username.trim().removePrefix("@").length >= 2,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            repo.saveContact(username, first.trim(), last.trim())
                            busy = false
                            onBack()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            busy = false
                            val m = e.message.orEmpty()
                            error = when {
                                "user not found" in m -> "Username-kaas lama helin."
                                "yourself" in m -> "Naftaada ma kaydin kartid."
                                else -> e.toUserMessage()
                            }
                        }
                    }
                }
            )
        }
    }
}
