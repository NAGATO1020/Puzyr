package app.puzyr.ocr.paddle

import app.puzyr.ocr.PageText

/** Bir modelin çalıştırılması (telefonda ve bilgisayarda ONNX Runtime). Dönüş: çıktı ve boyutları. */
fun interface Runner {
    fun run(input: FloatArray, shape: LongArray): Pair<FloatArray, LongArray>
}

/** PaddleOCR: yazıyı bul → satırı kes → oku. */
class PaddlePipeline(
    private val det: Runner, private val rec: Runner, private val chars: List<String>, private val minWidth: Int,
) {
    data class Line(val box: PageText.Box, val text: String, val confidence: Float)

    /** Görüntüdeki bütün satırlar, yukarıdan aşağı. Kiril harfi olmayan satırlar atılır. */
    fun lines(img: Img): List<Line> {
        val (input, size) = DetPost.input(img)
        val (prob, _) = det.run(input, longArrayOf(1, 3, size[0].toLong(), size[1].toLong()))
        return DetPost.boxes(prob, size[1], size[0], img.w, img.h).mapNotNull { f ->
            var crop = img.crop(f.box)
            if (crop.h >= crop.w * 1.5f) crop = crop.rotated()
            read(crop, f.box).takeIf { l -> l.text.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' } }
        }
    }

    /** Görüntünün tamamı tek satır sayılır. */
    fun line(img: Img): Line = read(img, PageText.Box(0, 0, img.w, img.h))

    private fun read(crop: Img, box: PageText.Box): Line {
        val (input, width) = Rec.input(crop, minWidth)
        val (out, shape) = rec.run(input, longArrayOf(1, 3, Rec.HEIGHT.toLong(), width.toLong()))
        val (text, confidence) = Rec.decode(out, shape[1].toInt(), chars)
        return Line(box, cyrillic(text), confidence)
    }

    private companion object {
        /** Latin benzeri harfler Kiril'e (ölçülen yolun parçası). */
        const val LATIN = "ABCEHKMOPTXYaceopxy"
        const val CYRILLIC = "АВСЕНКМОРТХУасеорху"
        fun cyrillic(s: String) = buildString { for (c in s) append(LATIN.indexOf(c).let { if (it < 0) c else CYRILLIC[it] }) }
    }
}
