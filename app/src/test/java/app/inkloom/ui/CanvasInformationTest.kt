package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanvasInformationTest {
    @Test fun `pointer and selection are in canvas pixels`() {
        val information = CanvasInformation.of(.5f to .25f, floatArrayOf(.1f, .2f, .6f, .4f), 2000, 1000, null)
        assertEquals(1000, information.pointerX)
        assertEquals(250, information.pointerY)
        assertEquals(1000, information.selectionWidth)
        assertEquals(200, information.selectionHeight)
        assertNull(information.angle)
    }

    @Test fun `off the canvas or with nothing selected the fields are empty`() {
        val information = CanvasInformation.of(1.2f to .5f, null, 2000, 1000, null)
        assertNull(information.pointerX)
        assertNull(information.selectionWidth)
        assertEquals(CanvasInformation(), CanvasInformation.of(null, floatArrayOf(.3f, .3f, .3f, .3f), 2000, 1000, null))
        assertEquals("the far edge is still the last pixel", 1999, CanvasInformation.of(1f to 1f, null, 2000, 1000, null).pointerX)
    }

    @Test fun `the transform angle reads from -180 to 180`() {
        assertEquals(-170f, CanvasInformation.of(null, null, 10, 10, 190f).angle!!, .001f)
        assertEquals(15f, CanvasInformation.of(null, null, 10, 10, 375f).angle!!, .001f)
        assertEquals(-90f, CanvasInformation.of(null, null, 10, 10, -90f).angle!!, .001f)
    }
}
