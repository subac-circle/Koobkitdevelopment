package com.egerony.app.feature.report

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.sqrt

/** User setting (About / Report page): shake the phone to open "Report an Issue". On by default. */
object ShakePrefs {
    private const val FILE = "koobkit_prefs"
    private const val KEY = "shake_to_report"
    fun enabled(context: Context): Boolean =
        try { context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, true) } catch (_: Throwable) { true }

    fun set(context: Context, on: Boolean) {
        try { context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply() } catch (_: Throwable) { }
    }
}

/**
 * Calls [onShake] when the phone is shaken TWICE in a row (each shake = two strong jolts), only while the app is visible.
 * Triggers once (3 s cooldown). Uses the accelerometer only: no permission needed.
 */
@Composable
fun ShakeToReport(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by rememberUpdatedState(onShake)
    DisposableEffect(enabled, lifecycle) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!enabled || manager == null || sensor == null) return@DisposableEffect onDispose { }
        val listener = object : SensorEventListener {
            // a "shake" = two strong jolts within 0.9 s. The report opens only after TWO shakes, one after the other (within 3 s).
            private var firstJolt = 0L
            private var firstShakeAt = 0L
            private var lastTrigger = 0L
            override fun onSensorChanged(e: SensorEvent) {
                val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / SensorManager.GRAVITY_EARTH
                if (g < 2.7f) return
                val now = System.currentTimeMillis()
                if (now - lastTrigger < 3_000L) return
                if (firstJolt != 0L && now - firstJolt in 150L..900L) {
                    firstJolt = 0L
                    // one complete shake
                    if (firstShakeAt != 0L && now - firstShakeAt in 500L..3_000L) {
                        firstShakeAt = 0L
                        lastTrigger = now
                        current()
                    } else if (firstShakeAt == 0L || now - firstShakeAt > 3_000L) {
                        firstShakeAt = now
                    }
                } else if (firstJolt == 0L || now - firstJolt > 900L) {
                    firstJolt = now
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                Lifecycle.Event.ON_PAUSE -> manager.unregisterListener(listener)
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            lifecycle.removeObserver(observer)
            manager.unregisterListener(listener)
        }
    }
}
