package com.egerony.app.data.duel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import com.egerony.app.KoobkitApplication
import com.egerony.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Quick Match proof: a tiny faint camera button floats over the game. One tap = one screenshot of the screen,
 * uploaded to the app (it is NOT saved in the phone's gallery). Needs "Display over other apps" and the screen-capture
 * consent (asked once per match, from the Quick Match room).
 */
class DuelShotService : Service() {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var wm: WindowManager? = null
    private var button: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var matchId: String? = null
    private var capturing = false
    private var capW = 0
    private var capH = 0
    private var capDpi = 0
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopAll()
            ACTION_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, 0)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
                matchId = intent.getStringExtra(EXTRA_MATCH)
                if (data == null || matchId == null) { stopAll(); return START_NOT_STICKY }
                startForegroundNow()
                if (!begin(code, data)) stopAll()
            }
            else -> stopAll()
        }
        return START_NOT_STICKY
    }

    private fun startForegroundNow() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Quick Match screenshot", NotificationManager.IMPORTANCE_LOW))
        }
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DuelShotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_trophy)
            .setContentTitle("Badhanka screenshot-ka wuu shaqeynayaa")
            .setContentText("Ciyaarta dhamaadkeeda taabo badhanka yar ee shaashadda.")
            .setOngoing(true)
            .addAction(0, "Jooji", stop)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun realSize(): Triple<Int, Int, Int> {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
    }

    private fun begin(code: Int, data: Intent): Boolean {
        return try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(code, data) ?: return false
            projection = mp
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { main.post { stopAll() } }
            }, main)
            val (w, h, dpi) = realSize()
            capW = w; capH = h; capDpi = dpi
            val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            reader = r
            display = mp.createVirtualDisplay(
                "koobkit-shot", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
            )
            showButton()
            active = matchId
            // the button goes away by itself when the duel is over (or after 4 hours)
            scope.launch {
                var minutes = 0
                while (true) {
                    delay(120_000)
                    minutes += 2
                    val still = try {
                        (applicationContext as KoobkitApplication).container.duelRepository.overview().duel?.status == "ready"
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { true }
                    if (!still || minutes >= 240) { stopAll(); break }
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun showButton() {
        val manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = manager
        val tv = TextView(this).apply {
            text = "\uD83D\uDCF7"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(90, 212, 175, 55)) // faint gold
            }
            alpha = 0.45f
        }
        val size = dp(32)
        val lp = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val (w, _, _) = realSize()
            x = w - size - dp(10)
            y = dp(12)
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (dragging || kotlin.math.abs(dx) > dp(8) || kotlin.math.abs(dy) > dp(8)) {
                        dragging = true
                        lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt()
                        try { manager.updateViewLayout(tv, lp) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!dragging) capture(); true }
                else -> false
            }
        }
        try {
            manager.addView(tv, lp)
            button = tv
            params = lp
        } catch (_: Exception) {
            stopAll()
        }
    }

    /** The screen may have rotated since the capture started (portrait app, landscape game): follow it. */
    private fun ensureSize() {
        val (w, h, dpi) = realSize()
        if (w == capW && h == capH) return
        val old = reader
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        display?.resize(w, h, dpi)
        display?.surface = r.surface
        reader = r
        capW = w; capH = h; capDpi = dpi
        old?.close()
    }

    private fun capture() {
        val id = matchId ?: return
        if (capturing) return
        capturing = true
        scope.launch {
            try {
                button?.visibility = View.INVISIBLE // the button must not be in the picture
                ensureSize()
                delay(350)
                val bytes = withContext(Dispatchers.Default) { grabJpeg() }
                button?.visibility = View.VISIBLE
                if (bytes == null) {
                    toast("Screenshot lama qaadin. Isku day mar kale.")
                } else {
                    toast("\uD83D\uDCF8 Screenshot waa la kaydinayaa...")
                    (applicationContext as KoobkitApplication).container.duelRepository.uploadShot(id, bytes)
                    toast("\uD83D\uDCF8 Screenshot waa la kaydiyay. Gudbi natiijada.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast("Screenshot lama kaydin. Hubi internet-ka oo isku day mar kale.")
            } finally {
                button?.visibility = View.VISIBLE
                capturing = false
            }
        }
    }

    private suspend fun grabJpeg(): ByteArray? {
        val r = reader ?: return null
        repeat(20) {
            val img = r.acquireLatestImage()
            if (img != null) {
                try {
                    val plane = img.planes[0]
                    val rowPixels = plane.rowStride / plane.pixelStride
                    val raw = Bitmap.createBitmap(rowPixels, img.height, Bitmap.Config.ARGB_8888)
                    raw.copyPixelsFromBuffer(plane.buffer)
                    val cropped = Bitmap.createBitmap(raw, 0, 0, img.width, img.height)
                    val longSide = maxOf(cropped.width, cropped.height)
                    val scale = if (longSide > MAX_SIDE) MAX_SIDE.toFloat() / longSide else 1f
                    val out = if (scale < 1f) Bitmap.createScaledBitmap(cropped, (cropped.width * scale).toInt(), (cropped.height * scale).toInt(), true) else cropped
                    var quality = 72
                    var bytes: ByteArray
                    do {
                        val bos = ByteArrayOutputStream()
                        out.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                        bytes = bos.toByteArray()
                        quality -= 12
                    } while (bytes.size > 1_400_000 && quality > 30)
                    return bytes
                } finally {
                    img.close()
                }
            }
            delay(100)
        }
        return null
    }

    private fun toast(text: String) {
        Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
    }

    private fun stopAll() {
        active = null
        scope.cancel()
        try { button?.let { wm?.removeView(it) } } catch (_: Exception) {}
        button = null
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        display = null; reader = null; projection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (active != null) {
            active = null
            scope.cancel()
            try { button?.let { wm?.removeView(it) } } catch (_: Exception) {}
            try { display?.release() } catch (_: Exception) {}
            try { reader?.close() } catch (_: Exception) {}
            try { projection?.stop() } catch (_: Exception) {}
        }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.egerony.app.duel.START"
        private const val ACTION_STOP = "com.egerony.app.duel.STOP"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_MATCH = "match"
        private const val CHANNEL = "duel_shot_v1"
        private const val NOTIF_ID = 7713
        private const val MAX_SIDE = 1600

        /** The match the button works for right now (null = no button). */
        @Volatile var active: String? = null
            private set

        fun start(context: Context, resultCode: Int, data: Intent, matchId: String) {
            val i = Intent(context, DuelShotService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data).putExtra(EXTRA_MATCH, matchId)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DuelShotService::class.java).setAction(ACTION_STOP))
        }
    }
}
