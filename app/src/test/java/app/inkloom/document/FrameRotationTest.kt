package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

class FrameRotationTest {
    @Test fun aQuarterTurnKeepsTheFrameItsSizeOnAPortraitPageAboutItsCentre() {
        // 200 × 100 page units on a 1000 × 2000 page.
        val frame = FrameGeometry.rectangle(.1f, .1f, .3f, .15f)
        val turned = FrameRotation.rotated(frame, (PI / 2).toFloat(), 1000f, 2000f)
        val xs = (0 until turned.count).map { turned.x(it) * 1000f }; val ys = (0 until turned.count).map { turned.y(it) * 2000f }
        assertEquals(100f, xs.max() - xs.min(), 1e-2f)
        assertEquals(200f, ys.max() - ys.min(), 1e-2f)
        assertEquals(FrameRotation.centre(frame).first, FrameRotation.centre(turned).first, 1e-5f)
        assertEquals(FrameRotation.centre(frame).second, FrameRotation.centre(turned).second, 1e-5f)
    }

    @Test fun shiftTurnsInFortyFiveDegreeSteps() {
        val free = FrameRotation.angle(0f, 0f, 10f, 0f, 10f, 6f)
        val stepped = FrameRotation.angle(0f, 0f, 10f, 0f, 10f, 6f, FrameRotation.SHIFT_STEP)
        assertEquals(.5404f, free, 1e-3f)
        assertEquals((PI / 4).toFloat(), stepped, 1e-6f)
    }
}
