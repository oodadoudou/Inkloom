package app.inkloom.brushpresetv5

import app.inkloom.document.TextureComposite
import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Test

class SutTextureRepairTest {
    /** A .sut brush imported before texture mode, Apply by each plot, flips and Darken reached its preset. */
    private fun oldSutRecord(): app.inkloom.model.ImportedBrush {
        val factory = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }
        val preset = BrushPresetV5Import.requirePreset(factory).copy(
            textureGrain = TextureGrainSettings(assetPath = "paper.png", density = .6f),
            tipTexture = TipTextureSettings(procedural = false, assetPath = "tip.png", assetPaths = listOf("tip.png")),
        )
        return factory.copy(format = BrushFormat.SUT, grainCompositeMode = TextureComposite.SUBTRACT, grainApplyPerPlot = false,
            tipFlipHorizontalMode = 2, tipFlipVerticalMode = 1, blendTipsWithDarken = true, v5PresetJson = BrushPresetV5Codec.encode(preset))
    }

    @Test fun `an old sut brush takes its texture mode, plot setting, flips and darken once`() {
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairTipSequence(oldSutRecord()))
        assertEquals(TextureComposite.SUBTRACT, repaired.textureGrain!!.mode)
        assertEquals(false, repaired.textureGrain!!.perPlot)
        assertEquals(TipFlip.RANDOM, repaired.tipTexture!!.flipHorizontal)
        assertEquals(TipFlip.ON, repaired.tipTexture!!.flipVertical)
        assertEquals(true, repaired.tipTexture!!.darken)

        // A later change in Brush Studio is kept on the next load.
        val edited = repaired.copy(textureGrain = repaired.textureGrain!!.copy(mode = TextureComposite.OVERLAY))
        val record = oldSutRecord().copy(v5PresetJson = BrushPresetV5Codec.encode(edited))
        assertEquals(TextureComposite.OVERLAY, BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairTipSequence(record)).textureGrain!!.mode)
    }
}
