package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoughFrameTest {
    @Test fun aRoughFrameStaysRoughWhenDividedAndDrawsItsLineWithTheRoughBrush() {
        val frame = FrameGeometry.rectangle(.1f, .1f, .9f, .9f).copy(rough = true)
        val halves = FrameGeometry.divide(frame, .5f, 0f, .5f, 1f, 20f, 1000f, 1400f)
        assertNotNull(halves)
        assertEquals(2, halves!!.size)
        assertTrue(halves.all { it.rough })
        val lines = FrameGeometry.borderStrokes(FrameBorder(halves + FrameGeometry.rectangle(0f, 0f, .05f, .05f)))
        assertTrue(lines.take(2).all { it.brush != null })
        assertNull("a plain frame keeps the plain line", lines.last().brush)
    }
}
