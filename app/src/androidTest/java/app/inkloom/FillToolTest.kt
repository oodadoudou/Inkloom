package app.inkloom

import android.view.InputDevice
import android.view.MotionEvent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.FillSubTool
import app.inkloom.document.StrokePoint
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.ReferenceTarget
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FillToolTest {
    @Test fun referenceSelectionIncludesVisibleAdjustmentsAndKeepsExcludedScope() {
        val ink = app.inkloom.document.InkLayer(id="ink",name="Ink")
        val adjustment = app.inkloom.document.InkLayer(id="adjust",name="Invert",role=app.inkloom.document.LayerRole.ADJUSTMENT,
            adjustment=app.inkloom.document.LayerAdjustment(app.inkloom.document.LayerAdjustmentKind.INVERT))
        val view = canvas {
            setDocumentLayers(listOf(ink,adjustment)); layerOrder=listOf("ink","adjust")
            setRasterLayerSurfaces(mapOf("ink" to borderSurface()))
            pageModelWidth=200f;pageModelHeight=200f;pagePaperColor=Color.WHITE;activeLayerId="ink"
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime(64).stateFor("reference-adjustments","page",200,200))
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertFalse("Visible inversion turns the black border white for reference selection",view.selectColorRange(Color.BLACK,.05f,false))
            view.referenceTarget=ReferenceTarget.ACTIVE_LAYER
            assertTrue("Current layer deliberately excludes the adjustment",view.selectColorRange(Color.BLACK,.05f,false))
        }
    }

    @Test fun manualFillSubToolsCommitRasterMasks() {
        FillSubTool.entries.filter { it.drawsLasso && !it.referencesLines && !it.erases && it != FillSubTool.LASSO_EDGE }.forEach { subTool ->
            var committed = false
            val view = canvas {
                tool = EditorTool.FILL
                fillSubTool = subTool
                fingerDrawingEnabled = true
                pagePaperColor = Color.WHITE
                onSparseFillCommitted = { mask, _, _, _ ->
                    committed = !mask.isEmpty && mask.nonZeroBounds() != null
                }
            }
            trace(view, 0L, 40f to 40f, 160f to 40f, 160f to 160f, 40f to 160f, 40f to 40f)
            assertTrue("$subTool must commit a reusable fill mask", committed)
        }
    }

    @Test fun aLassoFillIsMirroredByTheSymmetricalRulerOnlyWithSnapToSymmetryRuler() {
        val masks = mutableListOf<app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot>()
        val view = canvas {
            tool = EditorTool.FILL; fillSubTool = FillSubTool.LASSO_FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f
            symmetryMode = app.inkloom.model.SymmetryMode.VERTICAL
            symmetryAssisted = true
            onSparseFillCommitted = { mask, _, _, _ -> masks += mask }
        }
        fun lassoOnTheLeft(start: Long) {
            send(view, start, MotionEvent.ACTION_DOWN, 20f, 80f)
            send(view, start + 20L, MotionEvent.ACTION_MOVE, 60f, 80f)
            send(view, start + 40L, MotionEvent.ACTION_MOVE, 60f, 120f)
            send(view, start + 60L, MotionEvent.ACTION_MOVE, 20f, 120f)
            send(view, start + 80L, MotionEvent.ACTION_UP, 20f, 80f)
        }
        lassoOnTheLeft(0L)
        assertEquals("Snap to symmetry ruler starts off", 0, masks.single().alphaAt(160, 100))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.toolRulerSnapping = app.inkloom.settings.ToolRulerSnapping.with("", app.inkloom.settings.RulerSnapTool.FILL_SYMMETRY, true)
        }
        lassoOnTheLeft(200L)
        assertTrue("the drawn side is filled", masks.last().alphaAt(40, 100) > 0)
        assertTrue("and so is its mirror", masks.last().alphaAt(160, 100) > 0)
        assertEquals("one fill", 2, masks.size)
    }

    /** A lasso around the whole 200 px page. */
    private fun lassoAround(view: InkCanvasView, start: Long) {
        trace(view, start, 20f to 20f, 180f to 20f, 180f to 180f, 20f to 180f, 20f to 20f)
    }

    /** A pen line through [corners], with as many points as a pen sends: the steadied line trails behind a sparse one. */
    private fun trace(view: InkCanvasView, start: Long, vararg corners: Pair<Float, Float>) {
        var time = start
        send(view, time, MotionEvent.ACTION_DOWN, corners.first().first, corners.first().second)
        corners.toList().zipWithNext { (x0, y0), (x1, y1) ->
            for (step in 1..40) send(view, ++time, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * step / 40, y0 + (y1 - y0) * step / 40)
        }
        send(view, ++time, MotionEvent.ACTION_UP, corners.last().first, corners.last().second)
    }

    private fun linedCanvas(subTool: FillSubTool, block: InkCanvasView.() -> Unit = {}) = canvas {
        tool = EditorTool.FILL; fillSubTool = subTool; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
        pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = "color"
        referenceTarget = ReferenceTarget.ALL_VISIBLE
        layerOrder = listOf("color", "line")
        setRasterLayerSurfaces(mapOf("color" to PixelTileSurface(200, 200), "line" to borderSurface()))
        block()
    }

    @Test fun encloseAndFillFillsOnlyTheClosedRegionAndSpreadsUnderItsLines() {
        var mask: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot? = null
        val view = linedCanvas(FillSubTool.ENCLOSE_AND_FILL) { onSparseFillCommitted = { committed, _, _, _ -> mask = committed } }
        lassoAround(view, 0L)
        val result = checkNotNull(mask) { "enclose and fill must commit the closed region" }
        assertTrue("the inside of the square is filled", result.alphaAt(100, 100) > 0)
        assertTrue("the fill reaches under the inner edge of the line", result.alphaAt(54, 100) > 0)
        assertEquals("the region outside the square touches the lasso, so it stays empty", 0, result.alphaAt(30, 30))
        val bounds = checkNotNull(result.nonZeroBounds())
        assertTrue("the fill never crosses the line: $bounds", bounds.left >= 46 && bounds.right <= 155)
    }

    @Test fun encloseAndFillWorksOnAPageWithNothingSelected() {
        var mask: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot? = null
        val view = linedCanvas(FillSubTool.ENCLOSE_AND_FILL) {
            // As in the editor, where a page always has a selection, empty until something is selected.
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime(64).stateFor("enclose", "page", 200, 200))
            onSparseFillCommitted = { committed, _, _, _ -> mask = committed }
        }
        lassoAround(view, 0L)
        assertTrue("an empty selection does not hold the fill back", (mask?.alphaAt(100, 100) ?: 0) > 0)
    }

    @Test fun encloseAndEraseClearsTheClosedRegionOfTheColourLayer() {
        val color = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("flat").use { w -> for (y in 0 until 200) for (x in 0 until 200) w.setPixel(x, y, Color.RED); w.commit().close() }
        }
        var erased: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot? = null
        var filled = false
        val view = linedCanvas(FillSubTool.ENCLOSE_AND_ERASE) {
            setRasterLayerSurfaces(mapOf("color" to color, "line" to borderSurface()))
            onSparseFillCommitted = { _, _, _, _ -> filled = true }
            onSparseEraseCommitted = { erased = it }
        }
        lassoAround(view, 0L)
        assertFalse("erasing never paints", filled)
        val result = checkNotNull(erased) { "the colour layer itself must not count as a line" }
        assertTrue(result.alphaAt(100, 100) > 0)
        assertEquals(0, result.alphaAt(30, 30))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { assertTrue(view.eraseMaskFromActiveRaster(result)) }
        assertEquals("the closed region is cleared", 0, Color.alpha(color.pixelAt(100, 100)))
        assertEquals("outside the line is kept", 255, Color.alpha(color.pixelAt(30, 30)))
    }

    @Test fun gapCheckMarksTheBreakAndTheNextTouchClearsIt() {
        val broken = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("broken border").use { w ->
                for (offset in -2..2) for (c in 50..150) {
                    if (c !in 96..100) w.setPixel(c, 50 + offset, Color.BLACK)
                    w.setPixel(c, 150 + offset, Color.BLACK); w.setPixel(50 + offset, c, Color.BLACK); w.setPixel(150 + offset, c, Color.BLACK)
                }
                w.commit().close()
            }
        }
        val view = linedCanvas(FillSubTool.BUCKET) { setRasterLayerSurfaces(mapOf("color" to PixelTileSurface(200, 200), "line" to broken)) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val reference = view.gapCheckReference()
            val gaps = app.inkloom.engine.v5.fill.GapCheck.find(reference.pixels, reference.width, reference.height, reference.maxGapPixels)
            view.showGapMarks(gaps, reference)
        }
        val marks = view.gapMarks
        assertEquals("one break: $marks", 1, marks.size)
        assertTrue("marked at the break", marks.single()[0] * 200 in 90f..106f && marks.single()[1] * 200 in 44f..56f)
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 30L, MotionEvent.ACTION_UP, 100f, 100f)
        assertTrue(view.gapMarks.isEmpty())
    }

    @Test fun lassoWithEdgeFillsInTheMainColourAndEdgesInTheSubColourAsOneUndo() {
        val surface = PixelTileSurface(200, 200)
        val view = linedCanvas(FillSubTool.LASSO_EDGE) {
            setRasterLayerSurfaces(mapOf("color" to surface, "line" to PixelTileSurface(200, 200)))
            inkColor = Color.RED; secondaryInkColor = Color.BLUE; inkOpacity = 1f; baseWidth = 8f
        }
        lassoAround(view, 0L)
        val inside = surface.pixelAt(100, 100); val onEdge = surface.pixelAt(100, 20)
        assertEquals("filled in the main colour", Color.RED, inside or 0xff000000.toInt())
        assertTrue("edged in the sub colour: ${Integer.toHexString(onEdge)}", (onEdge and 0xff) > 0xc0 && (onEdge ushr 16 and 0xff) < 0x40)
        assertEquals("outside untouched", 0, surface.pixelAt(5, 100) ushr 24)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.undo() }
        assertEquals("one undo removes both", 0, surface.pixelAt(100, 100) ushr 24)
        assertEquals(0, surface.pixelAt(100, 20) ushr 24)
    }

    @Test fun lassoEraseErasesTheWholeLasso() {
        var erased: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot? = null
        val view = linedCanvas(FillSubTool.LASSO_ERASE) { onSparseEraseCommitted = { erased = it } }
        lassoAround(view, 0L)
        val result = checkNotNull(erased)
        assertTrue(result.alphaAt(30, 30) > 0)
        assertTrue(result.alphaAt(100, 100) > 0)
    }

    private fun canvas(block: InkCanvasView.() -> Unit): InkCanvasView {
        lateinit var result: InkCanvasView
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            result = InkCanvasView(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 200, 200); block() }
        }
        return result
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float, toolType: Int = MotionEvent.TOOL_TYPE_FINGER) {
        val props = MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        val event = MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.onTouchEvent(event)
            // The fill is worked out after the pen lifts; the tests look at what it did.
            if (action == MotionEvent.ACTION_UP) view.finishPendingFill()
        } } finally { event.recycle() }
    }

    @Test fun lassoFillAndEraseOnAPixelArtPageAreWholePixels() {
        val surface = PixelTileSurface(32, 32)
        val view = canvas {
            pixelArt = true
            tool = EditorTool.FILL; fillSubTool = FillSubTool.LASSO_FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 32f; pageModelHeight = 32f; activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            onSparseFillCommitted = { mask, color, opacity, edge -> paintFillIntoActiveRaster(mask, color, opacity, edge) }
            onSparseEraseCommitted = { eraseMaskFromActiveRaster(it) }
        }
        // A triangle: its long diagonal edge would come out soft if the mask were smoothed.
        send(view, 0L, MotionEvent.ACTION_DOWN, 20f, 20f)
        send(view, 20L, MotionEvent.ACTION_MOVE, 180f, 20f)
        send(view, 40L, MotionEvent.ACTION_MOVE, 20f, 180f)
        send(view, 60L, MotionEvent.ACTION_UP, 20f, 20f)
        fun alphas() = (0 until 32).flatMap { y -> (0 until 32).map { x -> Color.alpha(surface.pixelAt(x, y)) } }
        assertTrue("the lasso filled pixels", 255 in alphas())
        assertTrue("only whole pixels: ${alphas().toSet()}", alphas().all { it == 0 || it == 255 })
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.fillSubTool = FillSubTool.LASSO_ERASE }
        send(view, 100L, MotionEvent.ACTION_DOWN, 20f, 20f)
        send(view, 120L, MotionEvent.ACTION_MOVE, 100f, 20f)
        send(view, 140L, MotionEvent.ACTION_MOVE, 20f, 100f)
        send(view, 160L, MotionEvent.ACTION_UP, 20f, 20f)
        assertTrue("erasing leaves whole pixels too: ${alphas().toSet()}", alphas().all { it == 0 || it == 255 })
    }

    @Test fun shapesAndTextOnAPixelArtPageAreHardPixelsOnTheLayer() {
        val surface = PixelTileSurface(32, 32)
        var vectorShapes = 0
        val view = canvas {
            pixelArt = true
            tool = EditorTool.SHAPE; shapeKind = app.inkloom.document.ShapeKind.RECTANGLE; fingerDrawingEnabled = true
            pageModelWidth = 32f; pageModelHeight = 32f; activeLayerId = "ink"; pagePaperColor = Color.WHITE
            setRasterLayerSurfaces(mapOf("ink" to surface))
            onShapeCommitted = { vectorShapes++ }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 25f, 25f)
        send(view, 20L, MotionEvent.ACTION_MOVE, 100f, 100f)
        send(view, 40L, MotionEvent.ACTION_MOVE, 175f, 150f)
        send(view, 60L, MotionEvent.ACTION_UP, 175f, 150f)
        fun alphas() = (0 until 32).flatMap { y -> (0 until 32).map { x -> Color.alpha(surface.pixelAt(x, y)) } }
        assertEquals("no vector object on a pixel page", 0, vectorShapes)
        assertTrue("the rectangle is on the layer", alphas().count { it == 255 } > 20)
        assertTrue("its inside stays empty", Color.alpha(surface.pixelAt(16, 15)) == 0)
        assertTrue("only whole pixels: ${alphas().toSet()}", alphas().all { it == 0 || it == 255 })
        val before = alphas().count { it == 255 }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { assertTrue(view.stampPixelText("Hi")) }
        assertTrue("text added pixels", alphas().count { it == 255 } > before)
        assertTrue("text is whole pixels too", alphas().all { it == 0 || it == 255 })
    }

    @Test fun theTileStampReplacesEachTouchedCellWithTheTile() {
        val surface = PixelTileSurface(8, 8)
        surface.beginWrite("old").run { for (y in 0 until 8) for (x in 0 until 8) setPixel(x, y, Color.GREEN); commit().close() }
        val tile = IntArray(16).also { it[0] = Color.RED }
        val view = canvas {
            pixelArt = true; tool = EditorTool.PEN; fingerDrawingEnabled = true
            pageModelWidth = 8f; pageModelHeight = 8f; activeLayerId = "ink"; pagePaperColor = Color.WHITE
            setRasterLayerSurfaces(mapOf("ink" to surface))
            tileStamp = 4 to tile
        }
        // A drag from the top-left cell to the top-right one (the 200 px view shows 8 pixels).
        send(view, 0L, MotionEvent.ACTION_DOWN, 30f, 30f)
        send(view, 20L, MotionEvent.ACTION_MOVE, 170f, 30f)
        send(view, 40L, MotionEvent.ACTION_UP, 170f, 30f)
        assertEquals(Color.RED, surface.pixelAt(0, 0)); assertEquals(Color.RED, surface.pixelAt(4, 0))
        assertEquals("the rest of the cell is replaced, clear included", 0, Color.alpha(surface.pixelAt(1, 1)))
        assertEquals("cells not touched keep their pixels", Color.GREEN, surface.pixelAt(0, 4))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.undo() }
        assertEquals("one undo restores both cells", Color.GREEN, surface.pixelAt(1, 1))
        assertEquals(Color.GREEN, surface.pixelAt(5, 1))
    }

    @Test fun tappingWithTheFillToolCommitsAFillElement() {
        var committed = false
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = android.graphics.Color.WHITE
            onSparseFillCommitted = { mask, _, _, _ -> committed = !mask.isEmpty }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)
        assertTrue("A fill must be committed on tap", committed)
    }

    @Test fun draggingAcrossClosedAreasFillsEveryAreaPassedAsOneFill() {
        val color = PixelTileSurface(200, 200)
        val lineArt = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("three walls").use { transaction ->
                for (y in 0 until 200) for (x in listOf(50, 100, 150)) for (dx in 0..2) transaction.setPixel(x + dx, y, Color.BLACK)
                transaction.commit().close()
            }
        }
        val covered = mutableListOf<List<Int>>()
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            pageModelWidth = 200f
            pageModelHeight = 200f
            activeLayerId = "color"
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS
            referenceLayerIds = setOf("line-art")
            layerOrder = listOf("color", "line-art")
            setRasterLayerSurfaces(mapOf("color" to color, "line-art" to lineArt))
            onSparseFillCommitted = { mask, _, _, _ -> covered += listOf(25, 75, 125, 175).map { mask.alphaAt(it, 100) } }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 20f, 100f)
        send(view, 30L, MotionEvent.ACTION_MOVE, 110f, 100f)
        send(view, 60L, MotionEvent.ACTION_MOVE, 160f, 100f)
        send(view, 90L, MotionEvent.ACTION_UP, 160f, 100f)
        assertEquals("one fill for the whole drag", 1, covered.size)
        assertTrue("every area the pen crossed is filled: ${covered.single()}", covered.single().all { it > 0 })
        send(view, 120L, MotionEvent.ACTION_DOWN, 20f, 100f)
        send(view, 150L, MotionEvent.ACTION_UP, 20f, 100f)
        assertEquals("a tap fills only its own area", listOf(255, 0, 0, 0), covered.last())
    }

    @Test fun fingerCannotFillWhenFingerDrawingIsDisabled() {
        var commitCount = 0
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = false
            pagePaperColor = Color.WHITE
            onSparseFillCommitted = { _, _, _, _ -> commitCount++ }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)
        assertEquals(0, commitCount)
    }

    @Test fun fillPreviewUsesCanvasCoordinates() {
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            inkColor = Color.BLACK
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        val output = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.draw(Canvas(output)) }
        assertEquals("The preview should cover the touched canvas region", Color.BLACK, output.getPixel(100, 100))
        send(view, 50L, MotionEvent.ACTION_CANCEL, 100f, 100f)
        output.recycle()
    }

    @Test fun referenceAndDraftFoldersControlFillWithoutHidingSketches() {
        var committedWidth = 0
        val folder = app.inkloom.document.InkLayer(id = "reference-folder", name = "Sketch", role = app.inkloom.document.LayerRole.FOLDER,
            reference = true, draft = true)
        val line = app.inkloom.document.InkLayer(id = "line", name = "Line", parentId = folder.id)
        val paint = app.inkloom.document.InkLayer(id = "color", name = "Color")
        val pixels = PixelTileSurface(200, 200)
        pixels.beginWrite("border").use { w ->
            for (offset in -4..4) for (c in 50..150) {
                w.setPixel(c, 50 + offset, Color.BLACK); w.setPixel(c, 150 + offset, Color.BLACK)
                w.setPixel(50 + offset, c, Color.BLACK); w.setPixel(150 + offset, c, Color.BLACK)
            }
            w.commit().close()
        }
        val view = canvas {
            tool = EditorTool.FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = paint.id
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS
            setDocumentLayers(listOf(paint, folder, line)); layerOrder = listOf(paint.id, line.id)
            setRasterLayerSurfaces(mapOf(paint.id to PixelTileSurface(200, 200), line.id to pixels))
            onSparseFillCommitted = { mask, _, _, _ -> committedWidth = mask.nonZeroBounds()?.width ?: 0 }
        }
        assertTrue(line.id in view.referenceLayerIds); assertTrue(line.id in view.draftLayerIds)
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f); send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)
        assertEquals(200, committedWidth)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeDraftLayersFromReference = false }
        send(view, 100L, MotionEvent.ACTION_DOWN, 100f, 100f); send(view, 150L, MotionEvent.ACTION_UP, 100f, 100f)
        assertTrue("Including a draft reference folder must restore its boundary", committedWidth in 80..120)
    }

    @Test fun lockedAndEditingLayerExclusionsChangeTheMultipleLayerFillReference() {
        var committedWidth = 0
        fun border() = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("border").use { w ->
                for (offset in -4..4) for (c in 50..150) {
                    w.setPixel(c, 50 + offset, Color.BLACK); w.setPixel(c, 150 + offset, Color.BLACK)
                    w.setPixel(50 + offset, c, Color.BLACK); w.setPixel(150 + offset, c, Color.BLACK)
                }
                w.commit().close()
            }
        }
        val view = canvas {
            tool = EditorTool.FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = "color"
            referenceTarget = ReferenceTarget.ALL_VISIBLE
            layerOrder = listOf("color", "line")
            setRasterLayerSurfaces(mapOf("color" to PixelTileSurface(200, 200), "line" to border()))
            setProtectedLayerIds(setOf("line"))
            onSparseFillCommitted = { mask, _, _, _ -> committedWidth = mask.nonZeroBounds()?.width ?: 0 }
        }
        fun fill(time: Long): Int {
            send(view, time, MotionEvent.ACTION_DOWN, 100f, 100f); send(view, time + 50L, MotionEvent.ACTION_UP, 100f, 100f)
            return committedWidth
        }
        assertTrue("locked line art is referenced by default", fill(0L) in 80..120)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeLockedLayersFromReference = true }
        assertEquals("excluding locked layers removes the boundary", 200, fill(100L))
        // The editing layer now carries the boundary; the other layer is empty.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.excludeLockedLayersFromReference = false; view.setProtectedLayerIds(emptySet())
            view.setRasterLayerSurfaces(mapOf("color" to border(), "line" to PixelTileSurface(200, 200)))
        }
        assertTrue("the editing layer is referenced by default", fill(200L) in 80..120)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeActiveLayerFromReference = true }
        assertEquals("excluding the editing layer refers only to the others", 200, fill(300L))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.referenceTarget = ReferenceTarget.ACTIVE_LAYER }
        assertTrue("a current-layer reference ignores the editing-layer exclusion", fill(400L) in 80..120)
    }

    @Test fun referenceLayerFallbackNeverReintroducesAnExcludedEditingLayer() {
        var committedWidth = 0
        fun border() = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("border").use { w ->
                for (offset in -4..4) for (c in 50..150) {
                    w.setPixel(c, 50 + offset, Color.BLACK); w.setPixel(c, 150 + offset, Color.BLACK)
                    w.setPixel(50 + offset, c, Color.BLACK); w.setPixel(150 + offset, c, Color.BLACK)
                }
                w.commit().close()
            }
        }
        val view = canvas {
            tool = EditorTool.FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = "color"
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS; referenceLayerIds = setOf("color")
            layerOrder = listOf("color", "line")
            setRasterLayerSurfaces(mapOf("color" to border(), "line" to PixelTileSurface(200, 200)))
            onSparseFillCommitted = { mask, _, _, _ -> committedWidth = mask.nonZeroBounds()?.width ?: 0 }
        }
        fun fill(time: Long): Int {
            send(view, time, MotionEvent.ACTION_DOWN, 100f, 100f); send(view, time + 50L, MotionEvent.ACTION_UP, 100f, 100f)
            return committedWidth
        }
        assertTrue("the editing layer is the only reference layer and bounds the fill", fill(0L) in 80..120)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeActiveLayerFromReference = true }
        assertEquals("excluding it leaves nothing to refer to, so the fill covers the canvas", 200, fill(100L))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.referenceLayerIds = emptySet() }
        assertEquals("no marked reference layer: the fallback also respects the exclusion", 200, fill(200L))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeActiveLayerFromReference = false }
        assertTrue("without the exclusion the fallback still uses the editing layer", fill(300L) in 80..120)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.excludeActiveLayerFromReference = true; view.referenceLayerIds = setOf("color", "line")
            view.setRasterLayerSurfaces(mapOf("color" to border(), "line" to border()))
        }
        assertTrue("other reference layers still apply when the editing layer is excluded", fill(400L) in 80..120)
    }

    private fun borderSurface() = PixelTileSurface(200, 200).also { surface ->
        surface.beginWrite("border").use { w ->
            for (offset in -4..4) for (c in 50..150) {
                w.setPixel(c, 50 + offset, Color.BLACK); w.setPixel(c, 150 + offset, Color.BLACK)
                w.setPixel(50 + offset, c, Color.BLACK); w.setPixel(150 + offset, c, Color.BLACK)
            }
            w.commit().close()
        }
    }
    private fun whiteSurface() = PixelTileSurface(200, 200).also { surface ->
        surface.beginWrite("white").use { w -> for (y in 0 until 200) for (x in 0 until 200) w.setPixel(x, y, Color.WHITE); w.commit().close() }
    }
    private fun fillWidth(view: InkCanvasView, time: Long, result: () -> Int): Int {
        send(view, time, MotionEvent.ACTION_DOWN, 100f, 100f); send(view, time + 50L, MotionEvent.ACTION_UP, 100f, 100f)
        return result()
    }

    @Test fun excludingAnEmptyLockedClippingBaseDoesNotReattachItsClippedLines() {
        var width = 0
        val view = canvas {
            tool = EditorTool.FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = "color"
            referenceTarget = ReferenceTarget.ALL_VISIBLE
            layerOrder = listOf("color", "locked", "clip")
            setRasterLayerSurfaces(mapOf("color" to whiteSurface(), "locked" to PixelTileSurface(200, 200), "clip" to borderSurface()))
            setProtectedLayerIds(setOf("locked")); clippedLayers = setOf("clip")
            onSparseFillCommitted = { mask, _, _, _ -> width = mask.nonZeroBounds()?.width ?: 0 }
        }
        assertEquals("the empty clipping base hides the lines", 200, fillWidth(view, 0L) { width })
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeLockedLayersFromReference = true }
        assertEquals("excluding the base must not re-clip the lines to the layer below", 200, fillWidth(view, 100L) { width })
    }

    @Test fun excludedClippingBasesInsideFoldersBehaveAsHiddenAndKeepTheTree() {
        var width = 0
        val under = app.inkloom.document.InkLayer(id = "under", name = "Under")
        val color = app.inkloom.document.InkLayer(id = "color", name = "Color")
        val group = app.inkloom.document.InkLayer(id = "group", name = "Group", role = app.inkloom.document.LayerRole.FOLDER)
        val base = app.inkloom.document.InkLayer(id = "base", name = "Base", parentId = group.id)
        val clip = app.inkloom.document.InkLayer(id = "clip", name = "Clip", parentId = group.id, clippedToBelow = true)
        val view = canvas {
            tool = EditorTool.FILL; fingerDrawingEnabled = true; pagePaperColor = Color.WHITE
            pageModelWidth = 200f; pageModelHeight = 200f; activeLayerId = color.id
            referenceTarget = ReferenceTarget.ALL_VISIBLE
            // The opaque layer directly beneath the group would expose a wrong re-clip.
            setDocumentLayers(listOf(under, group, base, clip, color)); layerOrder = listOf("under", "base", "clip", "color")
            setRasterLayerSurfaces(mapOf("under" to whiteSurface(), "color" to PixelTileSurface(200, 200),
                "base" to whiteSurface(), "clip" to borderSurface()))
            clippedLayers = setOf("clip")
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime(64).stateFor("reference-tree", "page", 200, 200))
            onSparseFillCommitted = { mask, _, _, _ -> width = mask.nonZeroBounds()?.width ?: 0 }
        }
        fun colorRange(): Boolean {
            var found = false
            // Clear the probe selection so the next fill uses the reference instead of the selection.
            InstrumentationRegistry.getInstrumentation().runOnMainSync { found = view.selectColorRange(Color.BLACK, .05f, false); view.clearSelection() }
            return found
        }
        assertTrue("an opaque base shows its clipped lines", fillWidth(view, 0L) { width } in 80..120)
        assertTrue(colorRange())
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.setProtectedLayerIds(setOf("base")); view.excludeLockedLayersFromReference = true }
        assertEquals("an excluded locked base hides the lines clipped to it", 200, fillWidth(view, 100L) { width })
        assertFalse("color range sees the same reference as fill", colorRange())
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.excludeLockedLayersFromReference = false; view.setProtectedLayerIds(emptySet())
            view.setDocumentLayers(listOf(under, group, base.copy(draft = true), clip, color))
        }
        assertEquals("an excluded draft base hides its clipped lines too", 200, fillWidth(view, 200L) { width })
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.excludeDraftLayersFromReference = false }
        assertTrue("including drafts restores the clipped lines", fillWidth(view, 300L) { width } in 80..120)
    }

    @Test fun referenceTargetConfinesFillToMarkedLineArtLayer() {
        var committedWidth = 0f
        val color = PixelTileSurface(200, 200)
        val lineArt = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("V5 reference border").use { transaction ->
                for (offset in -4..4) {
                    for (coordinate in 50..150) {
                        transaction.setPixel(coordinate, 50 + offset, Color.BLACK)
                        transaction.setPixel(coordinate, 150 + offset, Color.BLACK)
                        transaction.setPixel(50 + offset, coordinate, Color.BLACK)
                        transaction.setPixel(150 + offset, coordinate, Color.BLACK)
                    }
                }
                transaction.commit().close()
            }
        }
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            pageModelWidth = 200f
            pageModelHeight = 200f
            activeLayerId = "color"
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS
            referenceLayerIds = setOf("line-art")
            layerOrder = listOf("color", "line-art")
            setRasterLayerSurfaces(mapOf("color" to color, "line-art" to lineArt))
            onSparseFillCommitted = { mask, _, _, _ ->
                committedWidth = mask.nonZeroBounds()?.width?.toFloat() ?: 0f
            }
        }

        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)

        assertTrue("V5 reference line art should keep the fill inside its boundary", committedWidth in 80f..120f)
        committedWidth = 0f
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.fillTargetMode = app.inkloom.settings.FillTargetMode.TRANSPARENT_ONLY
        }
        send(view, 100L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 150L, MotionEvent.ACTION_UP, 100f, 100f)
        assertTrue("Transparent target with the same reference line art stays inside the boundary", committedWidth in 80f..120f)
    }

    @Test fun transparentFillIgnoresOpaquePaper() {
        var commits = 0
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            fillTargetMode = app.inkloom.settings.FillTargetMode.TRANSPARENT_ONLY
            onSparseFillCommitted = { mask, _, _, _ ->
                if (!mask.isEmpty) commits++
            }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)
        assertEquals("Paper is excluded from transparent-target sampling", 1, commits)
    }

    @Test fun antiAliasedReferenceLineProducesPartialFillMaskWithoutCrossingOpaqueInk() {
        val color = PixelTileSurface(200, 200)
        val lineArt = PixelTileSurface(200, 200).also { surface ->
            surface.beginWrite("antialiased line-art boundary").use { transaction ->
                for (y in 0 until 200) {
                    transaction.setPixel(100, y, Color.rgb(128, 128, 128))
                    transaction.setPixel(101, y, Color.BLACK)
                }
                transaction.commit().close()
            }
        }
        var edgeAlpha = -1
        var inkAlpha = -1
        val view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            pageModelWidth = 200f
            pageModelHeight = 200f
            activeLayerId = "color"
            referenceTarget = ReferenceTarget.REFERENCE_LAYERS
            referenceLayerIds = setOf("line-art")
            layerOrder = listOf("color", "line-art")
            setRasterLayerSurfaces(mapOf("color" to color, "line-art" to lineArt))
            onSparseFillCommitted = { mask, _, _, _ ->
                edgeAlpha = mask.alphaAt(100, 100)
                inkAlpha = mask.alphaAt(101, 100)
            }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 20f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 20f, 100f)
        assertTrue("Antialiased reference line receives partial edge coverage (was $edgeAlpha)", edgeAlpha in 1..254)
        assertEquals("Opaque contour must still block the fill", 0, inkAlpha)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.fillAntiAlias = false }
        send(view, 100L, MotionEvent.ACTION_DOWN, 20f, 100f)
        send(view, 150L, MotionEvent.ACTION_UP, 20f, 100f)
        assertEquals("Disabling antialiasing restores a hard boundary", 0, edgeAlpha)
    }

    @Test fun fillSelectionCommitsTheSelectionMaskInsteadOfFloodingAroundInk() {
        var committed = false
        val view = canvas {
            onSparseFillCommitted = { mask, _, _, _ ->
                committed = mask.logicalWidth > 1 && mask.logicalHeight > 1 &&
                    mask.alphaAt(mask.logicalWidth / 2, mask.logicalHeight / 2) > 0
            }
        }

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertTrue(view.selectAllEditableStrokes())
            assertTrue(view.fillSelection())
        }
        assertTrue("Selection launcher fill must commit the exact selection mask", committed)
    }

    @Test fun bucketFillsInsideTheSelectionOnlyAndATapOutsideItDoesNothing() {
        var committedMask: app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot? = null
        val view = canvas {
            pageModelWidth = 200f
            pageModelHeight = 200f
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            selectionShape = app.inkloom.settings.SelectionShape.RECTANGLE
            onSparseFillCommitted = { mask, _, _, _ ->
                committedMask = mask
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.tool = EditorTool.SELECT
            sendDirect(view, 0L, MotionEvent.ACTION_DOWN, 50f, 50f)
            sendDirect(view, 20L, MotionEvent.ACTION_MOVE, 150f, 150f)
            sendDirect(view, 40L, MotionEvent.ACTION_UP, 150f, 150f)
            view.tool = EditorTool.FILL
            sendDirect(view, 60L, MotionEvent.ACTION_DOWN, 10f, 10f)
            sendDirect(view, 80L, MotionEvent.ACTION_UP, 10f, 10f)
            view.finishPendingFill()
            assertNull("Outside the selection nothing fills", committedMask)
            sendDirect(view, 100L, MotionEvent.ACTION_DOWN, 100f, 100f)
            sendDirect(view, 120L, MotionEvent.ACTION_UP, 100f, 100f)
            view.finishPendingFill()
        }
        val mask = requireNotNull(committedMask)
        assertTrue(mask.alphaAt(mask.logicalWidth / 2, mask.logicalHeight / 2) > 0)
        assertEquals(0, mask.alphaAt(mask.logicalWidth / 20, mask.logicalHeight / 20))
    }

    @Test fun committedBucketFillIsRemovedAndRestoredAsOneHistoryAction() {
        var visibleFills = 0
        lateinit var view: InkCanvasView
        view = canvas {
            tool = EditorTool.FILL
            fingerDrawingEnabled = true
            pagePaperColor = Color.WHITE
            onSparseFillCommitted = { _, _, _, _ ->
                visibleFills++
                view.recordExternalEdit(undo = { visibleFills-- }, redo = { visibleFills++ })
            }
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 50L, MotionEvent.ACTION_UP, 100f, 100f)
        assertEquals(1, visibleFills)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.undo() }
        assertEquals(0, visibleFills)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.redo() }
        assertEquals(1, visibleFills)
    }

    private fun sendDirect(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0).also {
            try { view.onTouchEvent(it) } finally { it.recycle() }
        }
    }
}
