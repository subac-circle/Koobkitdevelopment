package com.egerony.app.feature.posters

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.egerony.app.data.stats.ResultDetails
import com.egerony.app.data.stats.gameName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val W = 1080
private const val H = 1350

private fun fcGame(game: String) = game.uppercase().contains("FC")
private fun efGame(game: String) = game.uppercase().contains("EFOOTBALL")

private suspend fun loadAvatar(ctx: Context, url: String?): Bitmap? {
    if (url.isNullOrBlank()) return null
    return try {
        val req = ImageRequest.Builder(ctx).data(url).allowHardware(false).size(360).build()
        (ctx.imageLoader.execute(req) as? SuccessResult)?.drawable?.toBitmap()
    } catch (_: Throwable) { null }
}

/**
 * Draws a branded 1080x1350 picture of a FINISHED tournament (final result, winner, prize, viewers, watch time)
 * in the same colours as the poster (FC Mobile green, eFootball blue/red) and opens the share sheet.
 * Only public things are drawn: names, profile pictures, score, prize and public counters.
 */
suspend fun shareTournamentResultImage(ctx: Context, r: ResultDetails) {
    val f = r.finalMatch
    val homeBmp = loadAvatar(ctx, f.homePhoto)
    val awayBmp = loadAvatar(ctx, f.awayPhoto)
    val file = withContext(Dispatchers.Default) {
        val fc = fcGame(r.game); val ef = efGame(r.game)
        val accent = when { fc -> AColor.parseColor("#22E04A"); ef -> AColor.parseColor("#FFE600"); else -> AColor.parseColor("#F5B301") }
        val homeRing = when { fc -> AColor.parseColor("#22E04A"); ef -> AColor.parseColor("#2D8CFF"); else -> AColor.parseColor("#F5B301") }
        val awayRing = when { fc -> AColor.parseColor("#22E04A"); ef -> AColor.parseColor("#E5242B"); else -> AColor.parseColor("#F5B301") }
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        // background
        val dark = when { fc -> "#04170A"; ef -> "#0A0F1E"; else -> "#17130A" }
        cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), AColor.parseColor(dark), AColor.BLACK, Shader.TileMode.CLAMP)
        })
        if (ef) {
            cv.drawCircle(0f, 560f, 620f, Paint().apply { shader = RadialGradient(0f, 560f, 620f, AColor.argb(110, 45, 140, 255), AColor.TRANSPARENT, Shader.TileMode.CLAMP) })
            cv.drawCircle(W.toFloat(), 560f, 620f, Paint().apply { shader = RadialGradient(W.toFloat(), 560f, 620f, AColor.argb(110, 229, 36, 43), AColor.TRANSPARENT, Shader.TileMode.CLAMP) })
        } else {
            cv.drawCircle(W / 2f, 520f, 700f, Paint().apply { shader = RadialGradient(W / 2f, 520f, 700f, AColor.argb(90, AColor.red(accent), AColor.green(accent), AColor.blue(accent)), AColor.TRANSPARENT, Shader.TileMode.CLAMP) })
        }
        cv.drawRoundRect(36f, 36f, W - 36f, H - 36f, 52f, 52f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = accent })

        fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = true, maxW: Float = W - 160f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            var t = s
            while (p.measureText(t) > maxW && p.textSize > 24f) p.textSize -= 3f
            if (p.measureText(t) > maxW) t = t.take(16) + "\u2026"
            cv.drawText(t, x, y, p)
        }
        fun avatar(b: Bitmap?, name: String, cx: Float, cy: Float, rad: Float, ring: Int, won: Boolean) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = if (won) 14f else 8f; color = if (won) AColor.parseColor("#FFD54A") else ring }
            val clip = Path().apply { addCircle(cx, cy, rad, Path.Direction.CW) }
            cv.save(); cv.clipPath(clip)
            if (b != null) {
                val side = minOf(b.width, b.height)
                val src = android.graphics.Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2)
                cv.drawBitmap(b, src, android.graphics.RectF(cx - rad, cy - rad, cx + rad, cy + rad), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                cv.drawCircle(cx, cy, rad, Paint().apply { color = AColor.parseColor("#22262E") })
            }
            cv.restore()
            if (b == null) text(name.firstOrNull()?.uppercase() ?: "?", cx, cy + rad * 0.32f, rad * 0.95f, ring)
            cv.drawCircle(cx, cy, rad, ringPaint)
        }

        text("KOOBKIT", W / 2f, 140f, 60f, accent)
        text(gameName(r.game).uppercase(), W / 2f, 205f, 38f, AColor.LTGRAY, false)
        text(r.name, W / 2f, 290f, 70f, AColor.WHITE)
        text("FINAL RESULT", W / 2f, 350f, 36f, accent)

        val homeName = f.homeName ?: "A"; val awayName = f.awayName ?: "B"
        val homeWon = !f.winnerName.isNullOrBlank() && f.winnerName == f.homeName
        val awayWon = !f.winnerName.isNullOrBlank() && f.winnerName == f.awayName
        avatar(homeBmp, homeName, 250f, 580f, 130f, homeRing, homeWon)
        avatar(awayBmp, awayName, 830f, 580f, 130f, awayRing, awayWon)
        text("${f.homeScore ?: 0} - ${f.awayScore ?: 0}", W / 2f, 625f, 130f, AColor.WHITE, true, 330f)
        text(homeName, 250f, 790f, 48f, AColor.WHITE, true, 400f)
        text(awayName, 830f, 790f, 48f, AColor.WHITE, true, 400f)
        if (homeWon) text("WINNER", 250f, 845f, 34f, AColor.parseColor("#FFD54A"))
        if (awayWon) text("WINNER", 830f, 845f, 34f, AColor.parseColor("#FFD54A"))

        val prize = when {
            !r.prizeText.isNullOrBlank() && r.prizeText.trim() != "$0" -> r.prizeText
            r.prizeCents > 0 -> "%s %.2f".format(r.currency, r.prizeCents / 100.0)
            else -> null
        }
        if (prize != null) {
            text("PRIZE", W / 2f, 935f, 32f, AColor.LTGRAY, false)
            text(prize, W / 2f, 1000f, 66f, AColor.parseColor("#FFD54A"))
        }

        // public numbers
        val stats = listOf(
            r.viewers.toString() to "VIEWERS", r.watchMinutes.toString() to "WATCH MIN",
            r.joined.toString() to "PLAYERS", r.goalsTotal.toString() to "GOALS"
        )
        val colW = (W - 160f) / stats.size
        cv.drawLine(80f, 1070f, W - 80f, 1070f, Paint().apply { color = AColor.argb(70, 255, 255, 255); strokeWidth = 2f })
        stats.forEachIndexed { i, (v, l) ->
            val cx = 80f + colW * i + colW / 2f
            text(v, cx, 1150f, 62f, AColor.WHITE, true, colW - 10f)
            text(l, cx, 1198f, 26f, AColor.LTGRAY, false, colW - 10f)
        }
        r.finishedAt?.take(10)?.let { text(it, W / 2f, 1262f, 28f, AColor.GRAY, false) }
        text("koobkit.github.io/koobkit-download", W / 2f, 1306f, 30f, AColor.GRAY, false)

        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val out = File(dir, "tournament_result_${System.currentTimeMillis()}.png")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        out
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "${r.name} \u2022 ${f.winnerName ?: ""} on KoobKit")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Share Result").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
