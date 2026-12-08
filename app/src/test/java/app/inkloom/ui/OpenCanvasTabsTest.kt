package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCanvasTabsTest {
    private fun ids(tabs: OpenCanvasTabs) = tabs.tabs.map { it.documentId }

    @Test fun openingAddsOnceInOrder() {
        val tabs = OpenCanvasTabs().opened("a").opened("b").opened("a").opened("c")
        assertEquals(listOf("a", "b", "c"), ids(tabs))
    }

    @Test fun leavingWithStepsMarksTheTabUntilSomethingNewIsDrawn() {
        var tabs = OpenCanvasTabs().opened("a").opened("b")
        tabs = tabs.left("a", undoSteps = 3, zoomPercent = 50f)
        assertTrue(tabs.tab("a")!!.undoCleared)
        assertEquals(50f, tabs.tab("a")!!.zoomPercent)
        // Coming back and leaving again without drawing keeps the notice.
        tabs = tabs.opened("a").left("a", undoSteps = 0, zoomPercent = null)
        assertTrue(tabs.tab("a")!!.undoCleared)
        assertEquals(50f, tabs.tab("a")!!.zoomPercent)
        tabs = tabs.edited("a")
        assertFalse(tabs.tab("a")!!.undoCleared)
    }

    @Test fun leavingWithoutStepsLeavesNoNotice() {
        val tabs = OpenCanvasTabs().opened("a").left("a", undoSteps = 0, zoomPercent = 100f)
        assertFalse(tabs.tab("a")!!.undoCleared)
    }

    @Test fun closingTheCurrentTabMovesToItsNeighbour() {
        val tabs = OpenCanvasTabs().opened("a").opened("b").opened("c")
        assertEquals("c", tabs.closed("b").second)
        assertEquals(listOf("a", "c"), ids(tabs.closed("b").first))
        assertEquals("b", tabs.closed("c").second)
        assertNull(OpenCanvasTabs().opened("a").closed("a").second)
        assertEquals(tabs to null, tabs.closed("missing"))
    }

    @Test fun deletedDocumentsLeaveTheRow() {
        val tabs = OpenCanvasTabs().opened("a").opened("b").retained(setOf("b"))
        assertEquals(listOf("b"), ids(tabs))
    }

    @Test fun unmeasuredZoomKeepsTheLastValue() {
        val tabs = OpenCanvasTabs().opened("a").left("a", 0, 25f).left("a", 0, Float.NaN).left("a", 0, 0f)
        assertEquals(25f, tabs.tab("a")!!.zoomPercent)
    }
}
