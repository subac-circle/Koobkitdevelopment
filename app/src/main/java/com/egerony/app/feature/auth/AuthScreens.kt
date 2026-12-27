package com.egerony.app.feature.auth

import androidx.compose.runtime.remember
import com.egerony.app.core.i18n.t
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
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
import com.egerony.app.core.config.AppConfig
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgLogo
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LinkText
import com.egerony.app.core.ui.WideButton

@Composable
private fun AuthScaffold(
    title: String,
    subtitle: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EgBackground)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        EgLogo(size = 96.dp)
        Spacer(Modifier.height(12.dp))
        Text(
            text = title.t(),
            style = MaterialTheme.typography.headlineMedium,
            color = EgTextPrimary,
            textAlign = TextAlign.Center
        )
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle.t(),
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(24.dp))
        content()
    }
}

@Composable
private fun ConfigWarning() {
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Supabase weli lama habayn. Geli SUPABASE_URL iyo SUPABASE_ANON_KEY " +
                "faylka local.properties (Phase 3). Ilaa xaligaas gal/diiwaan gelin ma shaqayn doonto.",
            style = MaterialTheme.typography.bodySmall,
            color = EgTextMuted
        )
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
fun LoginScreen(
    ui: AuthUiState,
    configured: Boolean,
    onLogin: (email: String, password: String) -> Unit,
    onResend: (email: String) -> Unit,
    onGoogle: (activityContext: android.content.Context) -> Unit,
    onGoSignUp: () -> Unit,
    onGoForgot: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val unconfirmed = ui.unconfirmedEmail
    val context = LocalContext.current

    AuthScaffold(
        title = "Soo dhawoow",
        subtitle = "Gal akoonkaaga si aad ugu biirto tartamada"
    ) {
        if (!configured) ConfigWarning()
        EgTextField(
            value = email,
            onValueChange = { email = it },
            label = "Email",
            keyboardType = KeyboardType.Email
        )
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = password,
            onValueChange = { password = it },
            label = "Password",
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeDone = { onLogin(email, password) }
        )
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            LinkText("Ma hilmaantay password-ka?", onGoForgot)
        }
        Spacer(Modifier.height(8.dp))
        FormMessage(ui.error, ui.info)
        if (unconfirmed != null) {
            LinkText("Dir email-ka xaqiijinta mar kale", onClick = { onResend(unconfirmed) })
        }
        Spacer(Modifier.height(12.dp))
        WideButton(text = "Gal", onClick = { onLogin(email, password) }, loading = ui.isLoading)
        Spacer(Modifier.height(12.dp))
        GoogleButton(onClick = { onGoogle(context) }, enabled = !ui.isLoading)
        Spacer(Modifier.height(8.dp))
        LinkText("Akoon cusub samee", onGoSignUp)
    }
}

