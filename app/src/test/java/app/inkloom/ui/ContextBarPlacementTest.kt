package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ContextBarPlacementTest {
    @Test fun aDragStaysInsideTheCanvasArea() {
        // 1000 × 700 area, 600 × 52 bar: 184 dp of reach either side, 616 dp up, none down.
        assertEquals(184f to -616f, ContextBarPlacement.bounded(900f, -2000f, 1000f, 700f, 600f, 52f))
        assertEquals(-184f to 0f, ContextBarPlacement.bounded(-900f, 300f, 1000f, 700f, 600f, 52f))
    }

    @Test fun aBarWiderThanTheAreaStaysCentred() {
        assertEquals(0f to -10f, ContextBarPlacement.bounded(50f, -10f, 500f, 700f, 600f, 52f))
    }

    @Test fun releasedNearTheCentreLineItCentres() {
        assertEquals(0f to -120f, ContextBarPlacement.released(20f, -120f, 1000f, 700f, 600f, 52f))
        assertEquals(30f to -120f, ContextBarPlacement.released(30f, -120f, 1000f, 700f, 600f, 52f))
    }

    @Test fun aPlaceSavedOnALargerScreenIsPulledBackIn() {
        assertEquals(-34f to -400f, ContextBarPlacement.released(-600f, -900f, 700f, 500f, 600f, 68f))
    }
}
