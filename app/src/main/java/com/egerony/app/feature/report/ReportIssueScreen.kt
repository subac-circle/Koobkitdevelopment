package com.egerony.app.feature.report

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.egerony.app.BuildConfig
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.KkCard
import com.egerony.app.core.ui.KkTopBar
import com.egerony.app.core.ui.WideButton
import com.egerony.app.core.ui.WideOutlinedButton
import com.egerony.app.core.util.toUserMessage
import com.egerony.app.data.profile.AppRole
import com.egerony.app.data.report.ReportFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MAX_VIDEO_SECONDS = 120
private const val MAX_VIDEO_BYTES = 30L * 1024 * 1024

private class Picked(val uri: Uri, val isVideo: Boolean, val label: String)

/** "Report an Issue": title, description (1000), 2 screenshots OR 1 video (max 2 min), Submit. Also opened by shaking the phone. */
@Composable
fun ReportIssueScreen(onBack: () -> Unit, onOpenInbox: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as KoobkitApplication).container
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<List<Picked>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var isStaff by remember { mutableStateOf(false) }
    var shake by remember { mutableStateOf(ShakePrefs.enabled(context)) }

    LaunchedEffect(Unit) {
        val r = runCatching { container.profileRepository.getMyProfile().role }.getOrNull()
        isStaff = r == AppRole.OWNER || r == AppRole.REFEREE
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(2)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val items = withContext(Dispatchers.IO) { uris.take(2).map { describe(context, it) } }
            val videos = items.count { it.isVideo }
            when {
                videos > 0 && items.size > 1 -> Toast.makeText(context, "Dooro 2 sawir AMA 1 muuqaal, ma isku darmi karto.", Toast.LENGTH_LONG).show()
                videos == 1 && !withContext(Dispatchers.IO) { videoOk(context, items[0].uri) } ->
                    Toast.makeText(context, "Muuqaalku waa inuu ka yar yahay 2 daqiiqo iyo 30 MB.", Toast.LENGTH_LONG).show()
                else -> picked = items
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        KkTopBar(title = "Report an Issue", onBack = onBack)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // header card
            KkCard(glow = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("\u26A0\uFE0F", fontSize = 44.sp)
                    Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(52.dp).background(EgGoldBorder))
                    Column {
                        Text("Report an Issue", color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                        Text("Noo sheeg dhibaatada. Dhawaan ayaan hagaajinaa!", color = EgTextMuted, fontSize = 13.sp)
                    }
                }
            }

            if (sent) {
                KkCard(glow = true) {
                    Text("\u2705 Waad ku mahadsan tahay!", color = EgGreen, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                    Text("Warbixintaada waa la helay. Waan eegi doonnaa oo waan hagaajin doonnaa.", color = EgTextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                }
                WideButton(text = "Dib u noqo", onClick = onBack)
            } else {
                SectionTitle("\uD83D\uDCDD", "Issue Title")
                FormField(value = title, onChange = { if (it.length <= 120) title = it }, hint = "e.g. App-ku wuu xidhmaa marka aan tartan ku biirayo", single = true)

                SectionTitle("\uD83D\uDCAC", "Describe the Issue")
                FormField(
                    value = body, onChange = { if (it.length <= 1000) body = it },
                    hint = "Sharax dhibaatada si faahfaahsan.\nTusaale:\n\u2022 Maxaa dhacay?\n\u2022 Goorma ayay dhacday?\n\u2022 Maxaad filaysay inay dhacdo?",
                    single = false, counter = "${body.length} / 1000"
                )

                SectionTitle("\uD83D\uDCF7", "Screenshots or Video (Max 2 min)")
                val dash = EgGreen
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .clickable {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        }
                        .drawBehind {
                            drawRoundRect(
                                color = dash, size = Size(size.width, size.height), cornerRadius = CornerRadius(18.dp.toPx()),
                                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f)))
                            )
                        }.padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("\uD83D\uDDBC\uFE0F\u2795", fontSize = 40.sp)
                    Text("Tap to upload", color = EgTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("Add up to 2 screenshots or a video", color = EgTextMuted, fontSize = 14.sp)
                    Text("(maximum 2 minutes)", color = EgTextMuted, fontSize = 14.sp)
                }
                if (picked.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        picked.forEach { p ->
                            Box(
                                modifier = Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(12.dp))
                                    .background(EgSurface).border(1.dp, EgOutline, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (p.isVideo) Text("\uD83C\uDFAC\n${p.label}", color = EgTextPrimary, textAlign = TextAlign.Center, fontSize = 14.sp)
                                else AsyncImage(model = p.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                Text(
                                    "\u2715", color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(50))
                                        .background(EgSurface.copy(alpha = 0.85f)).clickable { picked = picked - p }.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (picked.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                error?.let { Text(it, color = androidx.compose.ui.graphics.Color(0xFFFF6B6B), fontSize = 13.sp) }

                val ready = title.trim().length >= 3 && body.trim().length >= 5
                WideButton(
                    text = "\u27A4  Submit Report", loading = sending, enabled = ready,
                    onClick = {
                        error = null
                        sending = true
                        scope.launch {
                            try {
                                val files = withContext(Dispatchers.IO) { picked.map { prepare(context, it) } }
                                container.reportRepository.submit(
                                    title.trim(), body.trim(), files, BuildConfig.VERSION_NAME,
                                    "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"
                                )
                                sent = true
                            } catch (e: Exception) {
                                error = e.toUserMessage()
                            } finally {
                                sending = false
                            }
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, EgOutline, RoundedCornerShape(18.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("\u2139\uFE0F", fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Waad ku mahadsan tahay inaad naga caawiso hagaajinta KoobKit! \uD83D\uDC9B", color = EgTextPrimary, fontSize = 14.sp)
                }
            }

            // Shake-to-Report switch
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("\uD83D\uDCF3 Shake-to-Report", color = EgTextPrimary, fontWeight = FontWeight.Bold)
                    Text("Taleefanka rid si boggan u furmo.", color = EgTextMuted, fontSize = 12.sp)
                }
                Switch(checked = shake, onCheckedChange = { shake = it; ShakePrefs.set(context, it) })
            }
            if (isStaff) WideOutlinedButton(text = "\uD83D\uDCE5 Warbixinnada la helay (staff)", onClick = onOpenInbox)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(emoji: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Text(text, color = EgTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
    }
}

@Composable
private fun FormField(value: String, onChange: (String) -> Unit, hint: String, single: Boolean, counter: String? = null) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = single,
        placeholder = { Text(hint, color = EgTextMuted) },
        modifier = Modifier.fillMaxWidth().then(if (single) Modifier else Modifier.height(190.dp)),
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        supportingText = if (counter != null) {
            { Text(counter, color = EgTextMuted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End) }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EgGreen, unfocusedBorderColor = EgGreen.copy(alpha = 0.7f),
            focusedTextColor = EgTextPrimary, unfocusedTextColor = EgTextPrimary, cursorColor = EgGreen,
            focusedContainerColor = EgSurface, unfocusedContainerColor = EgSurface
        )
    )
}

private fun describe(context: Context, uri: Uri): Picked {
    val mime = context.contentResolver.getType(uri).orEmpty()
    val isVideo = mime.startsWith("video/")
    if (!isVideo) return Picked(uri, false, "")
    val sec = videoSeconds(context, uri)
    val size = sizeOf(context, uri) / (1024 * 1024)
    return Picked(uri, true, "${sec / 60}:${(sec % 60).toString().padStart(2, '0')} \u2022 $size MB")
}

private fun videoSeconds(context: Context, uri: Uri): Int = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(context, uri)
    val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    r.release()
    (ms / 1000).toInt()
} catch (_: Throwable) { 0 }

private fun sizeOf(context: Context, uri: Uri): Long = try {
    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
} catch (_: Throwable) { 0L }

private fun videoOk(context: Context, uri: Uri): Boolean {
    val sec = videoSeconds(context, uri)
    val size = sizeOf(context, uri)
    return sec in 1..MAX_VIDEO_SECONDS && size in 1..MAX_VIDEO_BYTES
}

/** Image -> max 1600 px JPEG (small upload). Video -> the raw bytes (already checked: <= 2 min, <= 30 MB). */
private fun prepare(context: Context, p: Picked): ReportFile {
    if (p.isVideo) {
        val bytes = context.contentResolver.openInputStream(p.uri)?.use { it.readBytes() } ?: throw IllegalStateException("file")
        val mime = context.contentResolver.getType(p.uri).orEmpty()
        val ext = when {
            mime.contains("3gpp") -> "3gp"
            mime.contains("quicktime") -> "mov"
            mime.contains("webm") -> "webm"
            else -> "mp4"
        }
        return ReportFile(bytes, "video", ext)
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(p.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400) sample *= 2
    val bmp: Bitmap = context.contentResolver.openInputStream(p.uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: throw IllegalStateException("image")
    val scale = 1600f / maxOf(bmp.width, bmp.height)
    val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    val bos = ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 85, bos)
    return ReportFile(bos.toByteArray(), "image", "jpg")
}
