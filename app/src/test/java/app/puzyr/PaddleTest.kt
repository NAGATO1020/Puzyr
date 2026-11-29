package app.puzyr

import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.paddle.DetPost
import app.puzyr.ocr.paddle.Img
import app.puzyr.ocr.paddle.PaddlePipeline
import app.puzyr.ocr.paddle.Rec
import app.puzyr.ocr.paddle.Runner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaddleTest {
    private val chars = listOf("a", "b", "c", "d", "e")
    private val classes = chars.size + 2

    private fun oneHot(vararg idx: Int) = FloatArray(idx.size * classes).also { a -> idx.forEachIndexed { t, k -> a[t * classes + k] = 0.9f } }

    private fun grey(w: Int, h: Int, v: Int = 255) = Img(w, h, IntArray(w * h) { v * 0x010101 })

    private fun map(w: Int, h: Int, vararg blobs: Pair<Box, Float>) = FloatArray(w * h).also { m ->
        for ((b, p) in blobs) for (y in b.t until b.b) for (x in b.l until b.r) m[y * w + x] = p
    }

    @Test fun ctcCollapsesRepeatsAndBlanks() {
        val (text, conf) = Rec.decode(oneHot(0, 3, 3, 0, 3, 5, 5), 7, chars)
        assertEquals("cce", text); assertEquals(0.9f, conf, 1e-5f)
        assertEquals("" to 0f, Rec.decode(oneHot(0, 0), 2, chars))
    }

    @Test fun spaceIsLastClass() = assertEquals("a b", Rec.decode(oneHot(1, 6, 2), 3, chars).first)

    @Test fun recWidthKeepsRatioMinAndCap() {
        fun width(w: Int, h: Int) = Rec.input(grey(w, h), 320).second
        assertEquals(320, width(200, 48)); assertEquals(960, width(960, 48)); assertEquals(3200, width(10000, 48))
        val (data, w) = Rec.input(grey(96, 48), 320) // 96 px yazı, kalanı sıfır dolgu
        assertEquals(3 * 48 * w, data.size)
        assertEquals(1f, data[95], 1e-5f); assertEquals(0f, data[96], 1e-5f)
    }

    @Test fun detSideMultipleOf32() {
        fun shape(w: Int, h: Int) = DetPost.input(grey(w, h)).second.toList() // [h, w]
        assertEquals(listOf(2048, 928), shape(921, 2048))
        assertEquals(listOf(64, 64), shape(60, 60))
        assertTrue(shape(100, 9000).all { it % 32 == 0 && it <= 4000 })
    }

    @Test fun detNormalisesBgr() {
        // saf kırmızı: ilk kanal (B) 0, üçüncü kanal (R) 1
        val (data, shape) = DetPost.input(Img(64, 64, IntArray(64 * 64) { 0xFF0000 }))
        val n = shape[0] * shape[1]
        assertEquals((0f - 0.485f) / 0.229f, data[0], 1e-4f)
        assertEquals((1f - 0.406f) / 0.225f, data[2 * n], 1e-4f)
    }

    @Test fun boxesFromBlobs() {
        val m = map(320, 320, Box(20, 20, 121, 41) to 0.9f, Box(20, 100, 121, 121) to 0.45f, Box(200, 200, 261, 221) to 0.8f)
        val found = DetPost.boxes(m, 320, 320, 640, 320) // genişlik 2 kat ölçeklenir
        assertEquals(2, found.size) // ortalaması 0.6'nın altındaki leke atılır
        // 100x20'lik dikdörtgen: büyütme = alan*1.5/çevre = 2000*1.5/240 = 12.5
        assertEquals(Box(15, 8, 265, 53), found[0].box)
    }

    @Test fun diagonalPixelsAreOneBlob() {
        val m = map(64, 64, Box(10, 10, 30, 30) to 1f, Box(30, 30, 33, 33) to 1f) // yalnız köşeden değiyorlar
        assertEquals(1, DetPost.boxes(m, 64, 64, 64, 64).size)
    }

    private fun pipeline(det: FloatArray?, text: IntArray) = PaddlePipeline(
        det = Runner { _, shape -> (det ?: FloatArray((shape[2] * shape[3]).toInt())) to longArrayOf(1, 1, shape[2], shape[3]) },
        rec = Runner { _, _ -> oneHotRu(*text) to longArrayOf(1, text.size.toLong(), 5) },
        chars = listOf("д", "а", "K"), minWidth = 320,
    )

    private fun oneHotRu(vararg idx: Int) = FloatArray(idx.size * 5).also { a -> idx.forEachIndexed { t, k -> a[t * 5 + k] = 1f } }

    @Test fun noTextGivesNoLines() = assertEquals(0, pipeline(null, intArrayOf(1)).lines(grey(128, 128)).size)

    @Test fun linesAreOrderedCyrillicOnly() {
        val det = map(128, 128, Box(10, 80, 90, 100) to 1f, Box(10, 10, 90, 30) to 1f)
        val lines = pipeline(det, intArrayOf(1, 2)).lines(grey(128, 128))
        assertEquals(listOf("да", "да"), lines.map { it.text })
        assertTrue(lines[0].box.t < lines[1].box.t)
        // Latin benzeri harf Kiril'e; hiç Kiril yoksa satır atılır
        assertEquals("дК", pipeline(det, intArrayOf(1, 3)).lines(grey(128, 128))[0].text)
        assertEquals(0, pipeline(det, intArrayOf(0)).lines(grey(128, 128)).size)
    }

    @Test fun wholeImageAsOneLine() = assertEquals("да", pipeline(null, intArrayOf(1, 2)).line(grey(40, 4)).text)

    @Test fun tinyAndHugeImagesDoNotCrash() {
        assertEquals(0, pipeline(null, intArrayOf(1)).lines(grey(3, 3)).size)
        assertEquals(0, pipeline(null, intArrayOf(1)).lines(grey(4000, 6000)).size)
    }
}
