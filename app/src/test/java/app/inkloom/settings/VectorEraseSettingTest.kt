package app.inkloom.settings

import app.inkloom.document.VectorEraseMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VectorEraseSettingTest {
    @Test fun eachModeRoundTripsThroughTheSettings() {
        VectorEraseMode.entries.forEach { mode -> assertEquals(mode, AppSettings().withVectorEraseMode(mode).vectorEraseMode) }
    }

    @Test fun upToIntersectionWinsAndOlderSettingsKeepTheirMode() {
        assertEquals(VectorEraseMode.TOUCHED_AREA, AppSettings().vectorEraseMode)
        assertEquals(VectorEraseMode.WHOLE_LINE, AppSettings(vectorEraseWholeLine = true).vectorEraseMode)
        assertEquals(VectorEraseMode.UP_TO_INTERSECTION, AppSettings(vectorEraseWholeLine = true, vectorEraseUpToIntersection = true).vectorEraseMode)
        assertFalse(AppSettings(vectorEraseWholeLine = true).withVectorEraseMode(VectorEraseMode.UP_TO_INTERSECTION).vectorEraseWholeLine)
    }
}
