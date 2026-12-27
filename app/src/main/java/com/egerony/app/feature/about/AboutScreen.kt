package com.egerony.app.feature.about

import android.content.Context
import androidx.compose.foundation.clickable
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.egerony.app.core.util.ErrorLog
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.egerony.app.KoobkitApplication
import com.egerony.app.data.update.UpdateResult
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgLogo
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.WideButton

private fun appVersion(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "-"
} catch (_: Exception) {
    "-"
}

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "Lama furi karo app-kan.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun BrandHeader(subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EgLogo(size = 96.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = EgTextPrimary)) { append(AboutInfo.APP_NAME_FIRST) }
                withStyle(SpanStyle(color = EgGreen)) { append(AboutInfo.APP_NAME_SECOND) }
            },
            fontSize = 40.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.titleSmall,
            color = EgTextPrimary,
            fontStyle = FontStyle.Italic,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmojiCircle(emoji: String) {
    Box(
        modifier = Modifier.size(44.dp).background(EgGreen.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center
    ) { Text(text = emoji, fontSize = 22.sp) }
}

@Composable
private fun Footer() {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = EgTextPrimary, fontWeight = FontWeight.Bold)) { append("Koobkit") }
            withStyle(SpanStyle(color = EgGreen)) { append("  \u2013  ${AboutInfo.FOOTER}") }
        },
        style = MaterialTheme.typography.titleSmall,
        fontStyle = FontStyle.Italic,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
    )
}

/** Menu > About. All texts come from [AboutInfo]. */
@Composable
fun AboutScreen(onBack: () -> Unit, modifier: Modifier = Modifier, onOpenWhatsNew: () -> Unit = {}) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "About", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BrandHeader(AboutInfo.TAGLINE)

            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    EmojiCircle("\u2139\uFE0F")
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Ku saabsan Koobkit",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary
                        )
                        Text(
                            text = AboutInfo.ABOUT_TEXT,
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiCircle("\uD83D\uDCE6")
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Nooca App-ka", style = MaterialTheme.typography.titleSmall, color = EgTextPrimary)
                        Text(
                            "Version ${appVersion(context)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                    EmojiCircle("\uD83E\uDD16")
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Android", style = MaterialTheme.typography.titleSmall, color = EgTextPrimary)
                        Text(
                            "App Android ah",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                }
            }

            val updateScope = rememberCoroutineScope()
            val updateChecker = remember { (context.applicationContext as KoobkitApplication).container.updateChecker }
            var checkingUpdate by remember { mutableStateOf(false) }
            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiCircle("\uD83D\uDD04")
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cusboonaysiin", style = MaterialTheme.typography.titleSmall, color = EgTextPrimary)
                        Text(
                            "Hubi haddii version cusub jiro",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                WideButton(
                    text = "Hubi cusboonaysiin",
                    loading = checkingUpdate,
                    onClick = {
                        updateScope.launch {
                            checkingUpdate = true
                            val result = updateChecker.check(force = true)
                            checkingUpdate = false
                            when (result) {
                                UpdateResult.UpToDate -> Toast.makeText(
                                    context, "Waxaad haysataa version-ka ugu dambeeya (${updateChecker.currentVersion()}).",
                                    Toast.LENGTH_LONG
                                ).show()
                                UpdateResult.Failed -> Toast.makeText(
                                    context, "Lama hubin karo hadda. Hubi internet-ka.", Toast.LENGTH_LONG
                                ).show()
                                else -> Unit // a newer version: the dialog opens by itself
                            }
                        }
                    }
                )
            }

            SupportDetailsCard()
            EgCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "\u2B50  Astaamaha Muhiimka ah",
                    style = MaterialTheme.typography.titleMedium,
                    color = EgTextPrimary
                )
                Spacer(Modifier.height(8.dp))
                AboutInfo.FEATURES.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        pair.forEach { (emoji, label) ->
                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(text = emoji, fontSize = 18.sp)
                                Spacer(Modifier.width(8.dp))
                                Text(text = label, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            // "Waxa cusub": tap to open the full list on its own page (back arrow at the top left)
            EgCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenWhatsNew) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "\uD83C\uDD95  Waxa cusub",
                            style = MaterialTheme.typography.titleMedium,
                            color = EgTextPrimary
                        )
                        AboutInfo.WHATS_NEW.firstOrNull()?.let { latest ->
                            Text(
                                text = latest,
                                style = MaterialTheme.typography.bodySmall,
                                color = EgTextMuted,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    Text(text = "\u203A", fontSize = 30.sp, color = EgTextMuted, modifier = Modifier.padding(start = 8.dp))
                }
            }

            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiCircle("\uD83D\uDCBB")
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Horumariyaha", style = MaterialTheme.typography.titleSmall, color = EgTextPrimary)
                        Text(AboutInfo.DEVELOPER, style = MaterialTheme.typography.bodyMedium, color = EgTextPrimary)
                        Text(
                            AboutInfo.DEVELOPER_SLOGAN,
                            style = MaterialTheme.typography.bodySmall,
                            color = EgTextMuted,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
            }
            Footer()
        }
    }
}

