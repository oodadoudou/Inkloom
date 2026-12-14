package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot

/** On a large page the bucket fills in page pixels, so a one-pixel line still holds the fill. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargePageFillCanvasTest {
    private val page = 4096; private val centre = 2048; private val radius = 300

    /** The ring: black a pixel wide, open on the right over [gap] rows. */
    private fun onRing(x: Int, y: Int, gap: Int) = abs(hypot((x - centre).toDouble(), (y - centre).toDouble()) - radius) < .75 &&
        !(x > centre && abs(y - centre) * 2 < gap)

    /** A 400 px view of a 4096 px page holding the ring around its centre. */
    private fun ringView(gap: Int = 0): InkCanvasView {
        val surface = PixelTileSurface(page, page)
        surface.beginWrite("ring").use { write ->
            for (y in centre - radius - 2..centre + radius + 2) for (x in centre - radius - 2..centre + radius + 2)
                if (onRing(x, y, gap)) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        return InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
        }
    }

    private fun tapCentre(view: InkCanvasView, finish: Boolean = true) {
        fun stylus(action: Int, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; y = 200f; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L)
        stylus(MotionEvent.ACTION_UP, 30L)
        shadowOf(Looper.getMainLooper()).idle()
        if (finish) view.finishPendingFill()
    }

    @Test fun aMagicWandTapsPagePixelSelectionIsWorkedOutOffTheUiThreadAndIsWhatUndoAndRedoRestore() {
        val worker = ArrayDeque<Runnable>()
        val edges = ArrayDeque<Runnable>()
        val view = wandView().apply {
            fillWorker = java.util.concurrent.Executor { worker.addLast(it) }
            selectionWorker = java.util.concurrent.Executor { edges.addLast(it) }
        }
        tapCentre(view, finish = false)
        assertTrue("the flood waits for the worker", worker.isNotEmpty())
        while (worker.isNotEmpty()) { worker.removeFirst().run(); shadowOf(Looper.getMainLooper()).idle() }
        fun assertRefined(message: String) {
            val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "$message: nothing selected" }
            assertEquals("$message: inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
            assertEquals("$message: beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
            assertEquals("$message: far outside", 0, mask.alphaAt(100, 100))
        }
        assertRefined("landed")
        assertEquals("the marching ants are not worked out on the UI thread", null, view.selectionMarchingAnts)
        while (edges.isNotEmpty()) edges.removeFirst().run()
        shadowOf(Looper.getMainLooper()).idle()
        val ants = requireNotNull(view.selectionMarchingAnts) { "no marching ants" }
        val around = requireNotNull(ants.nonZeroBounds()) { "the marching ants are empty" }
        assertTrue("ants along the ring: $around", around.left in centre - radius - 3..centre - radius + 3 &&
            around.right in centre + radius - 3..centre + radius + 3)
        view.undo()
        assertTrue("undo leaves no selection", view.selectionMaskSurfaceSnapshot()?.isEmpty != false)
        view.redo()
        assertRefined("redo")
    }

    @Test fun aMagicWandTapOnA4096PageStopsAtAOnePixelLine() {
        val view = ringView().apply {
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", page, page))
            tool = EditorTool.SELECT
            selectionShape = app.inkloom.settings.SelectionShape.MAGIC_WAND
        }
        tapCentre(view)
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "the tap selected nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    @Test fun aBucketTapOnA4096PageStopsAtAOnePixelLine() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = ringView().apply {
            tool = EditorTool.FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    @Test fun aBucketTapWithCloseGapOnA4096PageFillsAsTheFullResolutionFill() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = ringView(gap = 3).apply {
            tool = EditorTool.FILL
            fillCloseGapPixels = 6f
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        // Full-resolution reference: today's fill on the page's own pixels around the ring.
        val left = centre - radius - 60; val crop = 2 * radius + 120
        val pixels = IntArray(crop * crop) { if (onRing(left + it % crop, left + it / crop, 3)) Color.BLACK else Color.TRANSPARENT }
        val source = android.graphics.Bitmap.createBitmap(pixels, crop, crop, android.graphics.Bitmap.Config.ARGB_8888)
        val result = app.inkloom.document.FloodFill.fill(source, crop / 2, crop / 2, 64, closeGapPixels = 6)
        val expected = IntArray(crop * crop)
        val row = IntArray(result.width)
        for (y in 0 until result.height) {
            result.mask.getPixels(row, 0, result.width, 0, y, result.width, 1)
            for (x in 0 until result.width) expected[(result.top + y) * crop + result.left + x] = row[x] ushr 24
        }
        assertEquals("the gap is closed", 0, expected[(crop / 2) * crop + crop - 10])
        val actual = IntArray(crop * crop) { mask.alphaAt(left + it % crop, left + it / crop) }
        assertEquals(expected.toList(), actual.toList())
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    @Test fun aBucketTapWithConnectedPixelsOnlyOffOnA4096PageLeavesAOnePixelLineUnfilled() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = ringView().apply {
            tool = EditorTool.FILL
            fillConnectedOnly = false
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        assertEquals("inside", 255, mask.alphaAt(centre, centre))
        assertEquals("outside, not connected", 255, mask.alphaAt(100, 100))
        assertEquals("on the line", 0, mask.alphaAt(centre + radius, centre))
    }

    @Test fun aBucketTapOnASmallPageFillsInCanvasPixelsAndStopsAtAOnePixelLine() {
        // A 1200 px page draws on a 1600 px canvas; the 400 px view sees the line at a quarter pixel.
        val canvas = 1600; val middle = 800
        val surface = PixelTileSurface(canvas, canvas)
        surface.beginWrite("ring").use { write ->
            for (y in middle - radius - 2..middle + radius + 2) for (x in middle - radius - 2..middle + radius + 2)
                if (abs(hypot((x - middle).toDouble(), (y - middle).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        var committed: MaskTileSurfaceSnapshot? = null
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = 1200f; pageModelHeight = 1200f
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            tool = EditorTool.FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / canvas, y * mask.logicalHeight / canvas)
        assertEquals("inside the line", 255, alpha(middle + radius - 3, middle))
        assertEquals("beyond the line", 0, alpha(middle + radius + 3, middle))
        assertEquals("far outside", 0, alpha(50, 50))
    }

    @Test fun aBucketReferringToVectorCentreLinesOnA4096PageStopsAtTheCentreLine() {
        // A ring drawn as a vector line; the fill refers to its centre line, a pixel wide on the page.
        val ring = app.inkloom.document.VectorStroke(id = "ring", points = (0..720).flatMap { step ->
            val angle = step * Math.PI / 360
            listOf(((centre + radius * kotlin.math.cos(angle)) / page).toFloat(), ((centre + radius * kotlin.math.sin(angle)) / page).toFloat(), 1f)
        }, colorArgb = Color.BLACK, diameter = .5f, minimumPressureScale = 0f)
        var committed: MaskTileSurfaceSnapshot? = null
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to PixelTileSurface(page, page), "lines" to PixelTileSurface(page, page)))
            setDocumentLayers(listOf(app.inkloom.document.InkLayer(id = "ink", name = "ink"), app.inkloom.document.InkLayer(id = "lines", name = "lines")))
            setVectorLayers(mapOf("lines" to app.inkloom.document.VectorLayerContent(listOf(ring))), app.inkloom.document.PageCrop())
            fillVectorCenterLines = true
            tool = EditorTool.FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 3, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 3, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    /** A 1200 px page drawing on a 1600 px canvas with a one-pixel ring around (800, 800); the 400 px view sees the line at a quarter pixel. */
    private fun smallPageView(): InkCanvasView {
        val surface = PixelTileSurface(1600, 1600)
        surface.beginWrite("ring").use { write ->
            for (y in 800 - radius - 2..800 + radius + 2) for (x in 800 - radius - 2..800 + radius + 2)
                if (abs(hypot((x - 800).toDouble(), (y - 800).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        return InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = 1200f; pageModelHeight = 1200f
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
        }
    }

    /** A stylus stroke through view points given as x, y pairs. */
    private fun stroke(view: InkCanvasView, vararg xy: Float) {
        fun stylus(action: Int, time: Long, x: Float, y: Float) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        val last = xy.size / 2 - 1
        for (i in 0..last) stylus(when (i) { 0 -> MotionEvent.ACTION_DOWN; last -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE },
            10L + i * 16L, xy[2 * i], xy[2 * i + 1])
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun encloseAndFillOnASmallPageFillsInCanvasPixelsInsideAOnePixelLine() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = smallPageView().apply {
            tool = EditorTool.FILL
            fillSubTool = app.inkloom.document.FillSubTool.ENCLOSE_AND_FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        stroke(view, 100f, 100f, 200f, 95f, 305f, 100f, 300f, 200f, 305f, 305f, 200f, 300f, 95f, 300f, 100f, 200f, 100f, 100f)
        val mask = requireNotNull(committed) { "the lasso filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / 1600, y * mask.logicalHeight / 1600)
        assertEquals("inside the line", 255, alpha(800, 800))
        assertEquals("beyond the line", 0, alpha(800 + radius + 4, 800))
        assertEquals(1600 to 1600, mask.logicalWidth to mask.logicalHeight)
    }

    @Test fun advancedFillOfClosedAreasOnASmallPageFillsInCanvasPixelsInsideAOnePixelLine() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = smallPageView().apply { onSparseFillCommitted = { mask, _, _, _ -> committed = mask } }
        view.selectAllEditableStrokes()
        view.advancedFill(AdvancedFillRequest(Color.BLACK, 1f, app.inkloom.brushpresetv5.BrushBlendMode.NORMAL, referMultiple = true,
            vectorPath = false, imageBorder = false, closeGapPixels = 0f, areaScalingPixels = 0f,
            mask = app.inkloom.document.AdvancedFillMask.Options(closedArea = true)))
        val mask = requireNotNull(committed) { "the advanced fill filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / 1600, y * mask.logicalHeight / 1600)
        assertEquals("inside the line", 255, alpha(800, 800))
        assertEquals("beyond the line", 0, alpha(800 + radius + 4, 800))
    }

    @Test fun gapCheckOnASmallPageFindsTheGapInAOnePixelLine() {
        val surface = PixelTileSurface(1600, 1600)
        surface.beginWrite("ring").use { write ->
            for (y in 800 - radius - 2..800 + radius + 2) for (x in 800 - radius - 2..800 + radius + 2)
                if (abs(hypot((x - 800).toDouble(), (y - 800).toDouble()) - radius) < .75 && !(x > 800 && abs(y - 800) < 2)) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = 1200f; pageModelHeight = 1200f
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
        }
        val reference = view.gapCheckReference()
        val gaps = app.inkloom.engine.v5.fill.GapCheck.find(reference.pixels, reference.width, reference.height, reference.maxGapPixels)
        assert(gaps.any { abs(it.x * 1600 / reference.width - (800 + radius)) < 8 && abs(it.y * 1600 / reference.height - 800) < 8 }) {
            "no gap at the ring's opening: $gaps"
        }
    }

    @Test fun contourLinePaintOnASmallPageClosesTheAreaOfAOnePixelLine() {
        // A red contour on a 1200 px canvas seen through a 300 px view: the line is a quarter pixel there.
        val surface = PixelTileSurface(1200, 1200)
        surface.beginWrite("ring").use { write ->
            for (y in 600 - radius - 2..600 + radius + 2) for (x in 600 - radius - 2..600 + radius + 2)
                if (abs(hypot((x - 600).toDouble(), (y - 600).toDouble()) - radius) < .75) write.setPixel(x, y, Color.rgb(200, 40, 40))
            write.commit().close()
        }
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 300, 300)
            pageModelWidth = 1200f; pageModelHeight = 1200f
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            tool = EditorTool.GRADIENT
            gradientContourPaint = true
        }
        val rejected = mutableListOf<String>()
        view.onPaintCapabilityRejected = { rejected += it }
        stroke(view, 150f, 150f, 150f, 150f)
        assert(surface.snapshot().pixelAt(600, 600) ushr 24 != 0) { "the closed area was not painted $rejected" }
        assertEquals("outside the line", 0, surface.snapshot().pixelAt(600 + radius + 20, 600) ushr 24)
    }

    @Test fun colorRangeSelectsAOnePixelLineInTheSelectionsOwnPixels() {
        val surface = PixelTileSurface(1600, 1600)
        surface.beginWrite("ring").use { write ->
            for (y in 800 - radius - 2..800 + radius + 2) for (x in 800 - radius - 2..800 + radius + 2)
                if (abs(hypot((x - 800).toDouble(), (y - 800).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = 1600f; pageModelHeight = 1600f
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", 1600, 1600))
        }
        view.selectColorRange(Color.BLACK, .2f, includeAlpha = true)
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "nothing was selected" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / 1600, y * mask.logicalHeight / 1600)
        assertEquals("on the line", 255, alpha(800 + radius, 800))
        assertEquals("beside the line", 0, alpha(800 + radius + 3, 800))
        assertEquals("inside", 0, alpha(800, 800))
    }

    private fun wandView(gap: Int = 0) = ringView(gap).apply {
        bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", page, page))
        tool = EditorTool.SELECT
        selectionShape = app.inkloom.settings.SelectionShape.MAGIC_WAND
    }

    @Test fun aMagicWandTapWithCloseGapOnA4096PageStopsAtAOnePixelLineAndClosesItsGap() {
        val view = wandView(gap = 3).apply { selectionCloseGapLevel = 1 }
        tapCentre(view)
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "the tap selected nothing" }
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 8, centre - 40))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre - 40))
        assertEquals("past the closed gap", 0, mask.alphaAt(centre + radius + 10, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    @Test fun aMagicWandTapWithContiguousOffOnA4096PageLeavesAOnePixelLineOut() {
        val view = wandView().apply { selectionContiguous = false }
        tapCentre(view)
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "the tap selected nothing" }
        assertEquals("inside", 255, mask.alphaAt(centre, centre))
        assertEquals("outside, not connected", 255, mask.alphaAt(100, 100))
        assertEquals("on the line", 0, mask.alphaAt(centre + radius, centre))
        assertEquals("beside the line", 255, mask.alphaAt(centre + radius + 2, centre))
    }

    @Test fun aBucketTapOnA4096PageLandsItsFillAfterThePenLiftAndBeforeTheNextContact() {
        var committed: MaskTileSurfaceSnapshot? = null
        val queued = ArrayDeque<Runnable>()
        val view = ringView().apply {
            tool = EditorTool.FILL
            fillWorker = java.util.concurrent.Executor { queued.addLast(it) }
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        fun stylus(action: Int, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; y = 200f; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L)
        stylus(MotionEvent.ACTION_UP, 30L)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the flood waits for the worker, not the pen lift", null, committed)
        assertEquals(1, queued.size)
        queued.removeFirst().run()
        shadowOf(Looper.getMainLooper()).idle()
        val mask = requireNotNull(committed) { "the fill did not land" }
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        // A fill still being worked out lands before the next contact starts.
        committed = null
        stylus(MotionEvent.ACTION_DOWN, 50L)
        stylus(MotionEvent.ACTION_UP, 70L)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(null, committed)
        stylus(MotionEvent.ACTION_DOWN, 90L)
        assertEquals("the pending fill lands on the next contact", 255, requireNotNull(committed).alphaAt(centre, centre))
    }

    @Test fun selectAllAndAdvancedFillOnAnA4PageAt1600PxFillsInCanvasPixelsInsideAOnePixelLine() = selectAllAndAdvancedFill(1600, 2263)

    @Test fun selectAllAndAdvancedFillOnAnA4PageAt600DpiFillsInCanvasPixelsInsideAOnePixelLine() = selectAllAndAdvancedFill(4961, 7016)

    private fun selectAllAndAdvancedFill(w: Int, h: Int) {
        val surface = PixelTileSurface(w, h)
        surface.beginWrite("ring").use { write ->
            for (y in 1100 - radius - 2..1100 + radius + 2) for (x in 800 - radius - 2..800 + radius + 2)
                if (abs(hypot((x - 800).toDouble(), (y - 1100).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        var committed: MaskTileSurfaceSnapshot? = null
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400 * h / w)
            pageModelWidth = w.toFloat(); pageModelHeight = h.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        view.selectAllEditableStrokes()
        view.advancedFill(AdvancedFillRequest(Color.BLACK, 1f, app.inkloom.brushpresetv5.BrushBlendMode.NORMAL, referMultiple = true,
            vectorPath = false, imageBorder = false, closeGapPixels = 0f, areaScalingPixels = 0f,
            mask = app.inkloom.document.AdvancedFillMask.Options(closedArea = true)))
        val mask = requireNotNull(committed) { "the advanced fill filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / w, y * mask.logicalHeight / h)
        assertEquals("inside the line", 255, alpha(800, 1100))
        assertEquals("beyond the line", 0, alpha(800 + radius + 3, 1100))
        assertEquals("far outside", 0, alpha(50, 50))
    }

    @Test fun contourLinePaintOnAnA4PageAt1600PxShadesInCanvasPixelsUpToAOnePixelLine() = contourPaint(1600, 2263)

    @Test fun contourLinePaintOnAnA4PageAt600DpiShadesInCanvasPixelsUpToAOnePixelLine() = contourPaint(4961, 7016)

    private fun contourPaint(w: Int, h: Int) {
        val surface = PixelTileSurface(w, h)
        surface.beginWrite("ring").use { write ->
            for (y in 1100 - radius - 2..1100 + radius + 2) for (x in 800 - radius - 2..800 + radius + 2)
                if (abs(hypot((x - 800).toDouble(), (y - 1100).toDouble()) - radius) < .75) write.setPixel(x, y, Color.rgb(200, 40, 40))
            write.commit().close()
        }
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400 * h / w)
            pageModelWidth = w.toFloat(); pageModelHeight = h.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            tool = EditorTool.GRADIENT
            gradientContourPaint = true
        }
        val rejected = mutableListOf<String>()
        view.onPaintCapabilityRejected = { rejected += it }
        val at = 800f * 400 / w
        stroke(view, at, 1100f * 400 / w, at, 1100f * 400 / w)
        val pixels = surface.snapshot()
        assert(pixels.pixelAt(800, 1100) ushr 24 != 0) { "the closed area was not painted $rejected" }
        assert(pixels.pixelAt(800 + radius - 2, 1100) ushr 24 != 0) { "not painted up to the line" }
        assertEquals("just outside the line", 0, pixels.pixelAt(800 + radius + 2, 1100) ushr 24)
        assertEquals("far outside", 0, pixels.pixelAt(50, 50) ushr 24)
    }

    @Test fun undoRightAfterABucketTapTakesBackItsFillAndRedoBringsItBack() {
        val queued = ArrayDeque<Runnable>()
        val view = ringView().apply {
            tool = EditorTool.FILL
            fillWorker = java.util.concurrent.Executor { queued.addLast(it) }
            onSparseFillCommitted = { mask, colour, opacity, edge -> paintFillIntoActiveRaster(mask, colour, opacity, edge) }
        }
        val surface = requireNotNull(view.rasterTileSurfaceFor("ink"))
        fun stylus(action: Int, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; y = 200f; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L)
        stylus(MotionEvent.ACTION_UP, 30L)
        // Undo before the fill has been worked out.
        view.undo()
        do { shadowOf(Looper.getMainLooper()).idle(); queued.removeFirstOrNull()?.run() } while (queued.isNotEmpty() || shadowOf(Looper.getMainLooper()).isIdle.not())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("undo takes back the fill", 0, surface.snapshot().pixelAt(centre, centre) ushr 24)
        view.redo()
        shadowOf(Looper.getMainLooper()).idle()
        assert(surface.snapshot().pixelAt(centre, centre) ushr 24 != 0) { "redo brings the fill back" }
    }
}