/** "Continue with Google": dark button with the Google G, like the design. */
@Composable
private fun GoogleButton(onClick: () -> Unit, enabled: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, EgOutline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Image(painterResource(R.drawable.ic_google_g), contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = "Continue with Google",
            color = if (enabled) EgTextPrimary else EgTextMuted,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SignUpScreen(
    ui: AuthUiState,
    configured: Boolean,
    onSignUp: (name: String, username: String, email: String, password: String, confirm: String) -> Unit,
    onGoLogin: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var countryError by remember { mutableStateOf<String?>(null) }

    AuthScaffold(
        title = "Akoon cusub",
        subtitle = "Diiwaan gal si aad ugu ciyaarto oo aad u tartanto"
    ) {
        if (!configured) ConfigWarning()
        EgTextField(value = name, onValueChange = { name = it }, label = "Magacaaga oo saddex ah")
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = username,
            onValueChange = { v -> username = v.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(20) },
            label = "Username (gaar ah, a-z 0-9 _)"
        )
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = email,
            onValueChange = { email = it },
            label = "Email",
            keyboardType = KeyboardType.Email
        )
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = password,
            onValueChange = { password = it },
            label = "Password (ugu yaraan ${AppConfig.MIN_PASSWORD_LENGTH} xaraf)",
            isPassword = true
        )
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = "Ku celi password-ka",
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeDone = {
                if (com.egerony.app.core.i18n.LangState.country == null) {
                    countryError = com.egerony.app.core.i18n.translate("Dooro wadankaaga", com.egerony.app.core.i18n.LangState.lang)
                } else { countryError = null; onSignUp(name, username, email, password, confirm) }
            }
        )
        Spacer(Modifier.height(16.dp))
        com.egerony.app.core.i18n.LocaleSettings(sync = false)
        Spacer(Modifier.height(12.dp))
        FormMessage(ui.error ?: countryError, ui.info)
        Spacer(Modifier.height(12.dp))
        WideButton(
            text = "Samee akoon",
            onClick = {
                if (com.egerony.app.core.i18n.LangState.country == null) {
                    countryError = com.egerony.app.core.i18n.translate("Dooro wadankaaga", com.egerony.app.core.i18n.LangState.lang)
                } else { countryError = null; onSignUp(name, username, email, password, confirm) }
            },
            loading = ui.isLoading
        )
        Spacer(Modifier.height(8.dp))
        LinkText("Horey akoon ayaan u leeyahay. Gal", onGoLogin)
    }
}

@Composable
fun VerifyEmailScreen(
    ui: AuthUiState,
    onResend: (email: String?) -> Unit,
    onGoLogin: () -> Unit
) {
    AuthScaffold(
        title = "Fiiri email-kaaga",
        subtitle = "Waxaan u dirnay link xaqiijin ah ${ui.pendingEmail ?: "email-kaaga"}. " +
            "Guji linkiga, app-ku wuu furmi doonaa oo waad gali doontaa."
    ) {
        FormMessage(ui.error, ui.info)
        Spacer(Modifier.height(12.dp))
        WideButton(
            text = "Dir email-ka mar kale",
            onClick = { onResend(ui.pendingEmail) },
            loading = ui.isLoading
        )
        Spacer(Modifier.height(8.dp))
        LinkText("Ku laabo Gal", onGoLogin)
    }
}

@Composable
fun ForgotPasswordScreen(
    ui: AuthUiState,
    onSend: (email: String) -> Unit,
    onGoLogin: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }

    AuthScaffold(
        title = "Password-ka dib u deji",
        subtitle = "Geli email-kaaga, waxaan kuu soo diri doonaa link."
    ) {
        EgTextField(
            value = email,
            onValueChange = { email = it },
            label = "Email",
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
            onImeDone = { onSend(email) }
        )
        Spacer(Modifier.height(12.dp))
        FormMessage(ui.error, ui.info)
        Spacer(Modifier.height(12.dp))
        WideButton(text = "Dir link", onClick = { onSend(email) }, loading = ui.isLoading)
        Spacer(Modifier.height(8.dp))
        LinkText("Ku laabo Gal", onGoLogin)
    }
}

@Composable
fun ResetPasswordScreen(
    ui: AuthUiState,
    onSubmit: (password: String, confirm: String) -> Unit,
    onCancel: () -> Unit
) {
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }

    AuthScaffold(
        title = "Password cusub",
        subtitle = "Dooro password cusub oo ammaan ah."
    ) {
        EgTextField(
            value = password,
            onValueChange = { password = it },
            label = "Password cusub",
            isPassword = true
        )
        Spacer(Modifier.height(12.dp))
        EgTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = "Ku celi password-ka",
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeDone = { onSubmit(password, confirm) }
        )
        Spacer(Modifier.height(12.dp))
        FormMessage(ui.error, ui.info)
        Spacer(Modifier.height(12.dp))
        WideButton(text = "Kaydi", onClick = { onSubmit(password, confirm) }, loading = ui.isLoading)
        Spacer(Modifier.height(8.dp))
        LinkText("Jooji", onCancel)
    }
}
