package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

/** Two-finger rotation turns the page about the fingers, so the artwork under them stays put. */
class ViewportRotateAroundTest {
    private val width = 1000f
    private val height = 800f

    private fun pointUnder(view: ViewportState, screenX: Float, screenY: Float) =
        ViewportTransform.screenToLocal(screenX, screenY, width / 2f, height / 2f, width, height, view)

    @Test fun pagePointUnderTheFingersStaysUnderThem() {
        val before = ViewportState(scale = 1.4f, panX = 60f, panY = -30f, rotationDegrees = 12f)
        val fingerX = 820f
        val fingerY = 150f
        val held = pointUnder(before, fingerX, fingerY)

        val after = ViewportTransform.rotateAroundScreen(before, 33f, fingerX - width / 2f, fingerY - height / 2f)

        assertEquals(45f, after.rotationDegrees, .001f)
        val stillHeld = pointUnder(after, fingerX, fingerY)
        assertEquals(held.first, stillHeld.first, .01f)
        assertEquals(held.second, stillHeld.second, .01f)
    }

    @Test fun mirroredPageAlsoTurnsAboutTheFingers() {
        val before = ViewportState(scale = .8f, panX = -120f, panY = 40f, rotationDegrees = -70f, mirrored = true)
        val held = pointUnder(before, 200f, 600f)
        val after = ViewportTransform.rotateAroundScreen(before, -25f, 200f - width / 2f, 600f - height / 2f)
        val stillHeld = pointUnder(after, 200f, 600f)
        assertEquals(held.first, stillHeld.first, .01f)
        assertEquals(held.second, stillHeld.second, .01f)
    }

    @Test fun turningAboutTheCentreMatchesRotateBy() {
        val before = ViewportState(scale = 1f, panX = 0f, panY = 0f, rotationDegrees = 0f)
        assertEquals(ViewportTransform.rotateBy(before, 20f), ViewportTransform.rotateAroundScreen(before, 20f, 0f, 0f))
    }

    @Test fun nonFiniteInputLeavesTheViewAlone() {
        val before = ViewportState(scale = 1f, panX = 10f, panY = 20f, rotationDegrees = 5f)
        assertEquals(before, ViewportTransform.rotateAroundScreen(before, Float.NaN, 100f, 100f))
        val keptPan = ViewportTransform.rotateAroundScreen(before, 10f, Float.NaN, 100f)
        assertEquals(15f, keptPan.rotationDegrees, .001f)
    }
}
