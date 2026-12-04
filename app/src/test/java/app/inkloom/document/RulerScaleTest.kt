package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RulerScaleTest {
    @Test
    fun millimetreScaleMarksEveryMillimetreWithLongMarksEachCentimetre() {
        // 300 dpi: a 2 cm ruler is about 236 page pixels.
        val ticks = RulerScale(RulerScaleUnit.MM).ticks(300f / 2.54f * 2f, 300f)
        assertEquals(21, ticks.size)
        assertEquals(listOf(0, 10, 20), ticks.withIndex().filter { it.value.major }.map { it.index })
        assertEquals(300f / 25.4f, ticks[1].at, .01f)
    }

    @Test
    fun equalDivisionSplitsTheRulerIntoItsNumberOfParts() {
        val ticks = RulerScale(RulerScaleUnit.EQUAL, divisions = 4).ticks(400f, 300f)
        assertEquals(listOf(0f, 100f, 200f, 300f, 400f), ticks.map { it.at })
    }

    @Test
    fun quadraticRulerRunsThroughItsAnchorsAndBendsTowardItsControlPoint() {
        val curve = RulerCurves.sampled(RulerPathKind.QUADRATIC, floatArrayOf(0f, 0f, 50f, 100f, 100f, 0f))
        assertEquals(0f, curve[0], 0f); assertEquals(0f, curve[1], 0f)
        assertEquals(100f, curve[curve.size - 2], .001f); assertEquals(0f, curve.last(), .001f)
        // The midpoint of a quadratic Bezier is halfway to its control point.
        val mid = curve.size / 2
        assertTrue((1 until curve.size / 2).any { kotlin.math.abs(curve[it * 2] - 50f) < .5f && kotlin.math.abs(curve[it * 2 + 1] - 50f) < .5f })
        assertTrue(mid > 2)
    }
}
