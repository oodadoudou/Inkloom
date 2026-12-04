package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookPreviewVideoTest {
    @Test fun `the movie opens on the cover and turns every leaf through to the back cover`() {
        val positions = BookPreviewVideo.positions(leaves = 5)
        assertEquals(0f, positions.first())
        assertEquals(5f, positions.last())
        assertTrue("never turns back", positions.zipWithNext().all { (a, b) -> b >= a })
        (1..5).forEach { opening -> assertTrue("pauses at opening $opening", positions.count { it == opening.toFloat() } > 1) }
    }

    @Test fun `the movie size is even and no longer than 1920`() {
        val (w, h) = BookPreviewVideo.size(3001, 2001)
        assertEquals(0, w % 2); assertEquals(0, h % 2)
        assertTrue(maxOf(w, h) <= 1920)
    }
}
