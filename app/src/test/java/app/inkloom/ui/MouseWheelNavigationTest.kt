package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MouseWheelNavigationTest {
    @Test fun wheelScrollsShiftScrollsSidewaysCtrlZooms() {
        assertEquals(WheelStep.Pan(0f, 48f), MouseWheelNavigation.step(1f, 0f, ctrl = false, shift = false, pixelsPerNotch = 48f))
        assertEquals(WheelStep.Pan(0f, -48f), MouseWheelNavigation.step(-1f, 0f, false, false, 48f))
        assertEquals(WheelStep.Pan(48f, 0f), MouseWheelNavigation.step(1f, 0f, false, shift = true, pixelsPerNotch = 48f))
        assertEquals(WheelStep.Pan(-48f, 0f), MouseWheelNavigation.step(0f, 1f, false, false, 48f))
        val zoom = MouseWheelNavigation.step(1f, 0f, ctrl = true, shift = false, pixelsPerNotch = 48f) as WheelStep.Zoom
        assertTrue(zoom.factor > 1f)
        val out = MouseWheelNavigation.step(-1f, 0f, true, false, 48f) as WheelStep.Zoom
        assertEquals(1f, zoom.factor * out.factor, 1e-5f)
    }

    @Test fun nothingToDo() {
        assertNull(MouseWheelNavigation.step(0f, 0f, false, false, 48f))
        assertNull(MouseWheelNavigation.step(Float.NaN, 0f, false, false, 48f))
        assertNull(MouseWheelNavigation.step(0f, 1f, ctrl = true, shift = false, pixelsPerNotch = 48f))
    }
}
