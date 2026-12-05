package app.inkloom.engine.v5.surface

import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.engine.v5.tools.SelectionTransformNode
import app.inkloom.engine.v5.tools.SelectionTransformPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** CSP's Scale up/Scale down, Rotate and Distort modes of Edit > Transform. */
class SelectionTransformModesTest {
    private val start = SelectionTransformPose(50f, 50f, 40f, 20f)

    @Test fun scaleModeNeverTurns() {
        val end = start.drag(SelectionTransformNode.ROTATE, 50f, 30f, 80f, 50f, SelectionTransformMode.SCALE)
        assertEquals(0f, end.angle, 0f)
    }

    @Test fun rotateModeTurnsFromACornerHandle() {
        val corner = start.point(1f, 1f)
        val end = start.drag(SelectionTransformNode.BOTTOM_RIGHT, corner.first, corner.second, corner.first - 30f, corner.second + 20f, SelectionTransformMode.ROTATE)
        assertNotEquals(0f, end.angle)
        assertEquals(40f, end.width, 0f)
        assertEquals(20f, end.height, 0f)
    }

    @Test fun distortMovesACornerAlongOneEdgeOnly() {
        // Mostly sideways: the top-left corner slides along the top edge and keeps its height.
        val q = requireNotNull(start.edgeDistort(SelectionTransformNode.TOP_LEFT, 8f, 3f)).sourceCorners()
        assertEquals(38f, q[0].first, 1e-4f)
        assertEquals(40f, q[0].second, 1e-4f)
        assertEquals(70f to 40f, q[1])
    }

    @Test fun distortSlidesASideAlongItself() {
        val q = requireNotNull(start.edgeDistort(SelectionTransformNode.RIGHT, 9f, 6f)).sourceCorners()
        assertEquals(70f, q[1].first, 1e-4f)
        assertEquals(46f, q[1].second, 1e-4f)
        assertEquals(66f, q[2].second, 1e-4f)
        assertEquals(30f to 40f, q[0])
    }
}
