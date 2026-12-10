package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BrushSizeScaleTest {
    @Test fun rangesMatchTheMultipliers() {
        assertEquals(listOf("×0.1", "×1", "×5", "×10", "×50"), BrushSizeScale.entries.map { it.label })
        assertEquals(.5f..10f, BrushSizeScale.X0_1.range)
        assertEquals(1f..100f, BrushSizeScale.X1.range)
        assertEquals(1f..500f, BrushSizeScale.X5.range)
        assertEquals(10f..1000f, BrushSizeScale.X10.range)
        assertEquals(50f..5000f, BrushSizeScale.X50.range)
    }

    @Test fun theBarFallsBackToARangeThatHoldsTheSize() {
        assertEquals(BrushSizeScale.X1, BrushSizeScale.shown(null, 50f))
        assertEquals(BrushSizeScale.X1, BrushSizeScale.shown(null, 6f))
        assertEquals(BrushSizeScale.X0_1, BrushSizeScale.shown(null, .7f))
        assertEquals(BrushSizeScale.X5, BrushSizeScale.shown(null, 300f))
        assertEquals(BrushSizeScale.X50, BrushSizeScale.shown(null, 4000f))
        assertEquals(BrushSizeScale.X10, BrushSizeScale.shown(BrushSizeScale.X10, 50f))
        // A chosen ×1 does not clamp a 300 px brush: the bar shows ×5 for it.
        assertEquals(BrushSizeScale.X5, BrushSizeScale.shown(BrushSizeScale.X1, 300f))
    }

    @Test fun choosingARangeBringsTheSizeIntoIt() {
        assertEquals(100f, BrushSizeScale.sizeAfterChoosing(BrushSizeScale.X1, 300f))
        assertEquals(50f, BrushSizeScale.sizeAfterChoosing(BrushSizeScale.X50, 6f))
        assertEquals(6f, BrushSizeScale.sizeAfterChoosing(BrushSizeScale.X1, 6f))
    }

    @Test fun decodesStoredNames() {
        assertEquals(BrushSizeScale.X5, BrushSizeScale.decode("X5"))
        assertEquals(null, BrushSizeScale.decode(null))
        assertEquals(null, BrushSizeScale.decode("bogus"))
    }
}
