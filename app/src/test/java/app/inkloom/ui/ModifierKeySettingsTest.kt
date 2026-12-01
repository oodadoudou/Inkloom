package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Modifier Key Settings the user changes win over CSP's defaults and come back after a restart. */
class ModifierKeySettingsTest {
    private val alt = CanvasModifiers(alt = true)
    private val shift = CanvasModifiers(shift = true)

    @Test fun aToolsOwnSettingWinsAndTheRestKeepTheDefaults() {
        val settings = ModifierKeySettings(tools = mapOf(ToolFamily.BRUSH to mapOf(alt to ModifierAction.HAND)))
        assertEquals(ModifierAction.HAND, settings.action(ToolFamily.BRUSH, alt))
        assertEquals(ModifierAction.EYEDROPPER, settings.action(ToolFamily.FILL, alt))
        assertEquals(ModifierAction.STRAIGHT_LINE, settings.action(ToolFamily.BRUSH, shift))
    }

    @Test fun aCommonSettingAppliesWhereTheToolHasNone() {
        val settings = ModifierKeySettings(common = mapOf(shift to ModifierAction.HAND))
        assertEquals(ModifierAction.HAND, settings.action(ToolFamily.GRADIENT, shift))
        assertEquals(ModifierAction.STRAIGHT_LINE, settings.action(ToolFamily.BRUSH, shift))
    }

    @Test fun changedKeysWheelAndTailSwitchComeBack() {
        val settings = ModifierKeySettings(common = mapOf(shift to ModifierAction.HAND),
            tools = mapOf(ToolFamily.FIGURE to mapOf(CanvasModifiers(ctrl = true, alt = true) to ModifierAction.EYEDROPPER)),
            wheel = mapOf(shift to WheelAction.ROTATE), tail = TailSwitchAction.EYEDROPPER)
        assertEquals(settings, ModifierKeySettings.decode(settings.encode()))
        assertEquals(WheelAction.ZOOM, ModifierKeySettings().wheel(CanvasModifiers(ctrl = true)))
        val step = MouseWheelNavigation.step(1f, 0f, settings.wheel(shift), 40f)
        assertEquals(WheelStep.Rotate(-15f), step)
    }
}
