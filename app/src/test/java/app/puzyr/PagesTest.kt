package app.puzyr

import app.puzyr.ocr.PageText.Box
import app.puzyr.ocr.Pt
import app.puzyr.ocr.Region
import app.puzyr.ocr.RegionKind
import app.puzyr.store.PageHash
import app.puzyr.store.Pages
import app.puzyr.store.RegionText
import app.puzyr.store.SavedPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PagesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val pages get() = Pages(tmp.root)
    private val hash = listOf(0L, -1L, 5L, 7L)
    private val region = Region(2, RegionKind.FREE, Box(1, 2, 30, 40), listOf(Pt(1, 2), Pt(30, 2), Pt(1, 40)), "Да", 80)
    private fun page(id: String, opened: Long = 1000L, h: List<Long> = hash) = SavedPage(
        id, opened, h, 1080, 2400, listOf(region),
        mapOf("fr" to listOf(RegionText("Oui", "Ouais", "Gemini", "Да!")), "en" to listOf(RegionText(null, null, null))),
    )

    @Test fun roundTrip() {
        pages.save(page("a"), byteArrayOf(1, 2, 3))
        assertEquals(page("a"), pages.find(hash, 1080, 2400))
        assertEquals(3L, File(tmp.root, "a/page.jpg").length())
        assertEquals(1, pages.count())
    }

    @Test fun findNeedsSameSizeAndCloseHash() {
        pages.save(page("a"), null)
        assertNotNull(pages.find(listOf(0xFFL, -1L, 5L, 7L), 1080, 2400))   // 8 bit fark
        assertNull(pages.find(listOf(0x1FFL, -1L, 5L, 7L), 1080, 2400))      // 9 bit fark
        assertNull(pages.find(hash, 1080, 2300))
    }

    @Test fun cleanupByLastOpened() {
        pages.save(page("old", 0L), null)
        pages.save(page("used", 0L, listOf(-1L, 0L, 0L, 0L)), null)
        pages.touch("used", Pages.KEEP_MS)
        pages.cleanup(Pages.KEEP_MS + 1)
        assertNull(pages.find(hash, 1080, 2400))
        assertNotNull(pages.find(listOf(-1L, 0L, 0L, 0L), 1080, 2400))
        assertEquals(1, pages.count())
    }

    @Test fun deleteAndDeleteAll() {
        pages.save(page("a"), null); pages.save(page("b"), null)
        pages.delete("a"); assertEquals(1, pages.count())
        pages.deleteAll(); assertEquals(0, pages.count())
    }

    @Test fun corruptPageIgnored() {
        File(tmp.root, "bad").mkdirs(); File(tmp.root, "bad/page.json").writeText("{oops")
        pages.save(page("a"), null)
        assertEquals("a", pages.find(hash, 1080, 2400)!!.id)
        assertEquals(1, pages.count())
        pages.cleanup(1000L)
        assertTrue(!File(tmp.root, "bad").exists()); assertEquals(1, pages.count())
    }

    @Test fun hashIgnoresBars() {
        val w = 170; val h = 320
        fun img(changed: IntRange?) = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val v = (x * 7 + y * 3) % 256
            if (changed != null && y in changed) 255 - v else v
        }
        val base = PageHash.of(img(null), w, h)
        assertEquals(4, base.size)
        assertEquals(0, PageHash.distance(base, PageHash.of(img(0 until h * 5 / 100), w, h)))
        assertEquals(0, PageHash.distance(base, PageHash.of(img(h * 90 / 100 until h), w, h)))
        assertTrue(PageHash.distance(base, PageHash.of(img(h / 4 until h * 3 / 4), w, h)) > PageHash.MAX_DISTANCE)
    }
}
