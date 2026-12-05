package app.inkloom.ui

import app.inkloom.document.FrameBorder
import app.inkloom.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class FrameAdjustAngleTest {
    @Test fun aTurnedRectangleFrameIsMadeTurnedAndStaysRough() {
        val request = FrameEditRequest.AddRectangle(.1f, .1f, .3f, .2f, rough = true, angle = (PI / 2).toFloat())
        val frame = framesAfter(FrameBorder(emptyList()), request, AppSettings(), 1000f, 1000f).frames.single()
        val xs = (0 until frame.count).map(frame::x); val ys = (0 until frame.count).map(frame::y)
        assertEquals(.1f, xs.max() - xs.min(), 1e-5f)
        assertEquals(.2f, ys.max() - ys.min(), 1e-5f)
        assertTrue(frame.rough)
    }
}
