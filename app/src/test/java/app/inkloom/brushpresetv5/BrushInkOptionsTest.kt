package app.inkloom.brushpresetv5

import app.inkloom.engine.v5.surface.StrokeComposite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushInkOptionsTest {
    private val preset = BrushPresetV5(
        identity = PresetIdentity("p", "p", family = BrushFamily.INK, renderBrushId = "p"),
        renderSeed = 1,
        tip = TipSettings(),
        deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
    )

    @Test fun blendModeOptionRoundTripsEveryMode() {
        val option = BrushOptionDescriptors.option("blendMode")
        BrushBlendMode.entries.forEach { mode ->
            val edited = option.apply(preset, mode.ordinal.toFloat())
            assertEquals(mode, edited.deposition.blendMode)
            assertEquals(mode.ordinal.toFloat(), option.get(edited), 0f)
        }
    }

    @Test fun edgeValuesAppearOnlyOnceTheEdgeIsOn() {
        assertEquals(listOf("blendMode", "waterEdgeEnabled"), BrushInkOptions.forPreset(preset).map { it.id })
        val on = BrushOptionDescriptors.option("waterEdgeEnabled").apply(preset, 1f)
        assertTrue(BrushInkOptions.forPreset(on).any { it.id == "waterEdgeRange" })
        val darker = BrushOptionDescriptors.option("waterEdgeDarkness").apply(on, 2f)
        assertEquals("Values clamp to the slider range", 1f, darker.watercolorEdge!!.darkness, 0f)
        assertNull(BrushOptionDescriptors.option("waterEdgeEnabled").apply(darker, 0f).watercolorEdge)
        assertTrue(BrushInkOptions.forPreset(preset.copy(output = BrushOutput.ERASE)).isEmpty())
    }

    @Test fun compiledProgramsCarryTheCompositeScaledToTheLayer() {
        val edited = preset.copy(deposition = preset.deposition.copy(blendMode = BrushBlendMode.MULTIPLY),
            watercolorEdge = WatercolorEdgeSettings(range = 5f, opacity = .3f))
        val program = CompiledBrushProgramV5.compile(edited)
        val composite = program.strokeComposite(2f, plain = false)
        assertEquals(BrushBlendMode.MULTIPLY, composite.mode)
        assertEquals(10f, composite.edge!!.rangePixels, 0f)
        assertEquals(StrokeComposite.NORMAL, program.strokeComposite(2f, plain = true))
        assertEquals(StrokeComposite.NORMAL, CompiledBrushProgramV5.compile(preset).strokeComposite(1f, plain = false))
    }
}
