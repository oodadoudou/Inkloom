package app.inkloom.brushpresetv5

import app.inkloom.document.ColorMixMode
import app.inkloom.document.PigmentMixingMode
import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMixingImportTest {
    private fun ids(preset: BrushPresetV5) = BrushOptionDescriptors.productionPanels(preset).flatMap { it.second }.map { it.id }

    /** A .sut watercolour brush imported while its mixing still ran as Procreate's four values. */
    private fun oldSutRecord(): app.inkloom.model.ImportedBrush {
        val factory = SystemBrushCatalog.brushes.first { it.id == "system-watercolor" }
        return factory.copy(format = BrushFormat.SUT, watercolor = true, colorMixMode = ColorMixMode.RUNNING_COLOR, colorMix = .6f,
            paintMix = .75f, colorStretch = .2f, pigmentMixingMode = PigmentMixingMode.PERCEPTUAL, colorMixBlurAutomatic = false, colorMixBlur = 8f)
    }

    @Test fun `an old sut mixing brush takes the sut color mixing once and Brush Studio shows its rows`() {
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairTipSequence(oldSutRecord()))
        val wet = repaired.wetMix!!
        assertEquals(ColorMixMode.RUNNING_COLOR, wet.mixMode)
        assertEquals(.6f, wet.amountOfPaint, 0f); assertEquals(.75f, wet.densityOfPaint, 0f); assertEquals(.2f, wet.colorStretch, 0f)
        assertTrue(wet.perceptual && !wet.blurAutomatic && wet.blurPixels == 8f)
        val rows = ids(repaired)
        listOf("colorMixMode", "paintAmount", "paintDensity", "colorStretch", "mixingMode", "blurIntensity").forEach { assertTrue(it, it in rows) }
        assertTrue("no Procreate rows", "wetDilution" !in rows)
        val smear = BrushOptionDescriptors.option("colorMixMode").apply(repaired, ColorMixMode.SMEAR.toFloat())
        assertTrue("Smear has no Density of paint", "paintDensity" !in ids(smear))

        val edited = repaired.copy(wetMix = wet.copy(amountOfPaint = .1f))
        val record = oldSutRecord().copy(v5PresetJson = BrushPresetV5Codec.encode(edited))
        assertEquals(.1f, BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairTipSequence(record)).wetMix!!.amountOfPaint, 0f)
    }

    @Test fun `procreate and factory wet brushes keep their own four values`() {
        val factory = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-watercolor" })
        assertEquals(null, factory.wetMix!!.mixMode)
        assertTrue("wetDilution" in ids(factory) && "paintAmount" !in ids(factory))
    }
}
