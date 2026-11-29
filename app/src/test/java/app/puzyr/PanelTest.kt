package app.puzyr

import app.puzyr.capture.PanelMove
import app.puzyr.capture.panelRelease
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelTest {
    // hız dp/sn; yukarı negatif
    @Test fun flingUpIsFullScreen() = assertEquals(PanelMove.FULL, panelRelease(0.4f, -1500f))
    @Test fun flingDownHides() = assertEquals(PanelMove.HIDE, panelRelease(0.8f, 1500f))
    @Test fun slowDragKeepsSize() {
        assertEquals(PanelMove.KEEP, panelRelease(0.4f, -300f))
        assertEquals(PanelMove.KEEP, panelRelease(0.4f, 300f))
    }
    @Test fun draggedAlmostClosedHides() = assertEquals(PanelMove.HIDE, panelRelease(0.1f, 0f))
}
