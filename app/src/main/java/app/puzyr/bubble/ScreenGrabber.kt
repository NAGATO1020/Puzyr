package app.puzyr.bubble

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread

/**
 * Ekranın kopyasını sürekli tutar; istenince son kareyi Bitmap olarak verir.
 * Android 14+: MediaProjection izni tek kullanımlık, bu yüzden sanal ekran oturum boyunca açık kalır.
 */
class ScreenGrabber(
    private val projection: MediaProjection,
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int,
) {
    private val thread = HandlerThread("puzyr-grab").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
    private var display: VirtualDisplay? = null

    private val lock = Object()
    private var latest: Image? = null
    private var frameCounter = 0L

    @SuppressLint("WrongConstant")
    fun start(onStopped: () -> Unit) {
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { onStopped() }
        }, handler)
        reader.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            synchronized(lock) {
                latest?.close()
                latest = img
                frameCounter++
                lock.notifyAll()
            }
        }, handler)
        display = projection.createVirtualDisplay(
            "puzyr", width, height, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, handler,
        )
    }

    /** Şu anki kare sayacı; baloncuk gizlendikten sonra yeni kare beklemek için. */
    fun frameNumber(): Long = synchronized(lock) { frameCounter }

    /** [after] numarasından sonraki bir kareyi bekler (en fazla [timeoutMs]); yoksa eldeki son kareyi verir. */
    fun grab(after: Long, timeoutMs: Long = 600): Bitmap? = synchronized(lock) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (frameCounter <= after) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) break
            lock.wait(left)
        }
        latest?.let { toBitmap(it) }
    }

    private fun toBitmap(img: Image): Bitmap {
        val plane = img.planes[0]
        val pixelStride = plane.pixelStride
        val rowPadding = plane.rowStride - pixelStride * width
        val padded = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        return if (rowPadding == 0) padded
        else Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
    }

    fun stop() {
        runCatching { display?.release() }
        synchronized(lock) { latest?.close(); latest = null }
        runCatching { reader.close() }
        runCatching { projection.stop() }
        thread.quitSafely()
    }
}
