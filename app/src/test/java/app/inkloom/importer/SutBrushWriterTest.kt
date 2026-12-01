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
}
