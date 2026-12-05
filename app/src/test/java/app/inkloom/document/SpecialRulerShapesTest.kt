package app.inkloom.document

import app.inkloom.settings.PolylineCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SpecialRulerShapesTest {
    @Test fun aWideConcentricRulerKeepsAStrokeOnItsEllipse() {
        // Rings twice as wide as tall, on a 1000 × 1000 page; the stroke starts 100 px right of the centre.
        val state = SpecialRuler(mode = SpecialRulerMode.CONCENTRIC, centerX = .5f, centerY = .5f, aspect = 2f).state()
        val constraint = SpecialRulers.constraintAt(state, .6f, .5f, .6f, .45f, 1000f, 1000f)!!
        val top = constraint.apply(.5f, .3f)
        assertEquals("straight above the centre the ring is half as far out", .45f, top.y, .001f)
        assertEquals(.5f, top.x, .001f)
    }

    @Test fun aTurnedConcentricRulerTurnsItsRings() {
        val state = SpecialRuler(mode = SpecialRulerMode.CONCENTRIC, centerX = .5f, centerY = .5f, aspect = 2f, angleDegrees = 90f).state()
        val constraint = SpecialRulers.constraintAt(state, .5f, .6f, .52f, .6f, 1000f, 1000f)!!
        val side = constraint.apply(.8f, .5f)
        assertEquals("turned a quarter, the long axis is vertical", .55f, side.x, .001f)
    }

    @Test fun aSplineCurveRulerRunsThroughEveryPlacedPoint() {
        val points = listOf(.1f, .5f, .3f, .3f, .5f, .6f, .7f, .4f)
        val ruler = SpecialRuler(mode = SpecialRulerMode.PARALLEL_CURVE, curve = points, curveKind = PolylineCurve.SPLINE)
        val line = SpecialCurveRulers.reference(ruler.state().curve, 1000f, 1000f, PolylineCurve.SPLINE)
        points.chunked(2).forEach { (x, y) ->
            assertTrue("passes through ($x, $y)", line.any { hypot(it.x - x * 1000f, it.y - y * 1000f) < 1.5f })
        }
    }
}
