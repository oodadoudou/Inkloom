package app.inkloom.engine.v5.tools

import app.inkloom.brushpresetv5.BlendBrushSettings
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.document.PaintBlending
import app.inkloom.engine.v5.material.PressureResponse

/** The blend brush in hand: what its stroke does at each pen pressure. */
data class BlendBrush(
    val settings: BlendBrushSettings = BlendBrushSettings(),
    val hardness: Float = .5f,
    val density: Float = .9f,
    val widthPressure: PressureResponse = PressureResponse.CONSTANT,
    val densityPressure: PressureResponse = PressureResponse.CONSTANT,
) {
    val mode: RasterBlendMode get() = if (settings.blurs) RasterBlendMode.BLUR else RasterBlendMode.SMEAR

    /** The brush at [pressure]: [radius] is its full radius in page pixels, [color] the painting colour. */
    fun touch(radius: Float, pressure: Float, color: Int) = BlendTouch(
        radius = radius * widthPressure.evaluate(pressure),
        density = density * densityPressure.evaluate(pressure),
        hardness = hardness,
        coloring = if (!settings.blurs && settings.coloringEnabled && !PaintBlending.blursOnly(settings.smudgeOnlyPressure, pressure)) settings.coloring else 0f,
        color = color,
        blurWidth = settings.blurWidth,
    )

    companion object {
        /** [preset] as a blend brush at the density the user set. */
        fun of(preset: BrushPresetV5, density: Float): BlendBrush {
            val pressure = preset.dynamics.pressure
            return BlendBrush(preset.blend ?: BlendBrushSettings(), preset.tip.hardness, density.coerceIn(0f, 1f),
                PressureResponse(pressure.widthEnabled, pressure.widthMinimum, pressure.widthCurve.map { it.x to it.y }),
                PressureResponse(pressure.depositionEnabled, pressure.depositionMinimum, pressure.depositionCurve.map { it.x to it.y }))
        }
    }
}
