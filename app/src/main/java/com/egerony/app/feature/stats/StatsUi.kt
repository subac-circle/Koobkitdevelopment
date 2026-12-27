package com.egerony.app.feature.stats

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.egerony.app.KoobkitApplication
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.GoldButton
import com.egerony.app.core.ui.KkCard
import com.egerony.app.data.stats.Achievement
import com.egerony.app.data.stats.Achievements
import com.egerony.app.data.stats.HeadToHead
import com.egerony.app.data.stats.ResultCard
import com.egerony.app.data.stats.gameName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun signed(n: Int?) = if (n == null) null else if (n >= 0) "+$n" else "$n"

/** Badges (earned = gold, the rest show their progress) and the win streak. [userId] null = me. */
@Composable
fun AchievementsSection(userId: String?, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    var data by remember(userId) { mutableStateOf<Achievements?>(null) }
    LaunchedEffect(userId) {
        try { data = app.container.statsRepository.achievements(userId) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
    val a = data ?: return
    KkCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("\uD83C\uDFC5 Achievements", color = EgTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${a.items.count { it.earned }}/${a.items.size}", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (a.streak >= 2 || a.bestStreak >= 3) {
            Spacer(Modifier.height(6.dp))
            Text(
                (if (a.streak >= 2) "\uD83D\uDD25 ${a.streak} Win Streak" else "") +
                    (if (a.bestStreak >= 3) (if (a.streak >= 2) "  \u2022  " else "") + "Ugu fiican: ${a.bestStreak}" else ""),
                color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold
            )
            Text("Streak-ku wuxuu eber noqonayaa marka aad ciyaar lumiso.", color = EgTextMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        a.items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { BadgeCell(it, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BadgeCell(b: Achievement, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier.border(1.dp, if (b.earned) EgGoldBorder else EgOutline, shape).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(b.emoji, fontSize = 24.sp, color = if (b.earned) EgTextPrimary else EgTextMuted.copy(alpha = 0.45f))
        Text(
            b.title, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, fontWeight = FontWeight.SemiBold,
            color = if (b.earned) EgGreen else EgTextMuted
        )
        Text(if (b.earned) "\u2705" else "${b.progress}/${b.target}", fontSize = 10.sp, color = EgTextMuted)
    }
}

/** "Khalid vs Yaxye": only shown when we already played each other. */
@Composable
fun HeadToHeadCard(otherId: String, modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as KoobkitApplication
    var h by remember(otherId) { mutableStateOf<HeadToHead?>(null) }
    LaunchedEffect(otherId) {
        try { h = app.container.statsRepository.headToHead(otherId) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
    val x = h ?: return
    if (x.matches == 0) return
    KkCard(modifier = modifier.fillMaxWidth()) {
        Text("\u2694\uFE0F Head-to-Head", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text("${x.meName} vs ${x.oppName}", color = EgTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            H2hNum(x.matches, "Matches")
            H2hNum(x.myWins, x.meName.ifBlank { "Adiga" })
            H2hNum(x.oppWins, x.oppName.ifBlank { "Isaga" })
        }
        x.last?.let { l ->
            Spacer(Modifier.height(8.dp))
            Text(
                "Ugu dambeyntii: " + (if (l.my != null && l.opp != null) "${l.my}-${l.opp} " else "") + (if (l.won == true) "(waad ku guuleysatay)" else "(waad lumisay)"),
                color = EgTextMuted, fontSize = 12.sp
            )
        }
        x.best?.let { b -> Text("Natiijadaada ugu fiican: ${b.my}-${b.opp}", color = EgTextMuted, fontSize = 12.sp) }
        if (x.recent.size > 1) {
            Text(
                "Ugu dambeeyay: " + x.recent.joinToString("  ") { r -> (if (r.won == true) "\u2705" else "\u274C") + (if (r.my != null && r.opp != null) " ${r.my}-${r.opp}" else "") },
                color = EgTextMuted, fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun H2hNum(n: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(n.toString(), color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = EgTextMuted, fontSize = 11.sp, maxLines = 1)
    }
}

/** Result card of a finished match: winner, score, rating, MVP, and "Share Result" (a branded image). */
@Composable
fun ResultCardDialog(matchId: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as KoobkitApplication
    var card by remember(matchId) { mutableStateOf<ResultCard?>(null) }
    var failed by remember(matchId) { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    LaunchedEffect(matchId) {
        try {
            val c = app.container.statsRepository.resultCard(matchId)
            if (c == null) failed = true else card = c
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EgSurface,
        title = { Text("\uD83C\uDFC6 Result", color = EgTextPrimary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val c = card
                when {
                    c != null -> {
                        Text(gameName(c.game) + (c.tournamentName?.let { " \u2022 $it" } ?: ""), color = EgTextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("\uD83C\uDFC6 ${c.winner.name}", color = EgGreen, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Winner", color = EgTextMuted, fontSize = 12.sp)
                        if (!c.forfeit && c.winner.score != null && c.loser.score != null) {
                            Text("${c.winner.score} \u2014 ${c.loser.score}", color = EgTextPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                        } else {
                            Text("Forfeit / natiijo lama qorin", color = EgTextMuted, fontSize = 13.sp)
                        }
                        signed(c.winner.delta)?.let { Text("$it Rating", color = EgSuccess, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                        if (c.winner.streak >= 3) Text("\uD83D\uDD25 ${c.winner.streak} Win Streak", color = EgGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("${c.loser.name}: " + (signed(c.loser.delta)?.let { "$it Rating" } ?: "Rating lama beddelin"), color = EgTextMuted, fontSize = 12.sp)
                        c.mvp?.let { m ->
                            Spacer(Modifier.height(12.dp))
                            Text("\uD83C\uDFC6 MVP", color = EgGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(m.name, color = EgTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(
                                m.reason + (m.score?.let { " \u2022 $it" } ?: "") + (signed(m.delta)?.let { " \u2022 $it Rating" } ?: ""),
                                color = EgTextMuted, fontSize = 12.sp
                            )
                        }
                    }
                    failed -> Text("Result card lama heli karo.", color = EgLiveRed, fontSize = 14.sp)
                    else -> Text("Waa la soo rarayaa...", color = EgTextMuted, fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            val c = card
            if (c != null) {
                TextButton(enabled = !sharing, onClick = {
                    sharing = true
                }) { Text(if (sharing) "..." else "Share Result", color = EgGreen) }
                if (sharing) LaunchedEffect(c) {
                    try { shareResultCard(ctx, c) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                    sharing = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Xidh", color = EgTextMuted) } }
    )
}

/** Draws the branded 1080x1350 card (no private data: only names, score, rating) and opens the share sheet. */
suspend fun shareResultCard(ctx: Context, c: ResultCard) {
    val file = withContext(Dispatchers.Default) {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), AColor.parseColor("#17130A"), AColor.BLACK, Shader.TileMode.CLAMP) }
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val gold = AColor.parseColor("#F5B301")
        val frame = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = gold; isAntiAlias = true }
        cv.drawRoundRect(40f, 40f, w - 40f, h - 40f, 48f, 48f, frame)
        fun text(s: String, y: Float, size: Float, color: Int, bold: Boolean = true) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            var t = s
            while (p.measureText(t) > w - 160 && p.textSize > 28f) p.textSize -= 4f
            if (p.measureText(t) > w - 160) t = t.take(18) + "\u2026"
            cv.drawText(t, w / 2f, y, p)
        }
        text("KOOBKIT", 150f, 64f, gold)
        text(gameName(c.game), 220f, 40f, AColor.LTGRAY, false)
        text("\uD83C\uDFC6", 420f, 140f, AColor.WHITE)
        text(c.winner.name.uppercase(), 560f, 96f, AColor.WHITE)
        text("WINNER", 630f, 44f, gold)
        if (!c.forfeit && c.winner.score != null && c.loser.score != null) {
            text("${c.winner.score} \u2014 ${c.loser.score}", 820f, 190f, gold)
        } else {
            text("FORFEIT", 820f, 110f, gold)
        }
        text("vs ${c.loser.name}", 910f, 48f, AColor.LTGRAY, false)
        signed(c.winner.delta)?.let { text("$it Rating", 1040f, 70f, AColor.parseColor("#4CD964")) }
        if (c.winner.streak >= 3) text("\uD83D\uDD25 ${c.winner.streak} Win Streak", 1120f, 52f, gold)
        text("koobkit.github.io/koobkit-download", 1250f, 34f, AColor.GRAY, false)
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "result_${c.matchId.take(8)}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        f
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "${c.winner.name} won on KoobKit")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Share Result").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
