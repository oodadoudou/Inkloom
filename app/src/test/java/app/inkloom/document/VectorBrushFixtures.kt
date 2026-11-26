package app.inkloom.document

import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.SpacingSettings
import app.inkloom.brushpresetv5.SpraySettings
import app.inkloom.brushpresetv5.StampSettings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.brushpresetv5.TipTextureSettings

/** Brushes that need no tip files, for vector lines that keep their brush. */
object VectorBrushFixtures {
    /** A textured procedural pencil stamp. */
    fun pencil(id: String = "test-pencil", seed: Int = 0x1234) = BrushPresetV5(
        identity = PresetIdentity(id, "Pencil", family = BrushFamily.PENCIL, renderBrushId = id),
        renderSeed = seed,
        tip = TipSettings(size = 10f, hardness = .6f),
        deposition = DepositionSettings(opacity = 1f, flow = .8f),
        spacing = SpacingSettings(value = .2f),
        dynamics = DynamicsSettings(PressureMappings(widthMinimum = .3f), TiltMappings()),
        tipTexture = TipTextureSettings(procedural = true, toothStrength = .7f),
        stamp = StampSettings(),
    )

    /** A spray whose particles land well outside the line's width. */
    fun spray(id: String = "test-spray") = pencil(id).copy(
        stamp = StampSettings(spray = SpraySettings(particleSize = 20f, density = 60f, spread = 3f), randomRotationDegrees = 180f),
    )

    /** A flat nib turned by a random angle for each stroke: the line's seed picks the angle. */
    fun turnedNib(id: String = "test-nib") = pencil(id).copy(
        tip = TipSettings(size = 10f, aspect = .25f, hardness = .8f),
        stamp = StampSettings(strokeRotationJitterDegrees = 90f),
    )

    /** A brush that mixes with what is below; vector lines draw it with the round pen. */
    fun wet(id: String = "test-wet") = pencil(id).copy(identity = PresetIdentity(id, "Wet", family = BrushFamily.WET_PAINT, renderBrushId = id))

    fun line(y: Float, brush: VectorStrokeBrush? = null, diameter: Float = 6f, id: String = "line-$y") = VectorStroke(
        id = id,
        points = (0..8).flatMap { i -> listOf(.1f + i * .1f, y + (i % 3) * .02f, .4f + (i % 4) * .2f) },
        colorArgb = 0xFF203040.toInt(), diameter = diameter, opacity = .8f, minimumPressureScale = .3f, brush = brush,
    )
}
