package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanvasCycleTest {
    private val a = InkDocument(id = "a", title = "A", createdAt = 1)
    private val b = InkDocument(id = "b", title = "B", createdAt = 2)
    private val trashed = InkDocument(id = "t", title = "T", createdAt = 3, trashedAt = 9)
    private val c = InkDocument(id = "c", title = "C", createdAt = 4)

    @Test fun nextAndPreviousWrapAndPassOverTheTrash() {
        val docs = listOf(c, trashed, a, b)
        assertEquals("c", CanvasCycle.adjacent(docs, "b", 1))
        assertEquals("a", CanvasCycle.adjacent(docs, "c", 1))
        assertEquals("c", CanvasCycle.adjacent(docs, "a", -1))
        assertNull(CanvasCycle.adjacent(listOf(a, trashed), "a", 1))
    }
}
