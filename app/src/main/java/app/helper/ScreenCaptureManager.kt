package app.helper

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.WindowManager
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Один VirtualDisplay на сессию (требование Android 14+); поверхность подключается только на время кадра. */
class ScreenCaptureManager(private val projection: MediaProjection, private val wm: WindowManager, private val dpi: Int) {
    private val display = wm.currentWindowMetrics.bounds.let {
        projection.createVirtualDisplay("capture", it.width(), it.height(), dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null)
    }

    suspend fun capture(maxSide: Int): String {
        val b = wm.currentWindowMetrics.bounds
        val reader = ImageReader.newInstance(b.width(), b.height(), PixelFormat.RGBA_8888, 2)
        try {
            display.resize(b.width(), b.height(), dpi)
            val bmp = withTimeoutOrNull(4000) {
                suspendCancellableCoroutine<Bitmap> { cont ->
                    reader.setOnImageAvailableListener({ r ->
                        r.acquireLatestImage()?.use { img ->
                            if (!cont.isActive) return@use
                            val p = img.planes[0]
                            val full = Bitmap.createBitmap(p.rowStride / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                            full.copyPixelsFromBuffer(p.buffer)
                            cont.resume(Bitmap.createBitmap(full, 0, 0, img.width, img.height))
                        }
                    }, Handler(Looper.getMainLooper()))
                    display.surface = reader.surface
                }
            } ?: throw IOException("Не удалось получить кадр. Повторите.")
            val small = Bitmap.createScaledBitmap(bmp, 32, 32, true)
            if ((0 until 1024).all { small.getPixel(it % 32, it / 32) and 0xF0F0F0 == 0 })
                throw IOException("Экран чёрный: возможно, он защищён от захвата.")
            val k = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
            val out = ByteArrayOutputStream()
            Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
                .compress(Bitmap.CompressFormat.JPEG, 85, out)
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally { display.surface = null; reader.close() }
    }

    fun release() { display.release(); projection.stop() }
}
