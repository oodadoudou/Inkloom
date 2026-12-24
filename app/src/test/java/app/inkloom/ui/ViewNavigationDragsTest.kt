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

    @Test fun twoFingersRestAtAStopAndThenCatchUpWithoutJumping() {
        val detent = RotationDetent()
        var view = 10f
        var fingers = 10f
        val seen = mutableListOf<Float>()
        repeat(80) { fingers += .25f; val turn = detent.turn(view, .25f, 22.5f); view += turn; seen += turn }
        assertEquals("the view is where the fingers are", fingers, view, 1e-3f)
        assertTrue("never more than twice the fingers' own turn", seen.all { it in -1e-3f..0.501f })
        assertTrue("it rested", seen.count { kotlin.math.abs(it) < 1e-3f } >= 14)
    }

    @Test fun aSmallTurnStaysAtTheStopAndANewGestureStartsWithoutAJump() {
        val detent = RotationDetent()
        var view = 0f
        repeat(6) { view += detent.turn(view, .3f, 22.5f) }
        assertEquals(0f, view, 1e-4f)
        detent.reset()
        // A view left between resting and free: the first small move is a small move.
        assertTrue(kotlin.math.abs(detent.turn(3f, .1f, 22.5f)) < .5f)
    }

    @Test fun steppingWrapsAroundHalfATurn() {
        val rotation = SteppedRotation()
        val turn = rotation.drag(170f, 12f)
        assertEquals("180 then -180 are the same view", 10f, kotlin.math.abs(turn), 1e-4f)
    }
}
