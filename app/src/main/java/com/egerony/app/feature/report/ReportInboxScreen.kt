package com.egerony.app.feature.report

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.util.formatDateTime
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.report.IssueMedia
import com.egerony.app.data.report.IssueReport
import kotlinx.coroutines.launch

/** Owner / staff: the reports sent by users (newest first), with their screenshots / video. Mark done or reopen. */
@Composable
fun ReportInboxScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as KoobkitApplication).container.reportRepository
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<IssueReport>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    var onlyOpen by remember { mutableStateOf(true) }

    LaunchedEffect(retry, onlyOpen) {
        loading = true; error = null
        try { items = repo.list(if (onlyOpen) "open" else null) } catch (e: Exception) { error = e.toUserMessage() }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        KkTopBar(title = "Warbixinnada", onBack = onBack)
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (onlyOpen) "\uD83D\uDFE2 Furan kaliya (taabo: dhammaan)" else "\u26AA Dhammaan (taabo: furan kaliya)",
                color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(EgSurface)
                    .clickable { onlyOpen = !onlyOpen }.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        if (loading || error != null) {
            LoadingOrError(loading = loading, error = error, onRetry = { retry++ })
        } else if (items.isEmpty()) {
            Text("Warbixin ma jirto.", color = EgTextMuted, modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items, key = { it.id }) { r ->
                    ReportCard(r, onToggle = {
                        scope.launch {
                            try { repo.setDone(r.id, r.status != "done"); retry++ }
                            catch (e: Exception) { Toast.makeText(context, e.toUserMessage(), Toast.LENGTH_LONG).show() }
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun ReportCard(r: IssueReport, onToggle: () -> Unit) {
    KkCard {
        Text(r.title, color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        Text(
            "${r.userName ?: "-"} \u2022 ${r.createdAt?.let { formatDateTime(it) } ?: ""}",
            color = EgGreen, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
        )
        Text("v${r.appVersion ?: "-"} \u2022 ${r.device ?: "-"}", color = EgTextMuted, fontSize = 11.sp)
        Text(r.body, color = EgTextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        r.media.forEach { m -> Spacer(Modifier.height(8.dp)); MediaView(m) }
        Spacer(Modifier.height(10.dp))
        WideButton(text = if (r.status == "done") "\u21A9 Dib u fur" else "\u2714 Ku calaamadee dhammaystiran", onClick = onToggle)
    }
}

@Composable
private fun MediaView(m: IssueMedia) {
    val context = LocalContext.current
    val repo = (context.applicationContext as KoobkitApplication).container.reportRepository
    val scope = rememberCoroutineScope()
    if (m.kind == "video") {
        WideButton(text = "\uD83C\uDFAC Daawo muuqaalka", onClick = {
            scope.launch {
                try {
                    val url = repo.signedUrl(m.path)
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) { Toast.makeText(context, e.toUserMessage(), Toast.LENGTH_LONG).show() }
            }
        })
        return
    }
    var bmp by remember(m.path) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(m.path) {
        runCatching { repo.bytes(m.path) }.onSuccess { b ->
            bmp = BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap()
        }
    }
    bmp?.let {
        Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
    } ?: Text("...", color = EgTextMuted)
}
