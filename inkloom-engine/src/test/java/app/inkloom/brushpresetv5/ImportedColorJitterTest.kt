package app.inkloom.brushpresetv5

import app.inkloom.importer.BrushSemanticMapper
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SemanticExecutionDisposition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportedColorJitterTest {
    private fun sutBrush(format: BrushFormat = BrushFormat.SUT) = ImportedBrush(
        id = "sut-jitter", name = "Jitter", format = format, compatibility = Compatibility.HIGH, sizeBytes = 0, report = emptyList(),
        tipPreviewPath = "/tip.png", tipPreviewPaths = listOf("/tip.png"),
        colorJitterHueDegrees = -24f, colorJitterSaturation = 30f, colorJitterValue = -12f, colorJitterSubColorMix = .4f,
        colorJitterPerStrokeEnabled = true, colorJitterStrokeHueDegrees = 61f, colorJitterStrokeSaturation = 37f,
        colorJitterStrokeValue = 23f, colorJitterStrokeSubColorMix = .58f,
    )

    @Test fun sutTipAndStrokeAmountsBecomeJitterSizes() {
        val jitter = requireNotNull(ImportedColorJitter.of(sutBrush()))
        assertEquals(24f, jitter.hueDegrees, 1e-4f)
        assertEquals(.3f, jitter.saturation, 1e-4f)
        assertEquals(.12f, jitter.value, 1e-4f)
        assertEquals(.4f, jitter.subColorMix, 1e-4f)
        assertEquals(61f, jitter.strokeHueDegrees, 1e-4f)
        assertEquals(.37f, jitter.strokeSaturation, 1e-4f)
        assertEquals(.23f, jitter.strokeValue, 1e-4f)
        assertEquals(.58f, jitter.strokeSubColorMix, 1e-4f)
    }

    @Test fun switchedOffGroupsKeepTheirValuesInTheSourceButDrawNothing() {
        val tipOff = requireNotNull(ImportedColorJitter.of(sutBrush().copy(colorJitterPerTipEnabled = false)))
        assertEquals(0f, tipOff.hueDegrees, 0f)
        assertEquals(0f, tipOff.subColorMix, 0f)
        assertEquals(61f, tipOff.strokeHueDegrees, 1e-4f)
        assertNull(ImportedColorJitter.of(sutBrush().copy(colorJitterPerTipEnabled = false, colorJitterPerStrokeEnabled = false)))
        assertNull("only .sut stores these fields", ImportedColorJitter.of(sutBrush(BrushFormat.PROCREATE)))
    }

    @Test fun importWritesTheJitterIntoTheStampAndReportsItExecuted() {
        val converted = BrushPresetV5Import.convertDecodedSource(sutBrush())
        val jitter = BrushPresetV5Import.requirePreset(converted).stamp?.colorJitter
        assertEquals(ImportedColorJitter.of(sutBrush()), jitter)
        val mapping = BrushSemanticMapper.describe(sutBrush()).single { it.sourceSemantic == "SUT.colorJitter" }
        assertEquals(SemanticExecutionDisposition.SUPPORTED_AND_EXECUTED, mapping.executionDisposition)
        assertTrue("plain random jitter is not left source-only",
            BrushSemanticMapper.describe(sutBrush()).none { it.sourceSemantic == "SUT.colorDynamics" })
    }

    @Test fun brushesImportedBeforeJitterExecutedAreRepairedOnce() {
        val converted = BrushPresetV5Import.convertDecodedSource(sutBrush())
        val preset = BrushPresetV5Import.requirePreset(converted)
        val stale = converted.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(stamp = preset.stamp?.copy(colorJitter = null))))
        val repaired = ImportedColorJitter.repair(stale)
        assertNotNull(BrushPresetV5Import.requirePreset(repaired).stamp?.colorJitter)
        assertSame("an already repaired brush is left alone", repaired, ImportedColorJitter.repair(repaired))
    }
}
