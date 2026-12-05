package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

/** A finger line on a vector layer keeps the taper it was drawn with, so editing or re-rendering it does not fatten its ends. */
class VectorFingerTaperTest {
    private val line = (0..100 step 10).flatMap { listOf(it.toFloat(), 0f, 1f) }

    @Test fun theEndsFallToNothingAndTheMiddleKeepsFullPressure() {
        val tapered = VectorFingerTaper.apply(line, 20f)
        val pressures = tapered.filterIndexed { i, _ -> i % 3 == 2 }
        assertEquals(listOf(0f, .5f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, .5f, 0f), pressures)
        assertEquals("positions are kept", line.filterIndexed { i, _ -> i % 3 != 2 }, tapered.filterIndexed { i, _ -> i % 3 != 2 })
    }

    @Test fun noTaperLeavesTheLineAsDrawn() {
        assertEquals(line, VectorFingerTaper.apply(line, 0f))
    }
}