/** Menu > Contact. Phone, WhatsApp and e-mail come from [AboutInfo]. */
@Composable
fun ContactScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Contact", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BrandHeader("Nala soo xiriir")
            Text(
                text = "Haddii aad qabto su'aal, talo ama caawimo, nala soo xiriir siyaabahan hoose.",
                style = MaterialTheme.typography.bodyMedium,
                color = EgTextMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            ContactCard(
                emoji = "\uD83D\uDCAC",
                title = "WhatsApp",
                subtitle = "Nala soo xiriir WhatsApp-ka",
                button = "Fur WhatsApp",
                onClick = { open(context, Intent(Intent.ACTION_VIEW, Uri.parse(AboutInfo.WHATSAPP_URL))) }
            )
            ContactCard(
                emoji = "\uD83D\uDCDE",
                title = "Phone Number",
                subtitle = AboutInfo.PHONE_DISPLAY,
                button = "Wac Now",
                onClick = { open(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${AboutInfo.PHONE_DIAL}"))) }
            )
            ContactCard(
                emoji = "\u2709\uFE0F",
                title = "Email",
                subtitle = AboutInfo.EMAIL,
                button = "Email Dir",
                onClick = { open(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${AboutInfo.EMAIL}"))) }
            )

            EgCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiCircle("\uD83C\uDFA7")
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Taageero", style = MaterialTheme.typography.titleSmall, color = EgGreen)
                        Text(
                            "Kooxdayada taageerada way kuu diyaar tahay.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EgTextMuted
                        )
                    }
                }
            }
            Footer()
        }
    }
}

@Composable
private fun ContactCard(emoji: String, title: String, subtitle: String, button: String, onClick: () -> Unit) {
    EgCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiCircle(emoji)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = EgTextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        WideButton(text = button, onClick = onClick)
    }
}

/** The last technical errors, for support: tap to open, "Koobi" puts them on the clipboard so they can be sent. */
@Composable
private fun SupportDetailsCard() {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    EgCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "\uD83D\uDEE0\uFE0F  Faahfaahinta farsamada (taageero)",
                style = MaterialTheme.typography.titleSmall,
                color = EgTextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(text = if (open) "\u25B4" else "\u25BE", color = EgTextMuted)
        }
        if (open) {
            val text = ErrorLog.text()
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (text.isBlank()) "Wax khalad ah lama diiwaangelin." else text,
                style = MaterialTheme.typography.bodySmall,
                color = EgTextMuted
            )
            Spacer(Modifier.height(8.dp))
            WideButton(text = "\uD83D\uDCE4 Dir qaladka", onClick = { shareErrorReport(context, text) })
            if (text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                WideButton(
                    text = "Koobi faahfaahinta",
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Koobkit", text))
                        Toast.makeText(context, "La koobiyeeyay", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}


/** Opens the share sheet (WhatsApp, Telegram...) with app version, phone, the last crash and the last technical errors. */
private fun shareErrorReport(context: Context, log: String) {
    val crash = try { com.egerony.app.core.util.CrashReporter.pending(context) } catch (_: Throwable) { null }
    val body = buildString {
        append("Koobkit ").append(com.egerony.app.BuildConfig.VERSION_NAME)
        append(" | Android ").append(android.os.Build.VERSION.RELEASE)
        append(" | ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append('\n')
        if (!crash.isNullOrBlank()) append("\n--- Crash-kii ugu dambeeyay ---\n").append(crash.take(4000)).append('\n')
        append("\n--- Qaladaadka ---\n").append(if (log.isBlank()) "(wax lama diiwaangelin)" else log)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Koobkit qalad")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(Intent.createChooser(send, "Dir qaladka").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
        Toast.makeText(context, "Ma furmin", Toast.LENGTH_SHORT).show()
    }
}
