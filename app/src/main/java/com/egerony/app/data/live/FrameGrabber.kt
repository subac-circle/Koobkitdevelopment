package com.egerony.app.data.live

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import livekit.org.webrtc.VideoFrame
import livekit.org.webrtc.VideoSink
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/** Takes ONE picture (JPEG) from a live video track, without touching the screen. null = no frame arrived in time. */
object FrameGrabber {
    suspend fun grab(track: VideoTrack, timeoutMs: Long = 3_500L): ByteArray? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine<ByteArray?> { cont ->
            val sink = object : VideoSink {
                @Volatile private var done = false
                override fun onFrame(frame: VideoFrame) {
                    if (done) return
                    done = true
                    val jpeg = try { toJpeg(frame) } catch (_: Throwable) { null }
                    try { track.removeRenderer(this) } catch (_: Throwable) { }
                    if (cont.isActive) cont.resume(jpeg)
                }
            }
            try { track.addRenderer(sink) } catch (_: Throwable) { if (cont.isActive) cont.resume(null) }
            cont.invokeOnCancellation { try { track.removeRenderer(sink) } catch (_: Throwable) { } }
        }
    }

    private fun toJpeg(frame: VideoFrame): ByteArray? {
        val i420 = frame.buffer.toI420() ?: return null
        try {
            val w = i420.width
            val h = i420.height
            val nv21 = ByteArray(w * h * 3 / 2)
            val y = i420.dataY
            val u = i420.dataU
            val v = i420.dataV
            for (row in 0 until h) {
                y.position(row * i420.strideY)
                y.get(nv21, row * w, w)
            }
            var o = w * h
            for (row in 0 until h / 2) {
                for (col in 0 until w / 2) {
                    nv21[o++] = v.get(row * i420.strideV + col)
                    nv21[o++] = u.get(row * i420.strideU + col)
                }
            }
            val out = ByteArrayOutputStream()
            YuvImage(nv21, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), 88, out)
            var bytes = out.toByteArray()
            if (frame.rotation != 0) {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(frame.rotation.toFloat()) }, true)
                val o2 = ByteArrayOutputStream()
                rotated.compress(Bitmap.CompressFormat.JPEG, 88, o2)
                bytes = o2.toByteArray()
            }
            return bytes
        } finally {
            i420.release()
        }
    }
}
