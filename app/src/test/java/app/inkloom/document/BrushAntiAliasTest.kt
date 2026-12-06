package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class BrushAntiAliasTest {
    @Test fun modesAreNormalizedAndNoneUsesHardCoverage() {
        assertEquals(BrushAntiAlias.NONE, BrushAntiAlias.normalize(-8))
        assertEquals(BrushAntiAlias.STRONG, BrushAntiAlias.normalize(12))
        assertEquals(0f, BrushAntiAlias.shapeCoverage(.49f, BrushAntiAlias.NONE), 0f)
        assertEquals(1f, BrushAntiAlias.shapeCoverage(.5f, BrushAntiAlias.NONE), 0f)
    }

    @Test fun invalidCoverageCannotPoisonRasterMath() {
        assertEquals(0f, BrushAntiAlias.shapeCoverage(Float.NaN, BrushAntiAlias.STRONG), 0f)
        assertEquals(0f, BrushAntiAlias.shapeCoverage(Float.NEGATIVE_INFINITY, BrushAntiAlias.MEDIUM), 0f)
        assertEquals(1f, BrushAntiAlias.shapeCoverage(2f, BrushAntiAlias.WEAK), 0f)
    }
}
