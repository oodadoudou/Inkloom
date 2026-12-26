package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.document.SnapBox
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.engine.v5.tools.SelectionTransformPose
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.MoveSnapPreferences
import app.inkloom.settings.ViewSnapSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Moving a layer and moving or scaling a transformed picture: what they snap to, and when. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class MoveSnappingTest {
    private val canvasOnly = MoveSnapPreferences()

    @After fun restore() { ActiveViewSnap.value = ViewSnapSettings(); ActiveViewSnap.borders = emptyList() }

    private fun move(box: SnapBox, offset: Pair<Int, Int>, fixed: Boolean = false, snap: MoveSnapPreferences = canvasOnly, edges: Boolean = true, layers: List<SnapBox> = emptyList()) =
        LayerMoveSnap(box, SnapLines.of(1000, 800, snap, edges) { layers }).snap(offset, 12f, fixed)

    @Test fun aMovedLayerStopsAtTheCanvasCentreAndEdges() {
        val box = SnapBox(100f, 100f, 200f, 160f)
        val (centre, lines) = move(box, 345 to 262)
        assertEquals(350 to 270, centre)
        assertEquals(500f, lines.guideX); assertEquals(400f, lines.guideY)
        assertEquals(-100 to -100, move(box, -92 to -109).first)
        assertEquals(800 to 640, move(box, 806 to 630).first)
        val (free, none) = move(box, 320 to 150)
        assertEquals(320 to 150, free)
        assertNull(none.guideX); assertNull(none.guideY)
    }

    @Test fun withShiftOnlyTheWayItGoesSnaps() {
        // Nine pixels off the level centre line, which a sideways move must not touch.
        val box = SnapBox(100f, 379f, 200f, 439f)
        val (offset, lines) = move(box, 345 to 0, fixed = true)
        assertEquals(350 to 0, offset)
        assertNull(lines.guideY)
        assertEquals(-9, move(box, 345 to 0).first.second)
    }

    @Test fun otherLayersCountOnlyWhenAskedFor() {
        val box = SnapBox(0f, 0f, 50f, 50f); val other = listOf(SnapBox(300f, 300f, 420f, 420f))
        assertEquals(295 to 100, move(box, 295 to 100, layers = other).first)
        assertEquals(300 to 100, move(box, 295 to 100, snap = MoveSnapPreferences(layers = true), layers = other).first)
    }

    @Test fun theViewSwitchesAndAnInfiniteCanvasTurnItOff() {
        val box = SnapBox(100f, 100f, 200f, 160f)
        assertEquals(345 to 262, move(box, 345 to 262, edges = false).first)
        ActiveViewSnap.value = ViewSnapSettings(snapToBorders = false)
        assertEquals(345 to 262, move(box, 345 to 262).first)
        assertTrue(SnapLines.of(1000, 800, MoveSnapPreferences.OFF) { error("not read") }.isEmpty)
    }

    private fun dragged(box: SelectionTransformPose, mode: SelectionTransformMode, from: Pair<Float, Float>, to: Pair<Float, Float>, zoom: Float = 1f): SelectionTransformPose {
        val transform = SelectionCanvasTransform(box, 1000, 1000, 1f, changed = {})
        transform.mode = mode; transform.snap = canvasOnly
        listOf(MotionEvent.ACTION_DOWN to from, MotionEvent.ACTION_MOVE to to, MotionEvent.ACTION_UP to to).forEach { (action, point) ->
            MotionEvent.obtain(0L, 0L, action, point.first, point.second, 0).also {
                try { transform.touch(it, point.first, point.second, 1000, 1000, zoom) } finally { it.recycle() }
            }
        }
        return transform.pose
    }

    @Test fun aTransformedPictureSnapsWithinTheScreenDistance() {
        val box = SelectionTransformPose(250f, 300f, 100f, 100f)
        assertEquals(500f, dragged(box, SelectionTransformMode.FREEFORM, 250f to 300f, 493f to 300f).centerX, .001f)
        assertEquals(493f, dragged(box, SelectionTransformMode.FREEFORM, 250f to 300f, 493f to 300f, zoom = 4f).centerX, .001f)
        // An odd width cannot sit on the centre line without half pixels: it stays on whole ones.
        val odd = dragged(SelectionTransformPose(250.5f, 300f, 101f, 100f), SelectionTransformMode.FREEFORM, 250f to 300f, 493f to 300f)
        assertEquals(0f, (odd.centerX - odd.width / 2f).mod(1f), .001f)
    }

    @Test fun aScaledSideGoesToTheLineAndTheOtherSideStays() {
        val box = SelectionTransformPose(300f, 300f, 200f, 100f)
        val wide = dragged(box, SelectionTransformMode.FREEFORM, 400f to 300f, 492f to 300f)
        assertEquals(500f, wide.centerX + wide.width / 2f, .001f)
        assertEquals(200f, wide.centerX - wide.width / 2f, .001f)
        assertEquals(100f, wide.height, .001f)
        // Both ways at once keep their proportions, so only the nearer line is met.
        val even = dragged(box, SelectionTransformMode.UNIFORM, 400f to 350f, 494f to 397f)
        assertEquals(500f, even.centerX + even.width / 2f, .01f)
        assertEquals(2f, even.width / even.height, .001f)
        assertEquals(250f, even.centerY - even.height / 2f, .01f)
    }

    @Test fun aTurnedPictureScalesFreely() {
        val box = SelectionTransformPose(300f, 300f, 200f, 200f, angle = 30f)
        val lines = SnapLines(listOf(500f), listOf(500f))
        val next = box.copy(width = 220f)
        assertEquals(next, snapScaledPose(next, app.inkloom.engine.v5.tools.SelectionTransformNode.RIGHT, SelectionTransformMode.FREEFORM, lines, 1000f).first)
    }

    @Test fun theSwitchesAreKept() {
        val kept = CanvasPreferences(moveSnap = MoveSnapPreferences(canvas = false, layers = true, distance = 20f))
        assertEquals(kept.moveSnap, CanvasPreferences.decode(kept.encode()).moveSnap)
        assertTrue(CanvasPreferences.decode("").moveSnap.canvas)
        assertEquals(50f, CanvasPreferences.decode(CanvasPreferences(moveSnap = MoveSnapPreferences(distance = 900f)).encode()).moveSnap.distance)
    }
}
