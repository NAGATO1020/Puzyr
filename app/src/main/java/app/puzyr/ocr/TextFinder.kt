package app.puzyr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import app.puzyr.dict.Dictionary
import app.puzyr.ocr.paddle.PaddlePage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** Ekranda bulunan bir konuşma baloncuğu / yazı bölgesi. */
data class Balloon(val no: Int, val rect: Rect, val ru: String, val confidence: Int)

/**
 * Tüm ekranda yazı olan yerleri bulur (yapay zeka sorgusu yok, telefonda çalışır):
 * 1) ML Kit sadece yazı KUTULARINI bulur (harfleri okumaz).
 * 2) Yakın kutular aynı baloncuk sayılıp birleştirilir.
 * 3) Her kutu Tesseract (Rusça) ile ayrı okunur.
 * 4) Sözlükte karşılığı olmayanlar elenir: Korece/İngilizce efekt yazıları, saat, sayfa no, reklam.
 * 5) Yukarıdan aşağı (aynı hizadakiler soldan sağa) ①②③ diye numaralanır.
 */
object TextFinder {
    private val detector by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun find(ctx: Context, shot: Bitmap, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<Balloon> {
        withContext(Dispatchers.IO) { runCatching { Dictionary.load(ctx) } }
        return if (Ocr.engine(ctx) == Engine.PADDLE) withFallback({ findPaddle(ctx, shot) }, { findTesseract(ctx, shot, onProgress) })
        else findTesseract(ctx, shot, onProgress)
    }

    /** PaddleOCR: satırları bulur ve okur, baloncuklara birleştirir (bilgisayarda ölçülen yol). */
    private suspend fun findPaddle(ctx: Context, shot: Bitmap): List<Balloon> =
        PaddlePage.balloons(Ocr.paddleLines(ctx, shot)) { Dictionary.known(it) }.mapIndexed { i, (b, t) ->
            Balloon(i + 1, Rect(b.l, b.t, b.r, b.b), t.first, t.second)
        }

    private suspend fun findTesseract(ctx: Context, shot: Bitmap, onProgress: (Int, Int) -> Unit): List<Balloon> {
        val text = detector.process(InputImage.fromBitmap(shot, 0)).await()
        val lineBoxes = text.textBlocks.flatMap { b -> b.lines.mapNotNull { it.boundingBox } }
            .filter { it.width() > 8 && it.height() > 8 }
        val groups = merge(lineBoxes)
        val out = mutableListOf<Pair<Rect, OcrResult>>()
        groups.forEachIndexed { i, r ->
            onProgress(i + 1, groups.size)
            val pad = max(6, r.height() / 12)
            val c = Rect(
                max(0, r.left - pad), max(0, r.top - pad),
                min(shot.width, r.right + pad), min(shot.height, r.bottom + pad),
            )
            if (c.width() < 12 || c.height() < 12) return@forEachIndexed
            val crop = Bitmap.createBitmap(shot, c.left, c.top, c.width(), c.height())
            val o = runCatching { Ocr.readTesseract(ctx, crop, fullScreen = false) }.getOrNull()
            crop.recycle()
            if (o != null) out += c to o
        }
        return order(out.mapNotNull { (rect, o) ->
            val ru = Ocr.cleanBlock(o.raw)
            if (isRussian(ru)) rect to (ru to o.confidence) else null
        })
    }

    /** Sözlük testi: kelimelerin en az yarısı sözlükte varsa Rusça yazıdır. */
    fun isRussian(ru: String): Boolean {
        val words = TextCleaner.words(ru)
        if (words.isEmpty()) return false
        val letters = words.sumOf { it.length }
        if (letters < 2) return false
        if (!Dictionary.ready) return letters >= 3
        return PageText.isRussian(ru) { Dictionary.known(it) }
    }

    /** Satır kutularını baloncuklara birleştirir (PageText.group: ekran görüntüsü testi de aynı kodu kullanır). */
    fun merge(lines: List<Rect>): List<Rect> =
        PageText.group(lines.map { PageText.Box(it.left, it.top, it.right, it.bottom) }).map { Rect(it.l, it.t, it.r, it.b) }

    /** Yukarıdan aşağı; dikeyde çoğunlukla örtüşenler soldan sağa. */
    private fun order(items: List<Pair<Rect, Pair<String, Int>>>): List<Balloon> {
        // satırlara ayır: üst kenarı, satırdaki ilk kutunun ortasından yukarıdaysa aynı satır
        val rows = mutableListOf<MutableList<Pair<Rect, Pair<String, Int>>>>()
        for (it in items.sortedBy { it.first.top }) {
            val row = rows.lastOrNull()
            val head = row?.first()?.first
            if (head != null && it.first.top < head.centerY()) row.add(it) else rows.add(mutableListOf(it))
        }
        val sorted = rows.flatMap { r -> r.sortedBy { it.first.left } }
        return sorted.mapIndexed { i, (r, t) -> Balloon(i + 1, r, t.first, t.second) }
    }

    /** Sıralama seçenekleri: otomatik (soldan sağa), otomatik sağdan sola (manga), elle. */
    enum class OrderMode(val key: String, val label: String) {
        AUTO("auto", "Otomatik"), AUTO_RTL("rtl", "Sağdan sola"), MANUAL("manual", "Elle");
        companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: AUTO }
    }

    fun loadMode(ctx: Context) = OrderMode.of(ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).getString("orderMode", null))
    fun saveMode(ctx: Context, m: OrderMode) =
        ctx.getSharedPreferences("puzyr", Context.MODE_PRIVATE).edit().putString("orderMode", m.key).apply()

    /** Bulunan baloncuklar seçim alanlarına (numara = kimlik). */
    fun toRegions(list: List<Balloon>): List<Region> = list.map {
        Region(it.no, RegionKind.BOX, PageText.Box(it.rect.left, it.rect.top, it.rect.right, it.rect.bottom), ru = it.ru, confidence = it.confidence)
    }

    /** Otomatik sıra: satır satır yukarıdan aşağı; satır içinde soldan sağa ya da sağdan sola. */
    fun autoOrder(list: List<Balloon>, rtl: Boolean): List<Balloon> =
        Regions.rows(list, rtl) { PageText.Box(it.rect.left, it.rect.top, it.rect.right, it.rect.bottom) }
}
