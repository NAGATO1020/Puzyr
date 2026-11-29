package app.puzyr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class OcrResult(val raw: String, val confidence: Int)

/**
 * Çevrimdışı Tesseract (LSTM, tessdata_best "rus").
 * Önce görüntüyü hazırlar: gri ton, küçükse büyütme, koyu zeminse ters çevirme.
 * Sadece Kiril harfleri + rakam + noktalama kabul edilir: Latin A/Y/P karışmaz.
 */
object Ocr {
    private const val LANG = "rus"
    private val CYR = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя"
    private val WHITELIST = CYR + "0123456789.,!?…-–—«»\"'():;* "

    private val lock = Mutex()
    private var api: TessBaseAPI? = null

    private fun ensureData(ctx: Context): File {
        val root = File(ctx.filesDir, "ocr")
        val f = File(root, "tessdata/$LANG.traineddata")
        val size = ctx.assets.openFd("tessdata/$LANG.traineddata").use { it.length }
        if (!f.exists() || f.length() != size) {
            f.parentFile?.mkdirs()
            ctx.assets.open("tessdata/$LANG.traineddata").use { input -> f.outputStream().use { input.copyTo(it) } }
        }
        return root
    }

    private fun engine(ctx: Context): TessBaseAPI {
        api?.let { return it }
        val root = ensureData(ctx)
        val t = TessBaseAPI()
        check(t.init(root.absolutePath, LANG, TessBaseAPI.OEM_LSTM_ONLY)) { "OCR motoru açılamadı" }
        t.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, WHITELIST)
        t.setVariable("preserve_interword_spaces", "1")
        api = t
        return t
    }

    /** Bir baloncuk/alan için [fullScreen]=false (tek blok), tüm ekran için true (otomatik düzen). */
    suspend fun read(ctx: Context, src: Bitmap, fullScreen: Boolean): OcrResult = withContext(Dispatchers.Default) {
        lock.withLock {
            val t = engine(ctx)
            val img = prepare(src)
            t.pageSegMode = if (fullScreen) TessBaseAPI.PageSegMode.PSM_AUTO else TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            t.setImage(img)
            val text = t.utF8Text.orEmpty()
            val conf = t.meanConfidence()
            t.clear()
            if (img !== src) img.recycle()
            OcrResult(text, conf)
        }
    }

    /** Gri ton + gerekirse büyütme + koyu zeminde ters çevirme. */
    fun prepare(src: Bitmap): Bitmap {
        // Yazı yüksekliği küçükse Tesseract zorlanır: kısa kenar 900 px'in altındaysa büyüt
        val scale = when {
            minOf(src.width, src.height) < 300 -> 3f
            minOf(src.width, src.height) < 900 -> 2f
            else -> 1f
        }
        val w = (src.width * scale).toInt(); val h = (src.height * scale).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val gray = ColorMatrix().apply { setSaturation(0f) }
        if (isDark(src)) {
            gray.postConcat(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))
        }
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(gray) }
        Canvas(out).apply {
            scale(scale, scale)
            drawBitmap(src, 0f, 0f, p)
        }
        return out
    }

    /**
     * Ortalama parlaklık düşükse (siyah zemin üstüne beyaz yazı) true.
     * Sadece ortadaki bölgeye bakılır (%20–%80): ekran görüntülerinin üst/alt siyah bantları
     * beyaz sayfayı "koyu" gösterip ters çevirtiyordu (ekran görüntüsü testi buldu).
     */
    private fun isDark(b: Bitmap): Boolean {
        val x = b.width / 5; val y = b.height / 5
        val mid = Bitmap.createBitmap(b, x, y, (b.width - 2 * x).coerceAtLeast(1), (b.height - 2 * y).coerceAtLeast(1))
        val small = Bitmap.createScaledBitmap(mid, 32, 32, true)
        if (mid !== b && mid !== small) mid.recycle()
        var sum = 0L
        for (y in 0 until 32) for (x in 0 until 32) {
            val c = small.getPixel(x, y)
            sum += ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        if (small !== b) small.recycle()
        return sum / 1024 < 100
    }
}
