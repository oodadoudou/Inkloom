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
    }
}
