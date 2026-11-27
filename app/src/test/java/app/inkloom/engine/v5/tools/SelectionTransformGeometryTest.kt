package app.inkloom.engine.v5.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionTransformGeometryTest {
    private val box = SelectionTransformPose(100f, 100f, 80f, 40f)

    @Test fun perspectiveNarrowsTheTopEdgeAboutItsMiddle() {
        val pose = requireNotNull(box.perspective(SelectionTransformNode.TOP_LEFT, 10f, 0f))
        val q = pose.sourceCorners()
        assertEquals(70f, q[0].first, 1e-3f)
        assertEquals("the top-right corner comes in by as much", 130f, q[1].first, 1e-3f)
        assertEquals("the bottom edge stays", 60f, q[3].first, 1e-3f)
        assertEquals(140f, q[2].first, 1e-3f)
        val tall = box.perspective(SelectionTransformNode.TOP_LEFT, 0f, 5f)!!.sourceCorners()
        assertEquals("a vertical drag moves the corner below the other way", 115f, tall[3].second, 1e-3f)
    }

    @Test fun typedScaleAndAngleKeepTheReferencePointWhereItIs() {
        // Reference point at the box's left edge middle.
        val scaled = box.scaledAbout(60f, 100f, 160f, 40f, 0f)!!
        assertEquals(200f to 100f, scaled.scalePercent(box))
        assertEquals("the left edge stays put", 60f, scaled.centerX - scaled.width / 2f, 1e-3f)
        val turned = box.scaledAbout(100f, 100f, 80f, 40f, 90f)!!
        assertEquals(100f, turned.centerX, 1e-3f)
        assertEquals(90f, turned.angle, 1e-3f)
    }
}
