package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewNavigationDragsTest {
    @Test fun dragRightOrUpZoomsInAndBackComesHome() {
        assertTrue(ViewZoomDrag.factor(40f, 0f) > 1f)
        assertTrue(ViewZoomDrag.factor(0f, -40f) > 1f)
        assertTrue(ViewZoomDrag.factor(-40f, 0f) < 1f)
        assertEquals(1f, ViewZoomDrag.factor(30f, 30f), 0f)
        assertEquals(1f, ViewZoomDrag.factor(60f, 0f) * ViewZoomDrag.factor(-60f, 0f), 1e-5f)
        assertEquals(1f, ViewZoomDrag.factor(Float.NaN, 0f), 0f)
    }

    @Test fun shiftRotationMovesInFifteenDegreeSteps() {
        val rotation = SteppedRotation()
        var view = 3f
        fun drag(delta: Float) { view += rotation.drag(view, delta) }
        drag(2f)
        assertEquals("snaps to the nearest step at once", 0f, view, 1e-4f)
        drag(2f)
        assertEquals("small drags wait", 0f, view, 1e-4f)
        drag(2f)
        assertEquals("then a whole step", 15f, view, 1e-4f)
        repeat(10) { drag(5f) }
        assertEquals(60f, view, 1e-4f)
    }

    @Test fun steppingWrapsAroundHalfATurn() {
        val rotation = SteppedRotation()
        val turn = rotation.drag(170f, 12f)
        assertEquals("180 then -180 are the same view", 10f, kotlin.math.abs(turn), 1e-4f)
    }
}
