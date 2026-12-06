package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorMixTest {
    @Test fun `sut brushes take their mixing mode from the running color flag and an all-zero paint`() {
        assertEquals(null, ColorMixMode.inferFromSut(false, .5f, .5f, true))
        assertEquals(ColorMixMode.RUNNING_COLOR, ColorMixMode.inferFromSut(true, .6f, .75f, true))
        assertEquals(ColorMixMode.SMEAR, ColorMixMode.inferFromSut(true, 0f, 0f, false))
        assertEquals(ColorMixMode.BLEND, ColorMixMode.inferFromSut(true, .74f, 1f, false))
    }
}
