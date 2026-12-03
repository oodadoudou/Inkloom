package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class CspAntiAliasTest {
    @Test fun modesAreNormalizedAndNoneUsesHardCoverage() {
        assertEquals(CspAntiAlias.NONE, CspAntiAlias.normalize(-8))
        assertEquals(CspAntiAlias.STRONG, CspAntiAlias.normalize(12))
        assertEquals(0f, CspAntiAlias.shapeCoverage(.49f, CspAntiAlias.NONE), 0f)
        assertEquals(1f, CspAntiAlias.shapeCoverage(.5f, CspAntiAlias.NONE), 0f)
    }

    @Test fun invalidCoverageCannotPoisonRasterMath() {
        assertEquals(0f, CspAntiAlias.shapeCoverage(Float.NaN, CspAntiAlias.STRONG), 0f)
        assertEquals(0f, CspAntiAlias.shapeCoverage(Float.NEGATIVE_INFINITY, CspAntiAlias.MEDIUM), 0f)
        assertEquals(1f, CspAntiAlias.shapeCoverage(2f, CspAntiAlias.WEAK), 0f)
    }
}
