package app.inkloom.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class BrushDynamicsPopupPositionTest {
    private val screen = IntRect(0, 0, 1000, 800)
    private val popup = IntSize(240, 400)

    private fun place(anchor: IntRect, direction: LayoutDirection = LayoutDirection.Ltr, visible: IntRect = screen) =
        dynamicsPopupPosition(anchor, visible, popup, direction, gap = 4, margin = 8)

    @Test fun opensBelowTheRowWithItsEndOnTheButton() {
        assertEquals(IntOffset(600 - 240, 140), place(IntRect(300, 100, 600, 136)))
    }

    @Test fun opensAboveWhenThereIsNoRoomBelow() {
        assertEquals(IntOffset(360, 600 - 4 - 400), place(IntRect(300, 600, 600, 636)))
    }

    @Test fun staysInsideTheVisibleFrame() {
        assertEquals("a row near the left edge", 8, place(IntRect(0, 100, 120, 136)).x)
        assertEquals("no room on either side keeps it as low as fits", 500 - 8 - 400, place(IntRect(300, 300, 600, 336), visible = IntRect(0, 0, 1000, 500)).y)
        val narrow = place(IntRect(0, 100, 300, 136), visible = IntRect(0, 0, 200, 800))
        assertEquals("a window narrower than the popup pins it to the start margin", 8, narrow.x)
    }

    @Test fun rightToLeftAlignsTheStartEdge() {
        assertEquals(300, place(IntRect(300, 100, 600, 136), LayoutDirection.Rtl).x)
    }
}
