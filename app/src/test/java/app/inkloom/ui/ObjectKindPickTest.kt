package app.inkloom.ui

import app.inkloom.document.FrameGeometry
import app.inkloom.document.FrameHandle
import app.inkloom.document.RulerShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Object tool picking a ruler by its line, and frame corners snapping to other frame borders. */
class ObjectKindPickTest {
    @Test fun `a tap near a ruler line picks that ruler and a tap away from it none`() {
        val rulers = listOf(RulerShape.Straight(x1 = .1f, y1 = .1f, x2 = .9f, y2 = .1f), RulerShape.Straight(x1 = .5f, y1 = .2f, x2 = .5f, y2 = .9f))
        assertEquals(1, ObjectRulerHit.index(rulers, 505f, 600f, 10f, 1000f, 1000f))
        assertEquals(0, ObjectRulerHit.index(rulers, 300f, 95f, 10f, 1000f, 1000f))
        assertNull(ObjectRulerHit.index(rulers, 300f, 300f, 10f, 1000f, 1000f))
    }

    @Test fun `a corner moved near another frame's side lands on its line`() {
        val left = FrameGeometry.rectangle(.1f, .1f, .45f, .45f)
        val below = FrameGeometry.rectangle(.1f, .55f, .6f, .9f)
        // Move the top-right corner of the upper frame right, to just short of the lower frame's right side.
        val (dx, _) = FrameBorderSnap.snapped(listOf(left, below), FrameHandle(left.id, 1, edge = false), .14f, 0f, .02f, .02f)
        assertEquals(.15f, dx, 1e-4f)
        val (free, _) = FrameBorderSnap.snapped(listOf(left, below), FrameHandle(left.id, 1, edge = false), .1f, 0f, .02f, .02f)
        assertEquals(.1f, free, 1e-4f)
    }
}
