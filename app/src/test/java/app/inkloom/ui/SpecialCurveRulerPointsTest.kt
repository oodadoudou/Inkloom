package app.inkloom.ui

import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.RulerToolExtras
import app.inkloom.settings.SpecialRulerKind
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SpecialCurveRulerPointsTest {
    private val three = listOf(.1f, .5f, .3f, .2f, .6f, .5f)

    @Test fun aBezierCurveRulerNeedsOneWholeSegment() {
        val cubic = RulerToolExtras(special = SpecialRulerKind.PARALLEL_CURVE, specialCurve = PolylineCurve.CUBIC)
        assertNull("three points make no cubic segment", RulerCreation.specialCurve(cubic, three))
        assertNotNull(RulerCreation.specialCurve(cubic, three + listOf(.8f, .6f)))
        assertNotNull(RulerCreation.specialCurve(cubic.copy(specialCurve = PolylineCurve.QUADRATIC), three))
        assertNotNull(RulerCreation.specialCurve(cubic.copy(specialCurve = PolylineCurve.SPLINE), three.take(4)))
    }
}
