package app.puzyr

import app.puzyr.ocr.PageText
import app.puzyr.ocr.Pt
import app.puzyr.ocr.Region
import app.puzyr.ocr.Regions
import app.puzyr.ocr.Selection
import app.puzyr.ocr.TextFinder.OrderMode.AUTO
import app.puzyr.ocr.TextFinder.OrderMode.AUTO_RTL
import app.puzyr.ocr.TextFinder.OrderMode.MANUAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionsTest {
    private fun box(id: Int, l: Int, t: Int, r: Int, b: Int) =
        Regions.box(id, Pt(l, t), Pt(r, b), 1000, 2000)!!

    @Test fun tinyShapeIgnored() {
        assertNull(Regions.box(1, Pt(10, 10), Pt(20, 200), 1000, 2000))
        assertNull(Regions.free(1, listOf(Pt(1, 1), Pt(5, 5)), 1000, 2000))
        assertNull(Regions.free(1, listOf(Pt(1, 1), Pt(5, 1), Pt(5, 5)), 1000, 2000))
    }

    @Test fun boxClamped() = assertEquals(PageText.Box(0, 0, 100, 50), box(1, 100, 50, -9, -9).box)

    @Test fun freeContainsOnlyInside() {
        val tri = Regions.free(1, listOf(Pt(0, 0), Pt(100, 0), Pt(0, 100)), 1000, 1000)!!
        assertTrue(tri.contains(10, 10)); assertFalse(tri.contains(90, 90))
    }

    @Test fun smallestWinsOnOverlap() {
        val big = box(1, 0, 0, 500, 500); val small = box(2, 100, 100, 200, 200)
        assertEquals(2, Regions.hit(listOf(big, small), 150, 150)!!.id)
        assertEquals(1, Regions.hit(listOf(big, small), 400, 400)!!.id)
        assertNull(Regions.hit(listOf(big, small), 900, 900))
    }

    @Test fun manualNumbering() {
        val a = box(1, 0, 0, 100, 100); val b = box(2, 200, 0, 300, 100)
        var s = Selection().add(a).add(b)
        assertEquals(3, s.nextId())
        s = s.toggle(1); assertEquals(listOf(2), s.manual)
        s = s.toggle(1); assertEquals(listOf(2, 1), s.manual)
        assertEquals(listOf(2, 1), Regions.order(s.regions, MANUAL, s.manual).map { it.id })
        assertEquals(listOf(1), s.undo().regions.map { it.id })
        assertEquals(listOf(1), s.remove(2).manual)
    }

    @Test fun unnumberedExcludedInManual() {
        val s = Selection(listOf(box(1, 0, 0, 100, 100), box(2, 200, 0, 300, 100)), listOf(2))
        assertEquals(listOf(2), Regions.order(s.regions, MANUAL, s.manual).map { it.id })
    }

    @Test fun autoRtl() {
        val list: List<Region> = listOf(box(1, 400, 300, 500, 400), box(2, 600, 10, 700, 100), box(3, 0, 20, 100, 110))
        assertEquals(listOf(3, 2, 1), Regions.order(list, AUTO, emptyList()).map { it.id })
        assertEquals(listOf(2, 3, 1), Regions.order(list, AUTO_RTL, emptyList()).map { it.id })
    }
}
