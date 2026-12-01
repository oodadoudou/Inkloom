package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollThumbTest {
    @Test fun `the scroll thumb shows the visible part of the page`() {
        assertEquals(0f to 1f, scrollThumb(1f, 0f, 1000f))
        val (start, length) = scrollThumb(2f, 0f, 1000f)
        assertEquals(.25f, start, 1e-4f); assertEquals(.5f, length, 1e-4f)
        // Panned so the page's right edge meets the window's: the thumb is at the end.
        val (end, _) = scrollThumb(2f, -500f, 1000f)
        assertEquals(.5f, end, 1e-4f)
    }
}
