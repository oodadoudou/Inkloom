package app.inkloom.importer

import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A sub tool exported as .sut comes back through the importer with the same settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SutBrushWriterTest {
    @Test fun anExportedSubToolImportsWithItsSettings() {
        val directory = Files.createTempDirectory("sut").toFile()
        val file = File(directory, "Round pen.sut")
        val brush = ImportedBrush(name = "Round pen", format = BrushFormat.SUT, compatibility = Compatibility.HIGH, sizeBytes = 0L, report = emptyList(),
            defaultSize = 24f, defaultOpacity = .8f, flow = .6f, hardness = .4f, spacing = .3f, stabilization = .25f, stabilizationBySpeed = true,
            stabilizationBySpeedMode = 0, postCorrectionEnabled = true, postCorrection = .5f, postCorrectionAdjustBySpeed = true,
            postCorrectionAdjustByScale = false, thickness = .7f, rotationDegrees = 30f, waterEdgeEnabled = true, waterEdgeRadius = 6f,
            waterEdgeOpacity = .4f, waterEdgeDarkness = .2f, waterEdgeBlur = 3f)
        SutBrushWriter.write(brush, file)
        assertTrue(BrushFileProbe.probe(file.name, file.length(), file.inputStream()).format == BrushFormat.SUT)
        val fallback = ImportedBrush(name = "x", format = BrushFormat.SUT, compatibility = Compatibility.BASIC, sizeBytes = file.length(), report = emptyList())
        val back = SutBrushParser(File(directory, "assets")).enrich(file, "hash", fallback)
        assertEquals("Round pen", back.name)
        assertEquals(24f, back.defaultSize, .01f)
        assertEquals(.8f, back.defaultOpacity, .001f)
        assertEquals(.6f, back.flow, .001f)
        assertEquals(.4f, back.hardness, .001f)
        assertEquals(.3f, back.spacing, .001f)
        assertEquals(.25f, back.stabilization, .001f)
        assertTrue(back.stabilizationBySpeed)
        assertEquals(0, back.stabilizationBySpeedMode)
        assertTrue(back.postCorrectionEnabled && back.postCorrectionAdjustBySpeed && !back.postCorrectionAdjustByScale)
        assertEquals(.5f, back.postCorrection, .001f)
        assertEquals(.7f, back.thickness, .001f)
        assertEquals(30f, back.rotationDegrees, .001f)
        assertTrue(back.waterEdgeEnabled)
        assertEquals(6f, back.waterEdgeRadius, .001f)
        assertEquals(.4f, back.waterEdgeOpacity, .001f)
        assertEquals(3f, back.waterEdgeBlur, .001f)
        directory.deleteRecursively()
    }

    @Test fun curvesTaperAndTipImagesComeBack() {
        val directory = Files.createTempDirectory("sut-full").toFile()
        val tip = File(directory, "tip.png").apply { writeBytes(png(0xFF000000.toInt())) }
        val texture = File(directory, "texture.png").apply { writeBytes(png(0xFF808080.toInt())) }
        val curve = listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(.5f, .2f), app.inkloom.document.BrushCurvePoint(1f, 1f))
        val brush = ImportedBrush(name = "Inked", format = BrushFormat.SUT, compatibility = Compatibility.HIGH, sizeBytes = 0L, report = emptyList(),
            sizePressureEnabled = true, sizePressureMinimum = .25f, sizePressureCurve = curve,
            sizeSecondaryDynamics = app.inkloom.document.BrushSecondaryDynamics(tiltEnabled = true, tiltMinimum = .4f),
            opacityPressureEnabled = true, opacityPressureMinimum = .1f,
            taperMode = app.inkloom.document.BrushTaperMode.PERCENTAGE, taperStartEnabled = true, taperStartLength = .3f, taperStartMinimum = .2f,
            taperEndEnabled = true, taperEndLength = .4f, taperEndMinimum = .2f,
            tipPreviewPaths = listOf(tip.path), grainPreviewPath = texture.path, grainDensity = .5f)
        val file = File(directory, "Inked.sut")
        SutBrushWriter.write(brush, file)
        val fallback = ImportedBrush(name = "x", format = BrushFormat.SUT, compatibility = Compatibility.BASIC, sizeBytes = file.length(), report = emptyList())
        val back = SutBrushParser(File(directory, "assets")).enrich(file, "hash", fallback)
        assertTrue(back.sizePressureEnabled); assertEquals(.25f, back.sizePressureMinimum, .01f)
        for (x in 1..9) assertEquals(app.inkloom.document.BrushDynamics.curve(curve, x / 10f), app.inkloom.document.BrushDynamics.curve(back.sizePressureCurve, x / 10f), .02f)
        assertTrue(back.sizeSecondaryDynamics.tiltEnabled); assertEquals(.4f, back.sizeSecondaryDynamics.tiltMinimum, .01f)
        assertTrue(back.opacityPressureEnabled)
        assertTrue(back.taperStartEnabled && back.taperEndEnabled)
        assertEquals(.3f, back.taperStartLength, .001f); assertEquals(.4f, back.taperEndLength, .001f)
        assertEquals(.2f, back.taperStartMinimum, .01f)
        assertEquals(1, back.tipPreviewPaths.size)
        assertTrue(back.grainPreviewPath != null)
        assertEquals(.5f, back.grainDensity, .01f)
        directory.deleteRecursively()
    }

    @Test fun spraySizesComeBackWhetherTheyFollowTheBrushOrNot() {
        val directory = Files.createTempDirectory("sut-spray").toFile()
        val brush = ImportedBrush(name = "Spray", format = BrushFormat.SUT, compatibility = Compatibility.HIGH, sizeBytes = 0L, report = emptyList(),
            defaultSize = 80f, spray = true, sprayParticleSize = 25f, sprayParticleSizeSyncBrushSize = true)
        fun back(source: ImportedBrush): ImportedBrush {
            val file = File(directory, "Spray.sut").apply { delete() }
            SutBrushWriter.write(source, file)
            return SutBrushParser(File(directory, "assets")).enrich(file, "hash",
                ImportedBrush(name = "x", format = BrushFormat.SUT, compatibility = Compatibility.BASIC, sizeBytes = file.length(), report = emptyList()))
        }
        val following = back(brush)
        assertTrue(following.sprayParticleSizeSyncBrushSize); assertEquals(25f, following.sprayParticleSize, .01f)
        val own = back(brush.copy(sprayParticleSizeSyncBrushSize = false))
        assertTrue(!own.sprayParticleSizeSyncBrushSize); assertEquals(25f, own.sprayParticleSize, .01f)
        directory.deleteRecursively()
    }

    @Test fun brushStudioSettingsAreWhatIsExported() {
        val factory = app.inkloom.model.SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(factory)
        val edited = preset.copy(tip = preset.tip.copy(size = 42f), deposition = preset.deposition.copy(opacity = .5f))
        val brush = factory.copy(v5PresetJson = app.inkloom.brushpresetv5.BrushPresetV5Codec.encode(edited))
        val values = SutBrushWriter.variant(SutBrushWriter.studioSettings(brush))
        assertEquals(42.0, values.getValue("BrushSize"), .01)
        assertEquals(50.0, values.getValue("Opacity"), .01)
    }

    private fun studio(edit: (app.inkloom.brushpresetv5.BrushPresetV5) -> app.inkloom.brushpresetv5.BrushPresetV5): Map<String, Double> {
        val factory = app.inkloom.model.SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
        val preset = edit(app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(factory))
        return SutBrushWriter.variant(SutBrushWriter.studioSettings(factory.copy(v5PresetJson = app.inkloom.brushpresetv5.BrushPresetV5Codec.encode(preset))))
    }

    @Test fun postCorrectionSwitchedOnAtLevelZeroStaysOn() {
        val values = studio { it.copy(stroke = (it.stroke ?: app.inkloom.brushpresetv5.StrokeSettings()).copy(postCorrectionEnabled = true, postCorrection = 0f)) }
        assertEquals(1.0, values.getValue("BrushUseRevision"), 0.0)
    }

    @Test fun eraserAndReferOtherLayersSettingsAreExported() {
        val erase = app.inkloom.brushpresetv5.EraseSettings(allLayers = true, vector = app.inkloom.brushpresetv5.VectorEraseKind.WHOLE_LINE)
        val overflow = app.inkloom.brushpresetv5.AntiOverflowSettings(enabled = true, colorMargin = .25f, areaScaling = true, areaScalingPixels = 3f,
            scalingMode = app.inkloom.brushpresetv5.AntiOverflowScaling.RECTANGLE)
        val values = studio { it.copy(erase = erase, antiOverflow = overflow) }
        fun read(name: String, default: Float) = values[name]?.toFloat() ?: default
        assertEquals(erase, SutReferenceDecoder.erase(::read))
        assertEquals(overflow, SutReferenceDecoder.antiOverflow(::read))
    }

    private fun png(color: Int): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
