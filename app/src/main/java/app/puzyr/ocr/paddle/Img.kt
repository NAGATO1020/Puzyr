package app.puzyr.ocr.paddle

import app.puzyr.ocr.PageText

/** Android'e bağlı olmayan görüntü (telefon ve bilgisayar testi aynı kodu kullanır). [rgb]: 0xRRGGBB. */
class Img(val w: Int, val h: Int, val rgb: IntArray) {
    fun crop(b: PageText.Box): Img {
        val l = b.l.coerceIn(0, w - 1); val t = b.t.coerceIn(0, h - 1)
        val cw = (b.r.coerceIn(l + 1, w)) - l; val ch = (b.b.coerceIn(t + 1, h)) - t
        val out = IntArray(cw * ch)
        for (y in 0 until ch) System.arraycopy(rgb, (t + y) * w + l, out, y * cw, cw)
        return Img(cw, ch, out)
    }

    /** Saat yönünün tersine 90° (dik yazı yatay okunsun). */
    fun rotated(): Img = Img(h, w, IntArray(w * h) { i -> val x = i % h; val y = i / h; rgb[x * w + (w - 1 - y)] })

    /**
     * [tw]×[th] boyutuna çift doğrusal ölçekleyip [out]'a kanal sırası B, G, R (CHW) yazar; her kanal [norm] ile
     * dönüştürülür. [stride]: çıktı satır genişliği (sağda dolgu kalabilir).
     */
    fun writeBgr(out: FloatArray, tw: Int, th: Int, stride: Int, norm: (value: Float, channel: Int) -> Float) {
        val sx = w.toFloat() / tw; val sy = h.toFloat() / th
        val x0 = IntArray(tw); val x1 = IntArray(tw); val fx = FloatArray(tw)
        for (x in 0 until tw) {
            val s = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, w - 1f)
            x0[x] = s.toInt(); x1[x] = minOf(x0[x] + 1, w - 1); fx[x] = s - x0[x]
        }
        val plane = stride * th
        for (y in 0 until th) {
            val s = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, h - 1f)
            val y0 = s.toInt(); val y1 = minOf(y0 + 1, h - 1); val fy = s - y0
            for (x in 0 until tw) {
                val a = rgb[y0 * w + x0[x]]; val b = rgb[y0 * w + x1[x]]
                val c = rgb[y1 * w + x0[x]]; val d = rgb[y1 * w + x1[x]]
                for (k in 0 until 3) {
                    val shift = k * 8 // 0: B, 1: G, 2: R
                    val top = (a shr shift and 0xFF) * (1 - fx[x]) + (b shr shift and 0xFF) * fx[x]
                    val bot = (c shr shift and 0xFF) * (1 - fx[x]) + (d shr shift and 0xFF) * fx[x]
                    out[k * plane + y * stride + x] = norm(top * (1 - fy) + bot * fy, k)
                }
            }
        }
    }
}
