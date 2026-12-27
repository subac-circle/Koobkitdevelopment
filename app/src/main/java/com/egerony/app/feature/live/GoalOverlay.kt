package com.egerony.app.feature.live

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/**
 * The goal message ("Waxaad leedahay 2 goal") drawn on TOP of other apps (the game the player is in), like a heads-up
 * notification but never in the notification bar. Needs the "Display over other apps" permission, asked once.
 */
object GoalOverlay {
    private val handler = Handler(Looper.getMainLooper())
    private var current: TextView? = null

    fun canShow(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Call on the main thread. Returns false when the permission is missing (the caller falls back to a Toast). */
    fun show(context: Context, text: String): Boolean {
        val app = context.applicationContext
        if (!canShow(app)) return false
        return try {
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            current?.let { runCatching { wm.removeView(it) } }
            val density = app.resources.displayMetrics.density
            val view = TextView(app).apply {
                this.text = "⚽ $text"
                setTextColor(Color.BLACK)
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                val pad = (14 * density).toInt()
                setPadding(pad, pad, pad, pad)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#27E39A"))
                    cornerRadius = 18 * density
                }
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (48 * density).toInt()
            }
            wm.addView(view, lp)
            current = view
            handler.postDelayed({
                runCatching { wm.removeView(view) }
                if (current === view) current = null
            }, 4_000)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
