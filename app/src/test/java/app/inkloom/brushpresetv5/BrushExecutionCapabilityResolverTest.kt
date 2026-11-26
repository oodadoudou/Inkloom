package app.inkloom.brushpresetv5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushExecutionCapabilityResolverTest {
    @Test fun plainInkIsSupported() {
        assertEquals(
            BrushExecutionCapabilityResolution.Supported,
            BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(preset())),
        )
    }

    @Test fun texturedWetTipAndStampDynamicsAreSupportedButRemainingFamiliesStayExplicit() {
        val program = CompiledBrushProgramV5.compile(
            preset(
                family = BrushFamily.WET_PAINT,
                tipTexture = TipTextureSettings(assetPaths = listOf("shape.png")),
                textureGrain = TextureGrainSettings("grain.png"),
                stamp = StampSettings(),
                wetMix = WetMixSettings(),
                dual = DualBrushSettings(tipAssetPaths = listOf("dual.png")),
                stroke = StrokeSettings(taperStartEnabled = true),
            ),
        )

        val reasons = (BrushExecutionCapabilityResolver.resolve(program) as
            BrushExecutionCapabilityResolution.Unsupported).reasons

        assertEquals(setOf(BrushExecutionCapabilityReason.WET_PAINT_DUAL_BRUSH_REQUIRED), reasons)
    }

    @Test fun taperPostCorrectionAndSpeedDynamicsAreExecutedOnEveryBackend() {
        val stroke = StrokeSettings(taperStartEnabled = true, taperEndEnabled = true, taperStartLength = 30f,
            taperEndLength = 30f, postCorrection = .5f, smoothingBySpeed = true)
        val motion = DynamicsSettings(PressureMappings(), TiltMappings(),
            velocity = VelocityMappings(enabled = true, minimum = .3f), direction = DirectionMappings(opacityEnabled = true))
        listOf(
            preset(stroke = stroke),
            preset(family = BrushFamily.PENCIL, stroke = stroke),
            preset(family = BrushFamily.AIRBRUSH, stroke = stroke),
            preset(family = BrushFamily.WET_PAINT, wetMix = WetMixSettings(), stroke = stroke),
        ).forEach { candidate ->
            assertEquals(
                BrushExecutionCapabilityResolution.Supported,
                BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(candidate.copy(dynamics = motion))),
            )
        }
    }

    @Test fun wetPaintWithoutWetSettingsIsRejectedExplicitly() {
        val program = CompiledBrushProgramV5.compile(preset(family = BrushFamily.WET_PAINT))
        val reasons = (BrushExecutionCapabilityResolver.resolve(program) as
            BrushExecutionCapabilityResolution.Unsupported).reasons
        assertEquals(setOf(BrushExecutionCapabilityReason.WET_PAINT_SETTINGS_REQUIRED), reasons)
    }

    @Test fun decorationWithoutAnAssetTipIsRejectedExplicitly() {
        val program = CompiledBrushProgramV5.compile(preset(family = BrushFamily.DECORATION))
        val reasons = (BrushExecutionCapabilityResolver.resolve(program) as
            BrushExecutionCapabilityResolution.Unsupported).reasons
        assertEquals(setOf(BrushExecutionCapabilityReason.ASSET_STAMP_TIP_REQUIRED), reasons)
    }

    @Test fun continuousPlotIsSupportedByTheDryProductionTimerWithoutAnAssetTip() {
        val program = CompiledBrushProgramV5.compile(
            preset(stamp = StampSettings(continuousPlot = true)),
        )
        assertEquals(
            BrushExecutionCapabilityResolution.Supported,
            BrushExecutionCapabilityResolver.resolve(program),
        )
    }

    @Test fun proceduralPaperRequiresAConcreteConsumerAndValidParameters() {
        val paper = PaperGrainSettings()
        val unsupported = CompiledBrushProgramV5.compile(preset().copy(paperGrain = paper))
        assertEquals(setOf(BrushExecutionCapabilityReason.PAPER_GRAIN_REQUIRES_STAMP_BACKEND),
            (BrushExecutionCapabilityResolver.resolve(unsupported) as BrushExecutionCapabilityResolution.Unsupported).reasons)
        val pencil = preset(family = BrushFamily.PENCIL).copy(paperGrain = paper)
        assertEquals(BrushExecutionCapabilityResolution.Supported,
            BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(pencil)))
        listOf(paper.copy(scale = 0f), paper.copy(density = Float.NaN), paper.copy(strength = 2f)).forEach {
            val error = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                CompiledBrushProgramV5.compile(pencil.copy(paperGrain = it))
            }
            assertTrue(error.message!!.contains("Paper grain"))
        }
    }

    private fun preset(
        family: BrushFamily = BrushFamily.INK,
        tipTexture: TipTextureSettings? = null,
        textureGrain: TextureGrainSettings? = null,
        stamp: StampSettings? = null,
        wetMix: WetMixSettings? = null,
        dual: DualBrushSettings? = null,
        stroke: StrokeSettings? = null,
    ) = BrushPresetV5(
        identity = PresetIdentity(
            id = "capability-test",
            name = "Capability test",
            family = family,
            renderBrushId = "capability-test",
        ),
        renderSeed = 1,
        tip = TipSettings(),
        deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
        tipTexture = tipTexture,
        textureGrain = textureGrain,
        stamp = stamp,
        wetMix = wetMix,
        dual = dual,
        stroke = stroke,
    )
}
