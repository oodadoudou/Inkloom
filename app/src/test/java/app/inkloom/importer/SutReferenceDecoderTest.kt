package app.inkloom.importer

import app.inkloom.brushpresetv5.AntiOverflowScaling
import app.inkloom.brushpresetv5.AntiOverflowSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SutReferenceDecoderTest {
    @Test fun `a CSP brush that stops at reference lines keeps every anti-overflow setting`() {
        // The Variant row of a real CSP watercolour brush with Anti-overflow on.
        val row = mapOf("BrushUseReferLayer" to 1f, "FillReferVectorCenter" to 1f, "FillColorMargin" to 10f, "FillUseExpand" to 1f,
            "FillExpandLength" to 10f, "FillExpandLengthUnit" to 0f, "FillExpandType" to 2f)
        val settings = SutReferenceDecoder.antiOverflow { name, default -> row[name] ?: default }
        assertEquals(AntiOverflowSettings(enabled = true, vectorPath = true, colorMargin = .1f, areaScaling = true,
            areaScalingPixels = 10f, scalingMode = AntiOverflowScaling.DARKEST), settings)
    }

    @Test fun `a brush with nothing set imports none, and an old file without the columns too`() {
        val row = mapOf("BrushUseReferLayer" to 0f, "FillColorMargin" to 10f, "FillUseExpand" to 0f, "FillExpandLength" to 10f)
        assertNull(SutReferenceDecoder.antiOverflow { name, default -> row[name] ?: default })
        assertNull(SutReferenceDecoder.antiOverflow { _, default -> default })
        assertNull(SutReferenceDecoder.erase { _, default -> default })
    }

    @Test fun `an eraser set to erase all layers keeps it`() {
        val row = mapOf("BrushEraseAllLayer" to 1f)
        assertEquals(true, SutReferenceDecoder.erase { name, default -> row[name] ?: default }?.allLayers)
    }
}
