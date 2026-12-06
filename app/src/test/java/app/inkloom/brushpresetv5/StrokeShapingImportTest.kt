package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import app.inkloom.document.BrushSecondaryDynamics
import app.inkloom.document.BrushTaperMode
import app.inkloom.document.ProcreateTaper
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeShapingImportTest {
    @Test fun sutLengthTaperKeepsItsLengthMinimumAndUnit() {
        val preset = convert(sut().copy(
            taperMode = BrushTaperMode.DISTANCE,
            taperStartEnabled = true, taperStartLength = 20f, taperStartLengthUnit = 2, taperStartMinimum = .1f,
            taperEndEnabled = true, taperEndLength = 30f, taperEndMinimum = .2f,
        ))
        val stroke = requireNotNull(preset.stroke)
        assertEquals(TaperLengthMode.LENGTH, stroke.taperMode)
        assertTrue(stroke.taperStartEnabled && stroke.taperEndEnabled)
        assertEquals("millimetres become reference pixels", 20f * 3.7795275f, stroke.taperStartLength, .001f)
        assertEquals(30f, stroke.taperEndLength, .001f)
        assertEquals(.1f, stroke.taperStartMinimum, .0001f)
        assertEquals(.2f, stroke.taperEndMinimum, .0001f)
        assertSupported(preset)
    }

    @Test fun taperThatChangesNothingStaysOff() {
        val stroke = requireNotNull(convert(sut().copy(
            taperStartEnabled = true, taperStartLength = .2f, taperStartMinimum = 1f,
            taperEndEnabled = true, taperEndLength = 0f,
        )).stroke)
        assertFalse(stroke.taperStartEnabled)
        assertFalse(stroke.taperEndEnabled)
    }

    @Test fun procreateTaperIsAShareOfTheStrokeWithItsOpacity() {
        val preset = convert(ImportedBrush(
            id = "procreate-taper", name = "Taper", format = BrushFormat.PROCREATE,
            compatibility = Compatibility.HIGH, sizeBytes = 1, report = emptyList(),
            taperMode = BrushTaperMode.PERCENTAGE,
            taperStartEnabled = true, taperStartLength = .3f, taperStartMinimum = .2f,
            taperEndEnabled = true, taperEndLength = .4f, taperEndMinimum = .2f,
            procreateTaper = ProcreateTaper(pressureStartLength = .3f, pressureEndLength = .4f, pressureSize = .8f, pressureOpacity = .5f),
        ))
        val stroke = requireNotNull(preset.stroke)
        assertEquals(TaperLengthMode.FRACTION, stroke.taperMode)
        assertEquals(.3f, stroke.taperStartLength, .0001f)
        assertEquals(.5f, stroke.taperOpacity, .0001f)
        assertSupported(preset)
    }

    @Test fun postCorrectionSharpAnglesAndSpeedStabilizationAreKept() {
        val stroke = requireNotNull(convert(sut().copy(
            stabilization = .4f, stabilizationBySpeed = true,
            postCorrectionEnabled = true, postCorrection = .6f, correctionSharpAngles = true,
        )).stroke)
        assertEquals(.6f, stroke.postCorrection, .0001f)
        assertTrue(stroke.postCorrectionSharpAngles)
        assertTrue(stroke.smoothingBySpeed)
        val disabled = requireNotNull(convert(sut().copy(postCorrectionEnabled = false, postCorrection = .6f)).stroke)
        assertTrue("a switched-off post correction keeps its level but is off", !disabled.postCorrectionEnabled && disabled.postCorrection == .6f)
    }

    @Test fun speedDynamicsCompileIntoTheBrushProgram() {
        val curve = listOf(BrushCurvePoint(0f, 1f), BrushCurvePoint(1f, 0f))
        val preset = convert(sut().copy(
            sizeSecondaryDynamics = BrushSecondaryDynamics(velocityEnabled = true, velocityMinimum = .3f, velocityScale = 2f, velocityCurve = curve),
            opacitySecondaryDynamics = BrushSecondaryDynamics(velocityEnabled = true, velocityMinimum = .5f),
        ))
        val velocity = requireNotNull(preset.dynamics.velocity)
        assertTrue(velocity.enabled && velocity.opacityEnabled)
        assertEquals(2f, velocity.scale, .0001f)
        val program = CompiledBrushProgramV5.compile(preset)
        assertTrue(program.motion.isActive)
        assertEquals(.3f, program.motion.speedSize.minimum, .0001f)
        assertEquals(curve, program.motion.speedSize.curve)
        assertEquals(.5f, program.motion.speedOpacity.minimum, .0001f)
        val shaping = requireNotNull(StrokeShapingProgram.from(program))
        assertTrue(shaping.speedSize.enabled && shaping.speedOpacity.enabled)
        assertSupported(preset)
    }

    @Test fun plainBrushesKeepThePlainPaintPath() {
        assertNull(StrokeShapingProgram.from(CompiledBrushProgramV5.compile(convert(sut()))))
    }

    @Test fun pixelTaperLengthsFollowTheDocumentScaleLikeTipSize() {
        val preset = convert(sut().copy(taperMode = BrushTaperMode.DISTANCE, taperEndEnabled = true, taperEndLength = 25f))
        val shaping = requireNotNull(StrokeShapingProgram.from(CompiledBrushProgramV5.compile(preset), documentPixelsPerReferencePixel = 2f))
        assertEquals(50f, shaping.taperEndLength, .001f)
        assertTrue(shaping.repaintsTail)
    }

    @Test fun brushesImportedBeforeTaperRanGainItOnLoad() {
        val source = sut().copy(taperMode = BrushTaperMode.DISTANCE, taperEndEnabled = true, taperEndLength = 25f, taperEndMinimum = 0f)
        val oldPreset = convert(source).let { preset ->
            preset.copy(stroke = StrokeSettings(smoothing = preset.stroke?.smoothing ?: 0f))
        }
        val oldJson = BrushPresetV5Codec.encode(oldPreset).replace(Regex(""","taperMode":"[A-Z]+""""), "")
        assertFalse(oldJson.contains("taperMode"))
        val repaired = BrushPresetV5Import.requirePreset(BrushPresetV5Import.convertDecodedSource(source.copy(v5PresetJson = oldJson)))
        assertTrue(repaired.stroke?.taperEndEnabled == true)
        assertEquals(25f, repaired.stroke?.taperEndLength ?: 0f, .001f)
    }

    @Test fun editorTaperSwitchGivesAPixelTaperAVisibleLength() {
        val preset = BrushPresetV5Import.requirePreset(BrushPresetV5Import.createUserRecord(ImportedBrush(name = "New brush",
            format = BrushFormat.INKLOOM, compatibility = Compatibility.COMPLETE, sizeBytes = 0, report = emptyList())))
        assertEquals(TaperLengthMode.LENGTH, preset.stroke?.taperMode)
        val on = BrushOptionDescriptors.option("taperEndEnabled").apply(preset, 1f)
        assertTrue(on.stroke?.taperEndEnabled == true)
        assertTrue((on.stroke?.taperEndLength ?: 0f) >= 1f)
        val ids = BrushOptionDescriptors.productionPanels(on).flatMap { it.second }.map { it.id }
        assertTrue("taperEndLength" in ids)
        assertTrue("taperTip" in ids)
        assertFalse("taperStartLength" in ids)
    }

    private fun assertSupported(preset: BrushPresetV5) = assertEquals(
        BrushExecutionCapabilityResolution.Supported,
        BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(preset)),
    )

    private fun convert(source: ImportedBrush) =
        BrushPresetV5Import.requirePreset(BrushPresetV5Import.convertDecodedSource(source))

    private fun sut() = ImportedBrush(
        id = "sut-shaping", name = "SUT shaping", format = BrushFormat.SUT,
        compatibility = Compatibility.HIGH, sizeBytes = 1, report = emptyList(),
    )
}
