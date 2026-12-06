package app.inkloom.document

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.TabletInputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerPropertyDefaultsTest {
    @Test
    fun registeredBorderAndToneComeBackWhenSwitchedOn() {
        val edge = LayerBorderEffect.Edge(widthPx = 9f, colorArgb = 0xFF112233)
        val tone = LayerToneEffect.STANDARD.copy(linesPerInch = 85f)
        val defaults = LayerPropertyDefaults().registered(LayerPropertyEffects(border = edge, tone = tone))
        // Survives the preferences round trip.
        val stored = CanvasPreferences.decode(CanvasPreferences(layerPropertyDefaults = defaults).encode()).layerPropertyDefaults

        val on = LayerPropertyToggle.toggled(LayerPropertyEffects(), LayerPropertyToggle.Kind.BORDER, stored)
        assertEquals(edge, on.border)
        assertEquals(tone, LayerPropertyToggle.toggled(LayerPropertyEffects(), LayerPropertyToggle.Kind.TONE, stored).tone)
        // Nothing registered: the standard values.
        assertEquals(LayerBorderEffect.Edge.STANDARD, LayerPropertyToggle.toggled(LayerPropertyEffects(), LayerPropertyToggle.Kind.BORDER).border)
    }

    @Test
    fun registeredExtractLineSettingsComeBackWhenSwitchedOn() {
        val lines = LayerLineExtract(edge = 70f, widthPx = 3f, noisePx = 5)
        val defaults = LayerPropertyDefaults().registered(LayerPropertyEffects(lines = lines))
        val stored = CanvasPreferences.decode(CanvasPreferences(layerPropertyDefaults = defaults).encode()).layerPropertyDefaults
        assertEquals(lines, LayerPropertyToggle.toggled(LayerPropertyEffects(), LayerPropertyToggle.Kind.LINES, stored).lines)
        assertEquals(LayerLineExtract(), LayerPropertyToggle.toggled(LayerPropertyEffects(), LayerPropertyToggle.Kind.LINES).lines)
    }

    @Test
    fun registeringAWatercolorBorderKeepsTheEdgeDefault() {
        val edge = LayerBorderEffect.Edge(widthPx = 9f)
        val defaults = LayerPropertyDefaults().registered(LayerPropertyEffects(border = edge))
            .registered(LayerPropertyEffects(border = LayerBorderEffect.Watercolor(rangePx = 12f)))
        assertEquals(edge, defaults.edge)
        assertEquals(12f, defaults.watercolor.rangePx)
    }

    @Test
    fun tabletOnlyLeavesFingersOffAndGestureOnlyLeavesThePenOff() {
        assertTrue(TabletInputMode.TABLET_ONLY.ignores(pen = false))
        assertFalse(TabletInputMode.TABLET_ONLY.ignores(pen = true))
        assertTrue(TabletInputMode.GESTURE_ONLY.ignores(pen = true))
        assertFalse(TabletInputMode.TABLET_AND_GESTURE.ignores(pen = true) || TabletInputMode.TABLET_AND_GESTURE.ignores(pen = false))
    }
}
