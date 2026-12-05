package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fill works on a sample of the page at most 1600 px a side; a large page's settings must survive the scaling. */
class FillSampleScaleTest {
    @Test fun closeGapAndAreaScalingStillActOnALargePage() {
        val scale = 1600f / 8192f
        for (pixels in 1..5) {
            assertTrue("Close gap $pixels px became off", FloodFill.samplePixels(pixels.toFloat(), scale) >= 1)
            assertTrue("Area scaling -$pixels px became off", FloodFill.samplePixels(-pixels.toFloat(), scale) <= -1)
        }
        assertEquals(0, FloodFill.samplePixels(0f, scale))
        assertEquals(12, FloodFill.samplePixels(64f, scale))
        assertEquals(10, FloodFill.samplePixels(10f, 1f))
    }
}
