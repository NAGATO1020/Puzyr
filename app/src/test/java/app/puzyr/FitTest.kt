package app.puzyr

import app.puzyr.capture.Fit
import app.puzyr.capture.Fitted
import app.puzyr.ocr.PageText.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FitTest {
    private val m = { s: String, z: Float -> s.length * z * 0.5f }

    private fun fit(text: String, box: Box, others: List<Box> = emptyList(), max: Float = 40f) =
        Fit.fit(text, box, others, 1000, 1000, 10f, max, m)

    private fun assertInside(f: Fitted) {
        f.lines.forEach { assertTrue("wide: $it", m(it, f.size) <= f.area.w) }
        assertTrue(f.lines.size * f.size * Fit.LINE_HEIGHT <= f.area.h + 0.01f)
    }

    @Test fun shortTextUsesLargestSize() {
        val f = fit("Oui", Box(100, 100, 300, 200))
        assertEquals(40f, f.size); assertEquals(listOf("Oui"), f.lines)
        assertEquals(Box(100, 100, 300, 200), f.area); assertFalse(f.cut)
    }

    @Test fun longTextShrinks() {
        val f = fit("Tu ferais mieux de te faire discret quelques jours.", Box(100, 100, 300, 200))
        assertTrue(f.size < 40f); assertFalse(f.cut); assertInside(f)
        assertEquals(Box(100, 100, 300, 200), f.area)
    }

    @Test fun growsAtMost25Percent() {
        // 10 punto: 20 harf/satır, 100x48 kutuya 4 satır sığar; 5 satır için büyümek gerekir
        val f = fit("abcdefghij abcdefghij ".repeat(2) + "abcdefghij abcdefghij abcdefghij", Box(100, 100, 200, 148))
        assertFalse(f.cut); assertInside(f)
        assertTrue(f.area.w <= 125); assertTrue(f.area.h <= 60); assertTrue(f.area.h > 48 || f.area.w > 100)
    }

    @Test fun neverEntersNeighbour() {
        val neighbour = Box(202, 100, 300, 148)
        val f = fit("mot ".repeat(200), Box(100, 100, 200, 148), listOf(neighbour))
        assertTrue(f.area.r <= neighbour.l)
    }

    @Test fun cutsWithEllipsis() {
        val f = fit("mot ".repeat(500), Box(100, 100, 200, 150))
        assertTrue(f.cut); assertTrue(f.lines.last().endsWith("…")); assertInside(f)
    }

    @Test fun longWordIsBroken() {
        val f = fit("a".repeat(80), Box(100, 100, 200, 200))
        assertFalse(f.cut); assertInside(f); assertEquals(80, f.lines.sumOf { it.length })
    }
}
