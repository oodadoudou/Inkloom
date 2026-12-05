package app.inkloom.settings

import app.inkloom.engine.v5.fill.ContourShade
import org.junit.Assert.assertEquals
import org.junit.Test

class ContourSubToolSettingsTest {
    @Test fun eachContourSubToolKeepsItsOwnSettings() {
        val start = CanvasPreferences().copy(contour = ContourPaintSettings(closeGapPixels = 12f))
        val lightest = start.withContourSubTool(ContourShade.LIGHTEST)
        assertEquals(ContourShade.LIGHTEST, lightest.contour.shade)
        assertEquals("a sub tool not yet used starts at CSP's defaults", 4f, lightest.contour.closeGapPixels, 0f)
        val changed = lightest.copy(contour = lightest.contour.copy(tolerance = .3f))
        val back = CanvasPreferences.decode(changed.withContourSubTool(ContourShade.CONTOUR).encode())
        assertEquals(12f, back.contour.closeGapPixels, 0f)
        assertEquals(.3f, back.withContourSubTool(ContourShade.LIGHTEST).contour.tolerance, 0f)
    }
}
