package app.puzyr.ocr.paddle

import kotlin.math.ceil

/** PP-OCRv5 satır okuma: ön işleme ve CTC çözme. */
object Rec {
    const val HEIGHT = 48
    private const val MAX_WIDTH = 3200

    /** Girdi tensörü (3×48×genişlik, B-G-R) ve genişlik. Dar satır [minWidth]'e sıfırla doldurulur. */
    fun input(line: Img, minWidth: Int): Pair<FloatArray, Int> {
        val ratio = line.w.toFloat() / line.h
        val width = maxOf(minWidth, (HEIGHT * ratio).toInt()).coerceAtMost(MAX_WIDTH)
        val used = ceil(HEIGHT * ratio).toInt().coerceIn(1, width)
        val out = FloatArray(3 * HEIGHT * width)
        line.writeBgr(out, used, HEIGHT, width) { v, _ -> (v / 255f - 0.5f) / 0.5f }
        return out to width
    }

    /**
     * [out]: adım × sınıf olasılıkları (0: boş, 1..n: [chars], n+1: boşluk). Dönüş: metin ve seçilen harflerin
     * ortalama güveni (harf yoksa 0).
     */
    fun decode(out: FloatArray, steps: Int, chars: List<String>): Pair<String, Float> {
        val classes = out.size / steps
        val text = StringBuilder()
        var sum = 0f; var n = 0; var previous = -1
        for (t in 0 until steps) {
            var best = 0
            for (k in 1 until classes) if (out[t * classes + k] > out[t * classes + best]) best = k
            if (best != 0 && best != previous) {
                text.append(chars.getOrElse(best - 1) { " " })
                sum += out[t * classes + best]; n++
            }
            previous = best
        }
        return text.toString() to if (n == 0) 0f else sum / n
    }
}
