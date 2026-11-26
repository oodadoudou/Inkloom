package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValueBarMathTest {
    private val range = 0f..100f

    @Test fun aDragAcrossTheWholeBarSpansTheWholeRange() {
        assertEquals(100f, ValueBarMath.dragged(0f, range, 400f, 400f, 0f, 48f), .001f)
        assertEquals(25f, ValueBarMath.dragged(50f, range, -100f, 400f, 0f, 48f), .001f)
    }

    @Test fun draggingAwayFromTheBarIsFiner() {
        val onBar = ValueBarMath.dragged(50f, range, 40f, 400f, 0f, 48f) - 50f
        val away = ValueBarMath.dragged(50f, range, 40f, 400f, 48f, 48f) - 50f
        val farAway = ValueBarMath.dragged(50f, range, 40f, 400f, 144f, 48f) - 50f
        assertEquals(onBar / 2f, away, .001f)
        assertEquals(onBar / 4f, farAway, .001f)
    }

    @Test fun valuesStayInRange() {
        assertEquals(100f, ValueBarMath.dragged(90f, range, 1000f, 400f, 0f, 48f), 0f)
        assertEquals(0f, ValueBarMath.dragged(10f, range, -1000f, 400f, 0f, 48f), 0f)
        assertEquals(0f, ValueBarMath.fraction(-5f, range), 0f)
        assertEquals(.5f, ValueBarMath.fraction(50f, range), 0f)
        assertEquals("an empty bar does nothing", 30f, ValueBarMath.dragged(30f, range, 50f, 0f, 0f, 48f), 0f)
    }

    @Test fun theSquareRootCurveIsFinerAtTheSmallEnd() {
        val sizes = .5f..400f
        assertEquals(.5f, ValueBarMath.sqrtValue(0f, sizes), .001f)
        assertEquals(400f, ValueBarMath.sqrtValue(1f, sizes), .001f)
        assertTrue("the first half of the bar covers a quarter of the sizes", ValueBarMath.sqrtValue(.5f, sizes) < 101f)
        listOf(1f, 12f, 120f, 399f).forEach { size ->
            assertEquals(size, ValueBarMath.sqrtValue(ValueBarMath.sqrtFraction(size, sizes), sizes), .01f)
        }
    }

    @Test fun typedEntriesAreReadAsNumbers() {
        assertEquals(42f, ValueBarMath.parsed(" 42 ", range))
        assertEquals(42.5f, ValueBarMath.parsed("42,5%", range))
        assertEquals(12f, ValueBarMath.parsed("12 px", range))
        assertEquals("clamped", 100f, ValueBarMath.parsed("250", range))
        assertNull(ValueBarMath.parsed("abc", range))
        assertTrue(ValueBarMath.parsed("", range) == null)
        assertEquals(-90f, ValueBarMath.parsed("-90°", -180f..180f))
        assertNull("not a usable number", ValueBarMath.parsed("NaN", range))
        assertNull(ValueBarMath.parsed("Infinity", range))
        assertEquals("clamped below", 0f, ValueBarMath.parsed("-5", range))
    }

    @Test fun typingAPercentOfAUnitValueReadsItAsAPercent() {
        val unit = 0f..1f
        assertTrue(ValueBarMath.percentOfUnit("35%", unit))
        assertTrue("a force up to 200%", ValueBarMath.percentOfUnit("150%", 0f..2f))
        assertTrue("a 5..100 opacity bar is already in percent", !ValueBarMath.percentOfUnit("40%", 5f..100f))
        assertTrue(!ValueBarMath.percentOfUnit("12 px", 0f..64f))
        assertEquals(.5f, ValueBarMath.typed("50", unit, percentOfUnit = true)!!, .0001f)
        assertEquals(.425f, ValueBarMath.typed("42,5 %", unit, percentOfUnit = true)!!, .0001f)
        assertEquals("clamped", 1f, ValueBarMath.typed("150", unit, percentOfUnit = true))
        assertEquals("clamped", 0f, ValueBarMath.typed("-3", unit, percentOfUnit = true))
        assertEquals(1.5f, ValueBarMath.typed("150", 0f..2f, percentOfUnit = true)!!, .0001f)
        assertEquals(37f, ValueBarMath.typed("37", 0f..64f, percentOfUnit = false))
        assertNull(ValueBarMath.typed("", unit, percentOfUnit = true))
        assertEquals("35", ValueBarMath.editable("35%"))
        assertEquals("12.5", ValueBarMath.editable("12.5 px"))
        assertEquals("-90", ValueBarMath.editable("-90°"))
    }

    @Test fun aStepMovesToTheNextGridPointAndStaysInRange() {
        assertEquals(13f, ValueBarMath.stepped(12f, 1f..200f, 1f, 1), .0001f)
        assertEquals(11f, ValueBarMath.stepped(12f, 1f..200f, 1f, -1), .0001f)
        assertEquals("between grid points it lands on one", 13f, ValueBarMath.stepped(12.4f, 1f..200f, 1f, 1), .0001f)
        assertEquals(12f, ValueBarMath.stepped(12.4f, 1f..200f, 1f, -1), .0001f)
        assertEquals(.36f, ValueBarMath.stepped(.35f, 0f..1f, .01f, 1), .0001f)
        assertEquals(.34f, ValueBarMath.stepped(.35f, 0f..1f, .01f, -1), .0001f)
        assertEquals(.45f, ValueBarMath.stepped(.35f, 0f..1f, .01f, 10), .0001f)
        assertEquals("clamped at the top", 1f, ValueBarMath.stepped(.995f, 0f..1f, .01f, 1), 0f)
        assertEquals("clamped at the bottom", 1f, ValueBarMath.stepped(1f, 1f..200f, 1f, -1), 0f)
        assertEquals("the grid counts from the range start", 5.5f, ValueBarMath.stepped(4.5f, .5f..400f, 1f, 1), .0001f)
        assertEquals("no step leaves the value", 12f, ValueBarMath.stepped(12f, 1f..200f, 0f, 1), 0f)
        assertEquals(.01f, ValueBarMath.defaultStep(0f..1f), 0f)
        assertEquals(1f, ValueBarMath.defaultStep(1f..500f), 0f)
    }
}
