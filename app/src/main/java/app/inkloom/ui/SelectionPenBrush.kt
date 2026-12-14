package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.settings.AppSettings

/**
 * The selection pen and selection eraser as the reference app has them: a round brush that paints
 * the selection (the eraser takes it away), with five steps of edge hardness, its size, density
 * and their pressure minimums. Its coverage goes into the selection mask as a layer mask brush's does.
 */
internal object SelectionPenBrush {
    /** The five edge steps, softest first; the reference app's default is the hardest. */
    val HARDNESS = floatArrayOf(0f, .25f, .5f, .75f, 1f)
    const val HARDEST = 4

    fun preset(settings: AppSettings): BrushPresetV5 = BrushPresetV5(
        identity = PresetIdentity(id = "system-selection-pen", name = "Selection pen", family = BrushFamily.INK, renderBrushId = "system-pen"),
        renderSeed = 0x5E1EC7,
        output = BrushOutput.PAINT,
        tip = TipSettings(size = settings.selectionBrushSize, hardness = HARDNESS[settings.selectionPenHardness.coerceIn(0, HARDEST)]),
        deposition = DepositionSettings(opacity = settings.selectionPenDensity.coerceIn(0f, 1f), flow = 1f),
        dynamics = DynamicsSettings(
            pressure = PressureMappings(
                widthEnabled = settings.selectionPenPressureSize, widthMinimum = settings.selectionPenMinSize.coerceIn(0f, 1f),
                depositionEnabled = settings.selectionPenPressureDensity, depositionMinimum = settings.selectionPenMinDensity.coerceIn(0f, 1f),
            ),
            tilt = TiltMappings(),
        ),
    )
}
