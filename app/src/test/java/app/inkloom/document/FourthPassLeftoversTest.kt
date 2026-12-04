package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.line
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.pixels
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.MoveLayerTarget
import app.inkloom.settings.RulerSnapTool
import app.inkloom.settings.ToolRulerSnapping
import app.inkloom.settings.VectorEditOptions
import app.inkloom.model.EditorTool
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FourthPassLeftoversTest {
    /** A line along y 50 every 5 px with a sharp 5 px spike at x 100. */
    private fun spiked() = line(*(0..32).flatMap { i -> val x = 20f + i * 5f; listOf(x, if (x == 100f) 55f else 50f) }.toFloatArray())

    @Test fun smoothCornerOffKeepsTheLinesCorners() {
        val gesture = path(10f, 50f, 190f, 50f)
        val smoothed = VectorLineShape.simplify(spiked(), frame, gesture, 8f, 6f, smoothCorner = true)
        assertEquals(2, smoothed.pointCount)
        val kept = VectorLineShape.simplify(spiked(), frame, gesture, 8f, 6f, smoothCorner = false)
        assertTrue(pixels(kept).any { (x, y) -> Math.round(x) == 100 && Math.round(y) == 55 })
    }

    @Test fun convertCurveKeepsEveryPointOnASmoothCurve() {
        val corner = line(*(0..10).flatMap { listOf(20f + it * 5f, 20f + it * .3f) }.toFloatArray(), *(1..10).flatMap { listOf(70f + it * .3f, 23f + it * 5f) }.toFloatArray())
        val curved = VectorLineShape.simplify(corner, frame, path(10f, 20f, 70f, 20f, 70f, 80f), 8f, 4f, convertCurve = true)
        assertEquals(corner.pointCount, curved.pointCount)
    }

    @Test fun deleteShortLinesRemovesOnlyShortLinesTouched() {
        val short = line(50f, 50f, 58f, 50f); val long = line(20f, 80f, 180f, 80f)
        val content = VectorLayerContent(listOf(short, long))
        val gesture = VectorCorrectionGesture(path(40f, 50f, 190f, 80f), brushRadius = 10f, reach = 10f, amount = .5f, penDiameter = 2f, penMinimumScale = 1f,
            options = VectorEditOptions(simplifyDeleteShort = true, deleteShortLength = 10f))
        val edited = VectorCorrection.apply(content, frame, CorrectLineMode.SIMPLIFY, gesture)
        assertEquals(listOf(long.id), edited.strokes.map { it.id })
        val kept = VectorCorrection.apply(content, frame, CorrectLineMode.SIMPLIFY, gesture.copy(options = VectorEditOptions()))
        assertEquals(2, kept.strokes.size)
    }

    @Test fun simplifyOptionsSurviveBeingStored() {
        val options = VectorEditOptions(simplifySmoothCorner = false, simplifyConvertCurve = true, simplifyDeleteShort = true)
        assertEquals(options, VectorEditOptions.decode(options.encode()))
        assertTrue(VectorEditOptions.decode("").simplifySmoothCorner)
    }

    @Test fun averageColourWeighsByAlpha() {
        val red = 0xFFFF0000.toInt()
        val mixed = RenderedColorSampling.average(intArrayOf(red, 0, red, 0))
        assertEquals(0xFF0000, mixed and 0xFFFFFF)
        assertEquals(128, mixed ushr 24)
        assertEquals(0, RenderedColorSampling.average(intArrayOf(0, 0)))
    }

    @Test fun moveLayerOnToneSlidesTheDotsNotTheLayer() {
        val page = InkPage(dpi = 300f, layers = listOf(InkLayer(id = "t", name = "T", toneEffect = LayerToneEffect(linesPerInch = 60f, angleDegrees = 0f))))
        val moved = MoveLayerTargets.moveTone(page, "t", 2.5f, 0f)
        assertEquals(.5f, moved.layers.single().toneEffect!!.offsetX, .001f)
        val plain = InkPage(layers = listOf(InkLayer(id = "p", name = "P")))
        assertSame(plain, MoveLayerTargets.moveTone(plain, "p", 10f, 0f))
    }

    @Test fun eyedropperAndMoveLayerSettingsSurviveBeingStored() {
        val preferences = CanvasPreferences(eyedropperAverage = true, eyedropperRange = 9, moveLayerTarget = MoveLayerTarget.GRID, moveLayerUnderPen = true)
        assertEquals(preferences, CanvasPreferences.decode(preferences.encode()))
    }

    @Test fun liquifyHasItsOwnEnableSnapping() {
        assertEquals(RulerSnapTool.LIQUIFY, ToolRulerSnapping.target(EditorTool.LIQUIFY, SelectionShape.FREEFORM, FillSubTool.BUCKET))
        assertTrue(ToolRulerSnapping.enabled("", RulerSnapTool.LIQUIFY))
        assertFalse(ToolRulerSnapping.enabled(ToolRulerSnapping.with("", RulerSnapTool.LIQUIFY, false), RulerSnapTool.LIQUIFY))
    }

    @Test fun oldBrushReportsStopCallingRunningSettingsSourceOnly() {
        val brush = app.inkloom.model.ImportedBrush(name = "B", format = app.inkloom.model.BrushFormat.SUT, compatibility = app.inkloom.model.Compatibility.HIGH,
            sizeBytes = 1, report = listOf("Original SUT retained", "SEMANTIC_CAPABILITY:PRESERVED_SOURCE_ONLY:SUT.antiAlias:retained"))
        val refreshed = app.inkloom.brushpresetv5.BrushPresetV5Import.withCurrentCapabilities(brush)
        assertTrue("Original SUT retained" in refreshed.report)
        assertFalse(refreshed.report.any { it.contains("SUT.antiAlias") })
    }

    @Test fun theExportPreviewIsSmallAndViewable() {
        val preview = app.inkloom.ui.ExportPreview.options(PageRasterExportOptions(width = 4000, height = 2000, format = RasterFileFormat.PSD), 4000, 2000)
        assertEquals(480, preview.width); assertEquals(240, preview.height)
        assertEquals(RasterFileFormat.PNG, preview.format)
        assertEquals(RasterFileFormat.JPEG, app.inkloom.ui.ExportPreview.options(PageRasterExportOptions(format = RasterFileFormat.JPEG), 100, 100).format)
    }
}
