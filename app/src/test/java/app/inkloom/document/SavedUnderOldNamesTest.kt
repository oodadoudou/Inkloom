package app.inkloom.document

import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.EngineOptions
import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AutoAction
import app.inkloom.settings.AutoActionCodec
import app.inkloom.settings.AutoActionFile
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ExtraCommandCatalog
import app.inkloom.settings.FilesPrintCommands
import app.inkloom.settings.QuickPaletteCommands
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutBinding
import app.inkloom.settings.ShortcutBindingCodec
import app.inkloom.settings.ShortcutChord
import app.inkloom.settings.ShortcutProfileCodec
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Shortcuts, settings, brushes and pages saved by earlier versions open with everything they held. */
class SavedUnderOldNamesTest {
    private fun old(id: String) = "csp." + id.removePrefix(ExtraCommandCatalog.PREFIX)
    private fun binding(command: String) =
        ShortcutBinding(ShortcutAction.COMMAND, ShortcutChord(keyCode = 71, ctrl = true, alt = false, shift = false), command = command)
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun savedShortcutsStillRunTheirCommands() {
        val saved = ShortcutBindingCodec.encode(listOf(binding(old(ExtraCommandCatalog.SIZE_NEXT))))
        assertEquals(ExtraCommandCatalog.SIZE_NEXT, ShortcutBindingCodec.decode(saved).single().command)
        val profile = ShortcutProfileCodec.encode(listOf(binding(old(FilesPrintCommands.HELP_ABOUT))))
        assertEquals(FilesPrintCommands.HELP_ABOUT, ShortcutProfileCodec.decodeProfile(profile).getOrThrow().bindings.single().command)
    }

    @Test fun savedPalettesAndCommandBarsKeepTheirCommands() {
        assertEquals(FilesPrintCommands.HELP_VERSION, QuickPaletteCommands.decode(old(FilesPrintCommands.HELP_VERSION)).first())
        val bar = CanvasPreferences().copy(commandBar = listOf(old(ExtraCommandCatalog.RESET_COLORS))).encode()
        assertEquals(listOf(ExtraCommandCatalog.RESET_COLORS), CanvasPreferences.decode(bar).commandBar)
    }

    @Test fun savedAutoActionsKeepStepsInkloomCannotRun() {
        val step = "adjustmentactionhsv"
        val saved = AutoActionCodec.encode(listOf(AutoAction("a", "Hue", listOf("csp:$step"))))
        assertEquals(listOf(AutoActionFile.FOREIGN_PREFIX + step), AutoActionCodec.decode(saved).single().steps)
    }

    @Test fun savedBrushesKeepTheirColourMixing() {
        val wet = WetMixSettings(mixMode = ColorMixMode.SMEAR)
        val savedWet = json.encodeToString(WetMixSettings.serializer(), wet).replace("\"mixMode\":", "\"${LegacyKeys.WET_MIX_MODE}\":")
        assertEquals(wet, json.decodeFromString(WetMixSettings.serializer(), savedWet))

        val brush = SystemBrushCatalog.brushes.first().copy(colorMixMode = ColorMixMode.RUNNING_COLOR,
            pigmentMixingMode = PigmentMixingMode.PERCEPTUAL, brightnessCorrection = 5)
        val savedBrush = json.encodeToString(ImportedBrush.serializer(), brush)
            .replace("\"colorMixMode\":", "\"${LegacyKeys.COLOR_MIX_MODE}\":")
            .replace("\"pigmentMixingMode\":", "\"${LegacyKeys.PIGMENT_MIXING_MODE}\":")
            .replace("\"brightnessCorrection\":", "\"${LegacyKeys.BRIGHTNESS_CORRECTION}\":")
        assertEquals(brush, json.decodeFromString(ImportedBrush.serializer(), savedBrush))
    }

    @Test fun aSavedBrushIsNotShapedAgain() {
        val preset = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })
            .copy(engineOptions = EngineOptions(mapOf("repair.dynamics" to "1")))
        val saved = BrushPresetV5Codec.encode(preset).replace("\"repair.dynamics\"", "\"csp.dynamics\"")
        assertEquals(preset, BrushPresetV5Codec.decodeOrNull(saved))
    }

    @Test fun savedEffectLinesKeepTheirShape() {
        val lines = LayerGenerator.EffectLines(shape = EffectLineShape(points = listOf(.2f, .3f, .7f, .6f), smooth = true))
        val saved = json.encodeToString(LayerGenerator.EffectLines.serializer(), lines).replace("\"shape\":", "\"${LegacyKeys.EFFECT_LINE_SHAPE}\":")
        assertEquals(lines, json.decodeFromString(LayerGenerator.EffectLines.serializer(), saved))
    }
}
