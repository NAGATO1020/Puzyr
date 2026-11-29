package app.puzyr.ocr.paddle

import app.puzyr.ocr.PageText.Box
import kotlin.math.roundToInt

/**
 * PP-OCRv5 yazı bulma: ön işleme ve DB sonrası işlem. Sayılar PaddleOCR boru hattının bu model için kullandığı
 * ayarlar (ölçülen yol): görüntü kendi boyutunda (32'nin katı; kısa kenar en az 64, uzun kenar en çok 4000),
 * eşik 0.3, kutu eşiği 0.6, büyütme oranı 1.5. Kutular eksene paralel.
 */
object DetPost {
    private const val MIN_SIDE = 64
    private const val MAX_SIDE = 4000
    private const val MAX_PIXELS = 4_000_000f
    private const val THRESH = 0.3f
    private const val BOX_THRESH = 0.6f
    private const val UNCLIP = 1.5f
    private const val MIN_SIZE = 3
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    data class Found(val box: Box, val score: Float)

    /** Girdi tensörü (CHW, B-G-R) ve [yükseklik, genişlik]. */
    fun input(img: Img): Pair<FloatArray, IntArray> {
        var ratio = if (minOf(img.w, img.h) < MIN_SIDE) MIN_SIDE.toFloat() / minOf(img.w, img.h) else 1f
        if (maxOf(img.w, img.h) * ratio > MAX_SIDE) ratio = MAX_SIDE.toFloat() / maxOf(img.w, img.h)
        // bellek sınırı (hız için değil): ~4 MP üstü küçültülür; ölçülen 921×2048 etkilenmez
        val pixels = img.w.toFloat() * img.h * ratio * ratio
        if (pixels > MAX_PIXELS) ratio *= kotlin.math.sqrt(MAX_PIXELS / pixels)
        fun side(v: Int) = maxOf((((v * ratio).toInt()) / 32f).roundToInt() * 32, 32).coerceAtMost(MAX_SIDE / 32 * 32)
        val w = side(img.w); val h = side(img.h)
        val out = FloatArray(3 * w * h)
        img.writeBgr(out, w, h, w) { v, k -> (v / 255f - MEAN[k]) / STD[k] }
        return out to intArrayOf(h, w)
    }

    /** Olasılık haritasından ([w]×[h]) yazı kutuları, [imgW]×[imgH] görüntü koordinatında; yukarıdan aşağı sıralı. */
    fun boxes(prob: FloatArray, w: Int, h: Int, imgW: Int, imgH: Int): List<Found> {
        val seen = BooleanArray(w * h)
        var stack = IntArray(1024)
        val out = mutableListOf<Found>()
        for (start in 0 until w * h) {
            if (seen[start] || prob[start] <= THRESH) continue
            // 8 komşulu bağlı bileşenin sınır kutusu
            var n = 0
            stack[n++] = start; seen[start] = true
            var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            while (n > 0) {
                val p = stack[--n]; val x = p % w; val y = p / w
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (!seen[q] && prob[q] > THRESH) {
                        seen[q] = true
                        if (n == stack.size) stack = stack.copyOf(n * 2)
                        stack[n++] = q
                    }
                }
            }
            val bw = x1 - x0; val bh = y1 - y0
            if (minOf(bw, bh) < MIN_SIZE) continue
            var sum = 0.0
            for (y in y0..y1) for (x in x0..x1) sum += prob[y * w + x]
            val score = (sum / ((bw + 1) * (bh + 1))).toFloat()
            if (score < BOX_THRESH) continue
            val d = bw.toFloat() * bh * UNCLIP / (2f * (bw + bh))
            if (minOf(bw, bh) + 2 * d < MIN_SIZE + 2) continue
            fun sx(v: Float) = (v * imgW / w).roundToInt().coerceIn(0, imgW)
            fun sy(v: Float) = (v * imgH / h).roundToInt().coerceIn(0, imgH)
            val box = Box(sx(x0 - d), sy(y0 - d), sx(x1 + d), sy(y1 + d))
            if (box.w > 0 && box.h > 0) out += Found(box, score)
        }
        return sort(out)
    }

    /** Yukarıdan aşağı, aynı hizadakiler (üst kenar farkı < 10 px) soldan sağa. */
    private fun sort(list: List<Found>): List<Found> {
        val s = list.sortedWith(compareBy({ it.box.t }, { it.box.l })).toMutableList()
        for (i in 0 until s.size - 1) {
            var j = i
            while (j >= 0 && kotlin.math.abs(s[j + 1].box.t - s[j].box.t) < 10 && s[j + 1].box.l < s[j].box.l) {
                val tmp = s[j]; s[j] = s[j + 1]; s[j + 1] = tmp; j--
            }
        }
        return s
    }
}
