package app.inkloom.ui

import app.inkloom.model.EditorTool
import app.inkloom.settings.CanvasPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingToolBarTest {
    @Test fun everyDrawingToolHasTheSliders() {
        assertTrue(setOf(EditorTool.PEN, EditorTool.ERASER, EditorTool.SMUDGE).all { it in DrawingSliderTools })
        assertTrue(CanvasPreferences().drawingSliders)
    }

    @Test fun aBarMovedOrSavedOnALargerScreenStaysOnAPhone() {
        for (width in listOf(320f, 375f, 430f)) {
            val (x, y) = DrawingToolBarPlacement.bounded(2000f, -900f, width, 600f, 70f, 290f)
            assertTrue(x + 70f + DrawingToolBarPlacement.MARGIN_DP * 2 <= width + .01f)
            assertTrue(y - 145f >= -300f)
        }
    }

    @Test fun whereTheBarWasPutIsKept() {
        val look = CanvasPreferences(drawingBarXDp = 40f, drawingBarYDp = -20f, drawingSliders = false)
        assertEquals(look, CanvasPreferences.decode(look.encode()))
    }
}
