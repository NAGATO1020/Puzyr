package app.puzyr.capture

import app.puzyr.ocr.PageText.Box

/** [area]: beyaza boyanacak dikdörtgen; [lines] bu alanda [size] boyunda ortalanır. [cut]: metin "…" ile kesildi. */
data class Fitted(val area: Box, val lines: List<String>, val size: Float, val cut: Boolean)

/** Çeviriyi baloncuğun kutusuna sığdırır (saf hesap; yazı ölçümü dışarıdan gelir). */
object Fit {
    /** Beyaz alanın en çok büyüme oranı (genişlikte ve yükseklikte, kutu ortada kalacak şekilde). */
    const val GROW = 0.25f
    const val LINE_HEIGHT = 1.2f
    private const val GROW_STEP = 0.05f

    /**
     * Sıra: kutuya sığan en büyük yazı → en küçük yazıyla alanı azar azar büyüt (komşu alanlara girmeden) →
     * yine sığmazsa sığan satırlar, sonuna "…". [width]: (satır, yazı boyu) → genişlik.
     */
    fun fit(
        text: String, box: Box, others: List<Box>, imgW: Int, imgH: Int,
        minSize: Float, maxSize: Float, width: (String, Float) -> Float,
    ): Fitted {
        var size = maxSize
        while (true) {
            val lines = wrap(text, box.w, size, width)
            if (fits(lines, box, size)) return Fitted(box.copy(), lines, size, false)
            if (size <= minSize) break
            size = maxOf(minSize, size - 1f)
        }
        var area = box.copy()
        var g = GROW_STEP
        while (g <= GROW + 0.001f) {
            area = grow(box, g, others, imgW, imgH)
            val lines = wrap(text, area.w, minSize, width)
            if (fits(lines, area, minSize)) return Fitted(area, lines, minSize, false)
            g += GROW_STEP
        }
        val lines = wrap(text, area.w, minSize, width)
        val n = maxOf(1, (area.h / (minSize * LINE_HEIGHT)).toInt())
        val kept = lines.take(n).toMutableList()
        var last = kept.removeAt(kept.lastIndex)
        while (last.isNotEmpty() && width("$last…", minSize) > area.w) last = last.dropLast(1)
        kept += last.trimEnd() + "…"
        return Fitted(area, kept, minSize, true)
    }

    private fun fits(lines: List<String>, area: Box, size: Float) = lines.size * size * LINE_HEIGHT <= area.h

    /** Kelime kelime sarma; satıra sığmayan kelime harflerinden bölünür. */
    private fun wrap(text: String, w: Int, size: Float, width: (String, Float) -> Float): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val joined = if (line.isEmpty()) word else "$line $word"
            if (width(joined, size) <= w) { line = joined; continue }
            if (line.isNotEmpty()) out += line
            var rest = word
            while (rest.length > 1 && width(rest, size) > w) {
                var n = rest.length - 1
                while (n > 1 && width(rest.substring(0, n), size) > w) n--
                out += rest.substring(0, n)
                rest = rest.substring(n)
            }
            line = rest
        }
        if (line.isNotEmpty()) out += line
        return out.ifEmpty { listOf("") }
    }

    /** Kutuyu toplam [g] oranında büyütür; görüntünün dışına ve başka bir alanın içine taşmaz. */
    private fun grow(box: Box, g: Float, others: List<Box>, imgW: Int, imgH: Int): Box {
        val dx = (box.w * g / 2).toInt(); val dy = (box.h * g / 2).toInt()
        val a = Box(maxOf(0, box.l - dx), maxOf(0, box.t - dy), minOf(imgW, box.r + dx), minOf(imgH, box.b + dy))
        for (o in others) {
            if (!(o.l < a.r && o.r > a.l && o.t < a.b && o.b > a.t)) continue
            when {
                o.l >= box.r -> a.r = minOf(a.r, o.l)
                o.r <= box.l -> a.l = maxOf(a.l, o.r)
                o.t >= box.b -> a.b = minOf(a.b, o.t)
                o.b <= box.t -> a.t = maxOf(a.t, o.b)
            }
        }
        return a
    }
}
