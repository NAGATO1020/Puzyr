package app.puzyr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.paddle.PaddleEngine
import app.puzyr.ocr.paddle.PaddlePage
import app.puzyr.ocr.paddle.PaddlePipeline
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** [paddle]: sonucu PaddleOCR mı üretti (temizleme adımları motora göre). */
data class OcrResult(val raw: String, val confidence: Int, val paddle: Boolean = false)

/** Okuma motoru. PADDLE açılamazsa Tesseract kullanılır. */
enum class Engine { PADDLE, TESSERACT }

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

    fun engine(ctx: Context): Engine =
        if (ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("ocrEngine", null) == "tesseract") Engine.TESSERACT
        else Engine.PADDLE

    fun setEngine(ctx: Context, e: Engine) =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("ocrEngine", e.name.lowercase()).apply()

    /** Görüntüdeki satırlar (PaddleOCR). */
    suspend fun paddleLines(ctx: Context, src: Bitmap): List<PaddlePipeline.Line> = withContext(Dispatchers.Default) {
        lock.withLock { PaddleEngine.pipeline(ctx).lines(PaddleEngine.image(src)) }
    }

    /**
     * Kullanıcının yüklediği model (ayarlar › "OCR modeli yükle"). Gerçek çizgi roman sayfalarıyla eğitilen model
     * depo açıkken APK'ya konmuyor (CLAUDE.md, Kararlar): Faruk dosyayı telefona kendisi kopyalar.
     */
    private fun customRoot(ctx: Context) = File(ctx.filesDir, "ocr-custom")
    private fun customFile(ctx: Context) = File(customRoot(ctx), "tessdata/$LANG.traineddata")

    /** Seçili motorun yüklü kendi modelinin boyutu (bayt), yoksa null. */
    fun customModelSize(ctx: Context): Long? =
        (if (engine(ctx) == Engine.PADDLE) PaddleEngine.customFile(ctx) else customFile(ctx)).takeIf { it.exists() }?.length()

    /** Seçilen dosyayı dener; seçili motor açabiliyorsa kendi model olarak kaydeder ve motoru yeniden kurar. */
    suspend fun installModel(ctx: Context, uri: android.net.Uri): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            if (engine(ctx) == Engine.PADDLE) return@withLock installPaddle(ctx, uri)
            val tmpRoot = File(ctx.cacheDir, "ocr-import").apply { deleteRecursively() }
            try {
                val tmp = File(tmpRoot, "tessdata/$LANG.traineddata").apply { parentFile?.mkdirs() }
                (ctx.contentResolver.openInputStream(uri) ?: error("Dosya açılamadı")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
                check(tmp.length() > 1_000_000) { "Bu bir OCR modeli değil (dosya çok küçük)" }
                val test = TessBaseAPI()
                val ok = runCatching { test.init(tmpRoot.absolutePath, LANG, TessBaseAPI.OEM_LSTM_ONLY) }.getOrDefault(false)
                runCatching { test.recycle() }
                check(ok) { "Bu dosya bir Tesseract modeli değil" }
                val dst = customFile(ctx).apply { parentFile?.mkdirs() }
                tmp.copyTo(dst, overwrite = true)
                api?.recycle(); api = null
                dst.length()
            } finally {
                tmpRoot.deleteRecursively()
            }
        }
    }

    /** PaddleOCR okuma modeli (.onnx): geçici kopyada denenir, uyuyorsa eskisinin yerine konur. */
    private fun installPaddle(ctx: Context, uri: android.net.Uri): Long {
        val tmp = File(ctx.cacheDir, "ocr-import.onnx")
        try {
            (ctx.contentResolver.openInputStream(uri) ?: error("Dosya açılamadı")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
            check(tmp.length() > 1_000_000) { "Bu bir OCR modeli değil (dosya çok küçük)" }
            runCatching { PaddleEngine.check(ctx, tmp) }.getOrElse { error("Bu dosya bir PaddleOCR okuma modeli (.onnx) değil") }
            val dst = PaddleEngine.customFile(ctx).apply { parentFile?.mkdirs() }
            // yarım kalan kopya çalışan modeli bozmasın: yanına yaz, sonra adını değiştir
            val next = File(dst.path + ".tmp")
            tmp.copyTo(next, overwrite = true)
            PaddleEngine.close()
            check(next.renameTo(dst)) { "Model kaydedilemedi" }
            return dst.length()
        } finally {
            tmp.delete()
        }
    }

    /** Seçili motorun kendi modelini sil, uygulamadaki varsayılan modele dön. */
    suspend fun removeModel(ctx: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (engine(ctx) == Engine.PADDLE) { PaddleEngine.customFile(ctx).delete(); PaddleEngine.close() }
            else { File(customRoot(ctx), "tessdata").deleteRecursively(); api?.recycle(); api = null }
        }
    }

    private fun tesseract(ctx: Context): TessBaseAPI {
        api?.let { return it }
        val t = TessBaseAPI()
        // önce kendi model; açılmazsa (bozuk dosya) uygulamadaki varsayılan model
        val custom = customFile(ctx).exists() &&
            runCatching { t.init(customRoot(ctx).absolutePath, LANG, TessBaseAPI.OEM_LSTM_ONLY) }.getOrDefault(false)
        if (!custom) check(t.init(ensureData(ctx).absolutePath, LANG, TessBaseAPI.OEM_LSTM_ONLY)) { "OCR motoru açılamadı" }
        t.setVariable(TessBaseAPI.VAR_CHAR_WHITELIST, WHITELIST)
        t.setVariable("preserve_interword_spaces", "1")
        api = t
        return t
    }

    /**
     * Tüm ekran okuma ayarları. Ekran görüntüsü testiyle seçildi (docs/tasarim.md, 0.9): dağınık yazı
     * modu (PSM 11) + en az 2x büyütme; sonra [cleanFull]. Kenar kırpma denendi, kötüleştirdi (kapalı).
     * samples/SamplesTest.APP bunlarla aynı tutulur.
     */
    const val FULL_PSM = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
    const val FULL_TRIM = false
    const val FULL_MIN_SCALE = 2f

    /** Bir baloncuk/alan için [fullScreen]=false (tek blok), tüm ekran için true (dağınık yazı). */
    suspend fun read(ctx: Context, src: Bitmap, fullScreen: Boolean): OcrResult =
        if (engine(ctx) == Engine.PADDLE) withFallback({ readPaddle(ctx, src, fullScreen) }, { readTesseract(ctx, src, fullScreen) })
        else readTesseract(ctx, src, fullScreen)

    /** Alan: satırları bul ve oku; hiç satır bulunamazsa alanın tamamı tek satır. Tüm sayfa: baloncuk baloncuk. */
    private suspend fun readPaddle(ctx: Context, src: Bitmap, fullScreen: Boolean): OcrResult = withContext(Dispatchers.Default) {
        withContext(Dispatchers.IO) { runCatching { Dictionary.load(ctx) } }
        lock.withLock {
            val p = PaddleEngine.pipeline(ctx)
            val img = PaddleEngine.image(src)
            var lines = p.lines(img)
            if (lines.isEmpty() && !fullScreen) lines = listOfNotNull(PaddlePage.areaFallback(p.line(img)))
            val raw = if (fullScreen) PaddlePage.balloons(lines) { Dictionary.known(it) }.joinToString("\n") { it.second.first }
            else lines.joinToString("\n") { it.text }
            val confidence = if (lines.isEmpty()) 0 else (lines.map { it.confidence }.average() * 100).toInt()
            OcrResult(raw, confidence, paddle = true)
        }
    }

    /** Doğrudan Tesseract (yedek yol PaddleOCR'ı yeniden denemesin). */
    internal suspend fun readTesseract(ctx: Context, src: Bitmap, fullScreen: Boolean): OcrResult = withContext(Dispatchers.Default) {
        lock.withLock {
            val t = tesseract(ctx)
            val base = if (fullScreen && FULL_TRIM) trim(src) else src
            val img = prepare(base, if (fullScreen) FULL_MIN_SCALE else 1f)
            if (base !== src && base !== img) base.recycle()
            t.pageSegMode = if (fullScreen) FULL_PSM else TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            t.setImage(img)
            val text = t.utF8Text.orEmpty()
            val conf = t.meanConfidence()
            t.clear()
            if (img !== src) img.recycle()
            OcrResult(text, conf)
        }
    }

    /**
     * Tüm ekran okumasının sonrası: sözlükte karşılığı olmayan satırları (çizim, doku, efekt) at, temizle,
     * tek harf karışıklıklarını sözlükle düzelt. Sözlük yüklü değilse sadece temizler.
     */
    fun cleanFull(raw: String): String {
        if (!Dictionary.ready) return TextCleaner.clean(raw)
        val known: (String) -> Boolean = { Dictionary.known(it) }
        return PageText.correct(TextCleaner.clean(PageText.keepRussianLines(raw, known)), known)
    }

    /** [read] sonucunu temizler. PaddleOCR'da sözlük düzeltmesi yok (ölçümde puanı düşürdü). */
    fun clean(o: OcrResult, fullScreen: Boolean): String = when {
        o.paddle -> if (fullScreen) o.raw else TextCleaner.clean(o.raw)
        fullScreen -> cleanFull(o.raw)
        else -> cleanBlock(o.raw)
    }

    /** Baloncuk/elle seçilen alan: temizle + sözlükle tek harf düzeltmesi. */
    fun cleanBlock(raw: String): String {
        val s = TextCleaner.clean(raw)
        if (!Dictionary.ready) return s
        return PageText.correct(s) { Dictionary.known(it) }
    }

    /** Kenarlardaki siyah bantları (durum çubuğu, sayfa dışı) kırpar. */
    private fun trim(src: Bitmap): Bitmap {
        // hız için küçük kopyada bul, sonra asıl görüntüde kes
        val f = maxOf(1, maxOf(src.width, src.height) / 800)
        val sw = (src.width / f).coerceAtLeast(1); val sh = (src.height / f).coerceAtLeast(1)
        val small = if (f == 1) src else Bitmap.createScaledBitmap(src, sw, sh, false)
        val px = IntArray(sw * sh); small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== src) small.recycle()
        val lum = IntArray(px.size) { i -> val c = px[i]; ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000 }
        val (l, t, r, b) = PageText.trimDark(lum, sw, sh).toList()
        val x0 = l * f; val y0 = t * f
        val x1 = minOf(src.width, r * f); val y1 = minOf(src.height, b * f)
        if (x0 == 0 && y0 == 0 && x1 == src.width && y1 == src.height) return src
        if (x1 - x0 < 16 || y1 - y0 < 16) return src
        return Bitmap.createBitmap(src, x0, y0, x1 - x0, y1 - y0)
    }

    /** Gri ton + gerekirse büyütme (en az [minScale]) + koyu zeminde ters çevirme. */
    fun prepare(src: Bitmap, minScale: Float = 1f): Bitmap {
        // Yazı yüksekliği küçükse Tesseract zorlanır: kısa kenar 900 px'in altındaysa büyüt
        val scale = maxOf(minScale, when {
            minOf(src.width, src.height) < 300 -> 3f
            minOf(src.width, src.height) < 900 -> 2f
            else -> 1f
        })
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
