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

    @Test fun `color stretch starts a stroke with the paint the pressure gives`() {
        assertEquals("full pressure: the drawing colour as it is", 1f, ColorMixing.stretched(.4f, 1f, 0f), 1e-6f)
        assertEquals("a light touch lays little", .1f, ColorMixing.stretched(.4f, .1f, 0f), 1e-6f)
        assertEquals("past the stretch: the authored share", .4f * .5f, ColorMixing.stretched(.4f, .5f, 1f), 1e-6f)
        assertEquals("no paint of its own", 0f, ColorMixing.stretched(0f, 1f, 0f), 0f)
    }
}
