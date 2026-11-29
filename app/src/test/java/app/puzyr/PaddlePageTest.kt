package app.puzyr

import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.paddle.PaddlePage
import app.puzyr.ocr.paddle.PaddlePipeline.Line
import org.junit.Assert.assertEquals
import org.junit.Test

class PaddlePageTest {
    private fun line(t: Int, text: String, l: Int = 10, c: Float = 0.9f) = Line(Box(l, t, l + 100, t + 20), text, c)
    private val all: (String) -> Boolean = { true }

    @Test fun balloonsGroupAndOrder() {
        val b = PaddlePage.balloons(listOf(line(300, "ПРИВЕТ"), line(10, "КАК", c = 1f), line(32, "ДЕЛА?", c = 0.8f)), all)
        assertEquals(listOf("Как дела?", "Привет"), b.map { it.second.first })
        assertEquals(Box(10, 10, 110, 52), b[0].first)
        assertEquals(90, b[0].second.second)
    }

    @Test fun unknownWordsDropped() =
        assertEquals(0, PaddlePage.balloons(listOf(line(10, "ЫЫЫ ЪЪЪ")), { false }).size)

    @Test fun emptyLinesGiveNoBalloons() = assertEquals(0, PaddlePage.balloons(emptyList(), all).size)
}
