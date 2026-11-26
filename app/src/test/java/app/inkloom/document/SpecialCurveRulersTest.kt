package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialCurveRulersTest {
    private val size = 1000f
    private val arc = listOf(SpecialRulerPoint(.25f, .56f), SpecialRulerPoint(.5f, .44f), SpecialRulerPoint(.75f, .56f))

    private fun state(mode: SpecialRulerMode, curve: List<SpecialRulerPoint> = arc, centerX: Float = .5f, centerY: Float = .5f) =
        SpecialRulerState(mode, centerX = centerX, centerY = centerY, curve = curve)

    @Test fun referenceCurvePassesThroughAllThreePoints() {
        val reference = SpecialCurveRulers.reference(arc, size, size)
        listOf(reference.first(), reference[reference.size / 2], reference.last()).zip(arc).forEach { (sample, point) ->
            assertEquals(point.x * size, sample.x, .01f)
            assertEquals(point.y * size, sample.y, .01f)
        }
    }

    @Test fun parallelCurveFollowsTheTranslatedCurve() {
        val constraint = SpecialRulers.constraintAt(state(SpecialRulerMode.PARALLEL_CURVE), .5f, .3f, .52f, .3f, size, size)!!
        val start = constraint.apply(.5f, .3f)
        assertEquals(.5f, start.x, .002f); assertEquals(.3f, start.y, .002f)
        // The curve's end sits 140 px higher on the copy; a point just off it lands there.
        val end = constraint.apply(.7431f, .4272f)
        assertEquals(.75f, end.x, .005f); assertEquals(.42f, end.y, .005f)
    }

    @Test fun multipleCurveKeepsAConstantDistanceFromTheCurve() {
        val constraint = SpecialRulers.constraintAt(state(SpecialRulerMode.MULTIPLE_CURVE), .5f, .3f, .52f, .3f, size, size)!!
        val reference = SpecialCurveRulers.extended(SpecialCurveRulers.reference(arc, size, size), 4000f)
        listOf(.3f to .4f, .6f to .3f, .7f to .35f).forEach { (x, y) ->
            val snapped = constraint.apply(x, y)
            val distance = SpecialCurveRulers.nearest(reference, snapped.x * size, snapped.y * size)!!.distance
            assertEquals(140f, distance, 3f)
        }
    }

    @Test fun radialCurveTurnsTheCurveAboutTheCentre() {
        val spoke = listOf(SpecialRulerPoint(.6f, .5f), SpecialRulerPoint(.7f, .45f), SpecialRulerPoint(.8f, .5f))
        val reference = SpecialCurveRulers.reference(spoke, size, size)
        val (turn, scale) = SpecialCurveRulers.radialMatch(reference, 500f, 500f, 500f, 300f)!!
        assertEquals(1f, scale, .0001f)
        val turned = SpecialCurveRulers.similarity(reference, 500f, 500f, turn, scale)
        assertTrue(SpecialCurveRulers.nearest(turned, 500f, 300f)!!.distance < 1f)
        // Beyond the curve's reach the copy is scaled up to meet the pen.
        val (_, far) = SpecialCurveRulers.radialMatch(reference, 500f, 500f, 500f, 50f)!!
        assertEquals(450f / 300f, far, .01f)
        val constraint = SpecialRulers.constraintAt(state(SpecialRulerMode.RADIAL_CURVE, spoke), .5f, .3f, .5f, .28f, size, size)!!
        val start = constraint.apply(.5f, .3f)
        assertEquals(.5f, start.x, .002f); assertEquals(.3f, start.y, .002f)
        assertNull(SpecialCurveRulers.radialMatch(reference, 500f, 500f, 500f, 500f))
    }

    @Test fun curveIsNormalizedStoredAndRestored() {
        val normalized = SpecialRulerState(SpecialRulerMode.PARALLEL_CURVE, centerX = .4f, centerY = .6f).normalized()
        assertEquals(SpecialCurveRulers.defaultCurve(.4f, .6f), normalized.curve)
        val flat = SpecialCurveRulers.flatten(arc)
        assertEquals(arc, SpecialCurveRulers.unflatten(SpecialCurveRulers.decode(SpecialCurveRulers.encode(flat))))
        assertEquals(emptyList<Float>(), SpecialCurveRulers.decode("1,2,x"))
        assertEquals(emptyList<Float>(), SpecialCurveRulers.decode(null))
        assertEquals(emptyList<SpecialRulerPoint>(), SpecialCurveRulers.unflatten(listOf(1f, 2f)))
    }

    @Test fun curveHandlesAreHitAndMoved() {
        val editing = state(SpecialRulerMode.RADIAL_CURVE).copy(editing = true)
        assertEquals(SpecialRulerHandle.CURVE_END, SpecialRulers.hitHandle(editing, 752f, 558f, size, size, 20f, 120f))
        assertEquals(SpecialRulerHandle.CENTER, SpecialRulers.hitHandle(editing, 500f, 505f, size, size, 20f, 120f))
        assertNull(SpecialRulers.hitHandle(editing.copy(mode = SpecialRulerMode.PARALLEL_CURVE), 500f, 505f, size, size, 20f, 120f))
        val moved = SpecialRulers.moveHandle(editing, SpecialRulerHandle.CURVE_MIDDLE, 500f, 300f, size, size)
        assertEquals(SpecialRulerPoint(.5f, .3f), moved.curve[1])
        assertEquals(arc[0], moved.curve[0])
    }

    @Test fun guideFamiliesAreDrawable() {
        listOf(SpecialRulerMode.PARALLEL_CURVE, SpecialRulerMode.MULTIPLE_CURVE, SpecialRulerMode.RADIAL_CURVE).forEach { mode ->
            val family = SpecialCurveRulers.guideFamily(state(mode), size, size, 64f)
            assertTrue(family.size > 3)
            assertTrue(family.all { line -> line.all { it.x.isFinite() && it.y.isFinite() } })
        }
    }

    @Test fun shortMovementsStayFree() {
        assertNull(SpecialRulers.constraintAt(state(SpecialRulerMode.PARALLEL_CURVE), .5f, .3f, .5005f, .3f, size, size))
        assertNotNull(SpecialRulers.constraintAt(state(SpecialRulerMode.PARALLEL_CURVE), .5f, .3f, .52f, .3f, size, size))
    }
}
