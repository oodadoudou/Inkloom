package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class BrushGapTest {
    @Test fun fixedUsesStoredRatioAndAutomaticModesIgnoreIt() {
        assertEquals(.42f, BrushGap.ratio(BrushGap.FIXED, .42f), .0001f)
        assertEquals(.12f, BrushGap.ratio(BrushGap.WIDE, .01f), .0001f)
        assertEquals(.08f, BrushGap.ratio(BrushGap.NORMAL, 1.8f), .0001f)
        assertEquals(.04f, BrushGap.ratio(BrushGap.NARROW, .9f), .0001f)
    }

    @Test fun schemaModesFollowWideNormalNarrowOrdering() {
        assertEquals("Fixed", BrushGap.displayName(0))
        assertEquals("Wide", BrushGap.displayName(1))
        assertEquals("Normal", BrushGap.displayName(2))
        assertEquals("Narrow", BrushGap.displayName(3))
    }
}
