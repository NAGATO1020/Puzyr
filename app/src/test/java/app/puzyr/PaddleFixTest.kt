package app.puzyr

import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.paddle.DetPost
import app.puzyr.ocr.paddle.Img
import app.puzyr.ocr.paddle.PaddlePage
import app.puzyr.ocr.paddle.PaddlePipeline.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaddleFixTest {
    private fun line(text: String, c: Float) = Line(Box(0, 0, 100, 40), text, c)

    // çizimden "okunan" satır boyanmamalı: alanın tamamı tek satır okumasında Kiril ve güven şartı
    @Test fun wholeAreaReadNeedsCyrillicAndConfidence() {
        assertEquals("Да", PaddlePage.areaFallback(line("Да", 0.8f))!!.text)
        assertNull(PaddlePage.areaFallback(line("Да", 0.4f)))
        assertNull(PaddlePage.areaFallback(line("123 !", 0.9f)))
    }

    // bellek: çok büyük ekran görüntüsü en çok ~4 MP ile aranır; ölçülen boyut (921×2048) değişmez
    @Test fun detectionPixelsAreCapped() {
        fun shape(w: Int, h: Int) = DetPost.input(Img(w, h, IntArray(w * h))).second
        val big = shape(3000, 4000)
        assertTrue(big[0].toLong() * big[1] <= 4_200_000)
        assertEquals(listOf(2048, 928), shape(921, 2048).toList())
    }
}
