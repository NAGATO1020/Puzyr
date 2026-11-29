package app.puzyr

import app.puzyr.capture.Gesture
import app.puzyr.capture.PageTranslator
import app.puzyr.capture.gestureOf
import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.store.RegionText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFixTest {
    private val regions = listOf(Region(1, RegionKind.BOX, Box(0, 0, 50, 50), ru = "Да ладно тебе"))

    // 1) sayfada "…" ile kesilen yapay zeka çevirisi ayrıntıda tam görünmeli
    @Test fun detailShowsAiTranslation() {
        assertEquals("Allez, arrête" to "Gemini", PageTranslator.pageTranslation(RegionText("machine", "Allez, arrête", "Gemini")))
        assertNull(PageTranslator.pageTranslation(RegionText("machine", null, null)))
        assertNull(PageTranslator.pageTranslation(null))
    }

    // 2) bekleyip sonra sürüklemek silme sayılmaz
    @Test fun pauseThenDragIsDrag() = assertEquals(Gesture.DRAG, gestureOf(80f, 900, 16f, 500))
    @Test fun stillHoldIsLongPress() = assertEquals(Gesture.LONG_PRESS, gestureOf(3f, 600, 16f, 500))
    @Test fun quickTouchIsTap() = assertEquals(Gesture.TAP, gestureOf(3f, 100, 16f, 500))

    // 4) yapay zeka yokken yarım kalan sayfa yeniden açılınca tamamlanır
    @Test fun missingMachineLinesRunAgain() {
        assertTrue(PageTranslator.needsRun(regions, listOf(RegionText(null, null, null)), aiAvailable = false))
        assertFalse(PageTranslator.needsRun(regions, listOf(RegionText("m", null, null)), aiAvailable = false))
    }

    @Test fun missingAiRunsOnlyWithSource() {
        val saved = listOf(RegionText("m", null, null))
        assertTrue(PageTranslator.needsRun(regions, saved, aiAvailable = true))
        assertFalse(PageTranslator.needsRun(regions, listOf(RegionText(null, "ia", "Gemini")), aiAvailable = true))
        assertTrue(PageTranslator.needsRun(regions, null, aiAvailable = false))
    }
}
