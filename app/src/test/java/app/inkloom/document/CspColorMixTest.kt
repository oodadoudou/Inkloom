package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class CspColorMixTest {
    @Test fun `sut brushes take their mixing mode from the running color flag and an all-zero paint`() {
        assertEquals(null, CspColorMixMode.inferFromSut(false, .5f, .5f, true))
        assertEquals(CspColorMixMode.RUNNING_COLOR, CspColorMixMode.inferFromSut(true, .6f, .75f, true))
        assertEquals(CspColorMixMode.SMEAR, CspColorMixMode.inferFromSut(true, 0f, 0f, false))
        assertEquals(CspColorMixMode.BLEND, CspColorMixMode.inferFromSut(true, .74f, 1f, false))
    }
}
