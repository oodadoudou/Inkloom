package app.inkloom.ui

import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanvasModifierKeysTest {
    @Test fun altTurnsDrawingToolsIntoTheEyedropper() {
        listOf(EditorTool.PEN, EditorTool.ERASER, EditorTool.FILL, EditorTool.GRADIENT).forEach { tool ->
            assertEquals(EditorTool.EYEDROPPER, CanvasModifierKeys.toolFor(tool, ctrl = false, alt = true))
        }
    }

    @Test fun ctrlAltStaysTheBrushSizeDragAndOtherToolsKeepAlt() {
        assertEquals(EditorTool.PEN, CanvasModifierKeys.toolFor(EditorTool.PEN, ctrl = true, alt = true))
        assertEquals(EditorTool.SELECT, CanvasModifierKeys.toolFor(EditorTool.SELECT, ctrl = false, alt = true))
        assertEquals(EditorTool.PEN, CanvasModifierKeys.toolFor(EditorTool.PEN, ctrl = false, alt = false))
    }

    @Test fun shiftLineStartsAtTheLastStrokeOnTheSameLayer() {
        val last = PaintEnd("ink", .2f, .3f)
        assertEquals(last, CanvasModifierKeys.straightLineStart(EditorTool.PEN, shift = true, ctrl = false, alt = false, last, "ink"))
        assertNull("another layer", CanvasModifierKeys.straightLineStart(EditorTool.PEN, true, false, false, last, "other"))
        assertNull("no shift", CanvasModifierKeys.straightLineStart(EditorTool.PEN, false, false, false, last, "ink"))
        assertNull("nothing drawn yet", CanvasModifierKeys.straightLineStart(EditorTool.PEN, true, false, false, null, "ink"))
        assertNull("not the pen", CanvasModifierKeys.straightLineStart(EditorTool.FILL, true, false, false, last, "ink"))
        assertNull("with ctrl", CanvasModifierKeys.straightLineStart(EditorTool.PEN, true, true, false, last, "ink"))
    }
}
