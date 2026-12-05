package app.inkloom.ui

import app.inkloom.document.PageElement
import org.junit.Assert.assertEquals
import org.junit.Test

class ObjectDragEdgeTest {
    @Test fun anObjectDraggedPastTheLeftOrTopEdgeKeepsGoing() {
        val text = PageElement.Text(x = .1f, y = .1f, text = "Hi")

        val moved = moveElement(text, -.3f, -.25f)

        assertEquals(-.2f, moved.x, 1e-4f)
        assertEquals(-.15f, moved.y, 1e-4f)
    }
}
