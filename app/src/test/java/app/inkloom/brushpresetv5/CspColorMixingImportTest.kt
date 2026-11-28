package app.inkloom.brushpresetv5

import app.inkloom.document.CspColorMixMode
import app.inkloom.document.CspPigmentMixingMode
import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CspColorMixingImportTest {
    private fun ids(preset: BrushPresetV5) = BrushOptionDescriptors.productionPanels(preset).flatMap { it.second }.map { it.id }

    /** A .sut watercolour brush imported while its mixing still ran as Procreate's four values. */
    private fun oldSutRecord(): app.inkloom.model.ImportedBrush {
        val factory = SystemBrushCatalog.brushes.first { it.id == "system-watercolor" }
        return factory.copy(format = BrushFormat.SUT, watercolor = true, cspColorMixMode = CspColorMixMode.RUNNING_COLOR, colorMix = .6f,
            paintMix = .75f, colorStretch = .2f, cspPigmentMixingMode = CspPigmentMixingMode.PERCEPTUAL, colorMixBlurAutomatic = false, colorMixBlur = 8f)
    }

    @Test fun `an old sut mixing brush takes CSP's color mixing once and Brush Studio shows its rows`() {
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairCspTipSequence(oldSutRecord()))
        val wet = repaired.wetMix!!
        assertEquals(CspColorMixMode.RUNNING_COLOR, wet.cspMode)
        assertEquals(.6f, wet.amountOfPaint, 0f); assertEquals(.75f, wet.densityOfPaint, 0f); assertEquals(.2f, wet.colorStretch, 0f)
        assertTrue(wet.perceptual && !wet.blurAutomatic && wet.blurPixels == 8f)
        val rows = ids(repaired)
        listOf("colorMixMode", "paintAmount", "paintDensity", "colorStretch", "mixingMode", "blurIntensity").forEach { assertTrue(it, it in rows) }
        assertTrue("no Procreate rows", "wetDilution" !in rows)
        val smear = BrushOptionDescriptors.option("colorMixMode").apply(repaired, CspColorMixMode.SMEAR.toFloat())
        assertTrue("Smear has no Density of paint", "paintDensity" !in ids(smear))

        val edited = repaired.copy(wetMix = wet.copy(amountOfPaint = .1f))
        val record = oldSutRecord().copy(v5PresetJson = BrushPresetV5Codec.encode(edited))
        assertEquals(.1f, BrushPresetV5Import.requirePreset(BrushPresetV5Import.repairCspTipSequence(record)).wetMix!!.amountOfPaint, 0f)
    }

    @Test fun `procreate and factory wet brushes keep their own four values`() {
        val factory = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-watercolor" })
        assertEquals(null, factory.wetMix!!.cspMode)
        assertTrue("wetDilution" in ids(factory) && "paintAmount" !in ids(factory))
    }
}
