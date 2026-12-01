package app.inkloom.color

import app.inkloom.document.AdjustmentCurvePoint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The CMYK sliders follow a previewed profile, and a tone curve changes the inks the preview shows. */
class CmykPreviewTest {
    @After fun reset() { ColorSliders.cmykConversion = null }

    @Test fun cmykSlidersReadAndSetInksThroughTheProfile() {
        // A stand-in profile: every colour is 10 % cyan; inks come back as mid grey.
        ColorSliders.cmykConversion = object : CmykConversion {
            override fun toCmyk(argb: Int) = Cmyk(.1f, 0f, 0f, 0f)
            override fun fromCmyk(cmyk: Cmyk, alpha: Int) = (alpha shl 24) or 0x808080
        }
        assertEquals(listOf(10f, 0f, 0f, 0f), ColorSliders.values(ColorSliderMode.CMYK, 0xFFFF0000.toInt()))
        assertEquals(0xFF808080.toInt(), ColorSliders.color(ColorSliderMode.CMYK, listOf(50f, 50f, 50f, 0f)))
        ColorSliders.cmykConversion = null
        assertEquals(listOf(0f, 100f, 100f, 0f), ColorSliders.values(ColorSliderMode.CMYK, 0xFFFF0000.toInt()))
    }

    @Test fun aToneCurveChangesTheInks() {
        val lighter = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, .5f))
        val table = CmykToneCurves.table(lighter)
        assertEquals(0, table[0]); assertEquals(128, table[255])
        assertNull("identity curves need no ink pass", CmykToneCurves.normalized(List(4) { CmykToneCurves.IDENTITY }))
    }
}
