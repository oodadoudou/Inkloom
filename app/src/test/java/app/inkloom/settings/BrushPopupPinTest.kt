package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPopupPinTest {
    private val fresh = EditorPanelLayout()
    private fun brushesWindow(layout: EditorPanelLayout) =
        layout.floating.single { EditorPanel.BRUSHES in EditorPanelLayouts.members(it.node) }

    @Test fun pinningMovesTheBrushesWindowToThePopupAndKeepsItPlaced() {
        val pinned = BrushPopupPin.pinned(fresh, 52f, 96f, 1280f, 900f)
        val window = brushesWindow(pinned)
        assertEquals(52f, window.rect.x, 0f)
        assertEquals(96f, window.rect.y, 0f)
        assertEquals("the window keeps its own size", brushesWindow(fresh).rect.width, window.rect.width, 0f)
        assertTrue("placed windows stay open while drawing", EditorPanel.BRUSHES in pinned.placed)
        assertTrue("its settings pane too", EditorPanel.PROPERTIES in pinned.placed)
        assertTrue(EditorPanelLayouts.isValid(pinned))
    }

    @Test fun aPinNearTheEdgeKeepsTheWholeWindowInTheWorkspace() {
        val pinned = BrushPopupPin.pinned(fresh, 1200f, 700f, 1280f, 760f)
        val rect = brushesWindow(pinned).rect
        assertTrue(rect.right <= 1280f && rect.bottom <= 760f)
    }

    @Test fun aMinimizedWindowOpensFull() {
        val minimized = fresh.copy(minimized = setOf(brushesWindow(fresh).node.id))
        assertTrue(BrushPopupPin.pinned(minimized, 0f, 0f, 1280f, 760f).minimized.isEmpty())
    }

    @Test fun aDockedBrushesPaletteStaysInItsDock() {
        val docked = fresh.copy(floating = fresh.floating.filterNot { EditorPanel.BRUSHES in EditorPanelLayouts.members(it.node) })
        assertSame(docked, BrushPopupPin.pinned(docked, 10f, 10f, 1280f, 760f))
    }
}
