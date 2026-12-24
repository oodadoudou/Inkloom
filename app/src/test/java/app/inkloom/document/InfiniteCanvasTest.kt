package app.inkloom.document

import app.inkloom.engine.v5.history.EngineTransaction
import app.inkloom.engine.v5.history.EngineTransactionJournal
import app.inkloom.engine.v5.history.HistoryStep
import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** An infinite canvas grows by whole tiles around the work, keeps every pixel, saves, exports what is drawn and undoes its growth. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InfiniteCanvasTest {
    private val assets by lazy { DocumentAssetService(RuntimeEnvironment.getApplication()) }
    private val width = 1664
    private val height = 1280
    private val red = 0xffff0000.toInt()
    private val green = 0xff00ff00.toInt()
    private val blue = 0xff0000ff.toInt()
    private val white = 0xffffffff.toInt()

    /** A dot near each edge: left, top, right and bottom. */
    private val dots = listOf(10 to 640, 800 to 12, 1650 to 600, 900 to 1270)
    private val colours = listOf(red, green, blue, white)

    private fun page(): InkPage {
        val surface = PixelTileSurface(width, height).apply {
            beginWrite("dots").run {
                dots.forEachIndexed { index, (x, y) -> setPixel(x, y, colours[index]) }
                commit().close()
            }
        }
        val layer = InkLayer(id = "ink", name = "Ink", rasterTileSurface = assets.saveRasterTileSurface(surface))
        return InkPage(width = width.toFloat(), height = height.toFloat(), layers = listOf(layer), infinite = true)
    }

    private fun grow(page: InkPage, growth: InfiniteCanvas.Growth): PreparedPageGeometry = assets.prepareCanvasSize(page,
        CanvasSizeRequest(growth.width(width).toFloat(), growth.height(height).toFloat(), page.dpi,
            offset = growth.offsetX.toFloat() to growth.offsetY.toFloat()))

    private fun pixels(page: InkPage) = assets.loadRasterTileSurface(page.layers.single().rasterTileSurface!!).snapshot()

    @Test fun aBrushStaysAsWideAsItWasWhenThePageGrows() {
        val page = page()
        assertEquals(1664f, page.brushPageWidth, 0f)
        grow(page, InfiniteCanvas.Growth(2, 0, 3, 1)).use { first ->
            val grown = first.edit.after
            assertEquals(1664f + 5 * 128, grown.width, 0f)
            assertEquals(1664f, grown.brushPageWidth, 0f)
            val request = CanvasSizeRequest(grown.width + 256f, grown.height, grown.dpi)
            assets.prepareCanvasSize(grown, request).use { assertEquals(1664f, it.edit.after.brushPageWidth, 0f) }
            // Scaled with its picture, the page's brushes scale too.
            assets.prepareCanvasSize(grown, CanvasSizeRequest(grown.width * 2, grown.height * 2, grown.dpi, mode = CanvasResizeMode.RESAMPLE))
                .use { assertEquals(3328f, it.edit.after.brushPageWidth, 0f) }
            // Taken back, the page is as before.
            assertEquals(page, first.edit.apply(grown, undo = true))
            val out = java.io.ByteArrayOutputStream()
            DocumentCheckpointCodec.write(InkDocument(title = "canvas", pages = listOf(grown)), out)
            assertTrue(out.toString().contains("\"brushWidth\":1664.0"))
        }
        // An ordinary page's brushes follow its width, as ever.
        val plain = page.copy(infinite = false)
        assets.prepareCanvasSize(plain, CanvasSizeRequest(2000f, 1280f, plain.dpi)).use { assertEquals(2000f, it.edit.after.brushPageWidth, 0f) }
    }

    @Test fun workNearEveryEdgeGrowsThePageThatWayByWholeTiles() {
        val plan = InfiniteCanvas.plan(width, height, PixelRect(10, 12, 1651, 1271))
        val growth = (plan as InfiniteCanvas.Plan.Grow).growth
        // Room for 1024 px beyond the work on each side, in 128 px tiles.
        assertEquals(InfiniteCanvas.Growth(8, 8, 8, 8), growth)
        assertFalse(plan.reachedLimit)
        // Work well inside the page asks for nothing.
        assertEquals(InfiniteCanvas.Plan.None, InfiniteCanvas.plan(width, height, PixelRect(600, 600, 900, 700)))
        // Only the side the work nears grows.
        assertEquals(InfiniteCanvas.Growth(0, 0, 8, 0), (InfiniteCanvas.plan(width, height, PixelRect(900, 600, 1664, 700)) as InfiniteCanvas.Plan.Grow).growth)
    }

    @Test fun growingInAllFourDirectionsKeepsEveryPixel() {
        val before = page()
        val growth = InfiniteCanvas.Growth(2, 3, 1, 4)
        grow(before, growth).use { prepared ->
            val after = prepared.edit.after
            assertEquals(width + 3 * 128f, after.width)
            assertEquals(height + 7 * 128f, after.height)
            val grown = pixels(after)
            dots.forEachIndexed { index, (x, y) ->
                assertEquals("dot $index moved with the page", colours[index], grown.pixelAt(x + 256, y + 384))
            }
            assertEquals("the new room is empty", 0, grown.pixelAt(10, 640))
            assertEquals("no pixel was added or lost", 4, grown.tileInfo.sumOf { it.nonTransparentPixelCount })
        }
    }

    @Test fun aWindowThatShowsPastTheEdgeGrowsThePageToCoverIt() {
        val plan = InfiniteCanvas.plan(width, height, null, PixelRect(-300, -10, 1000, 900))
        assertEquals(InfiniteCanvas.Growth(3, 1, 0, 0), (plan as InfiniteCanvas.Plan.Grow).growth)
        // Zoomed far out, the window would make the page huge: it is left as it is.
        assertEquals(InfiniteCanvas.Plan.None, InfiniteCanvas.plan(width, height, null, PixelRect(-20_000, -20_000, 20_000, 20_000)))
    }

    @Test fun thePageStopsAtTheCanvasLimitsAndSaysSo() {
        // Already as wide as a canvas can be, with work across it up to the right edge.
        assertEquals(InfiniteCanvas.Plan.AtLimit, InfiniteCanvas.plan(8192, 4096, PixelRect(600, 1000, 8190, 1200)))
        // Near the limit: it grows as far as it can, and reports that it reached it.
        val near = InfiniteCanvas.plan(7936, 4096, PixelRect(600, 1000, 7930, 1200)) as InfiniteCanvas.Plan.Grow
        assertEquals(InfiniteCanvas.Growth(0, 0, 2, 0), near.growth)
        assertTrue(near.reachedLimit)
        // The pixel budget counts too: 8192 × 8192 is the most.
        val square = InfiniteCanvas.plan(8192, 8064, PixelRect(700, 700, 7400, 8060))
        assertEquals(InfiniteCanvas.Growth(0, 0, 0, 1), (square as InfiniteCanvas.Plan.Grow).growth)
        assertTrue(InfiniteCanvas.fits(8192, 8064, square.growth))
        assertFalse(InfiniteCanvas.fits(8192, 8192, InfiniteCanvas.Growth(0, 0, 0, 1)))
    }

    @Test fun atTheLimitEmptyRoomFarFromTheWorkIsGivenBack() {
        // A page zoomed out to the limit, with the work near its left edge: the empty right gives room back.
        val plan = InfiniteCanvas.plan(8192, 4096, PixelRect(100, 1500, 900, 2500)) as InfiniteCanvas.Plan.Grow
        assertEquals(8, plan.growth.left)
        assertTrue("the far side gives room back", plan.growth.right < 0)
        assertFalse(plan.reachedLimit)
        assertTrue(InfiniteCanvas.fits(8192, 4096, plan.growth))
        // The work keeps its room on the side that gave some back.
        assertTrue(plan.growth.width(8192) - (900 + 1024) >= 1024)
        // Room the window shows is not given back.
        val shown = InfiniteCanvas.plan(8192, 4096, PixelRect(100, 1500, 900, 2500), PixelRect(0, 0, 8192, 4096))
        assertEquals(InfiniteCanvas.Plan.AtLimit, shown)
    }

    @Test fun anInfiniteCanvasSavesAndReopensUnderItsOwnSchema() {
        val plain = DocumentKinds.picture("Plain", DocumentKind.CANVAS, 1600, 1200, 0xffffffffL, 300)
        val infinite = plain.copy(id = "infinite", pages = plain.pages.map { it.copy(infinite = true) })
        assertTrue("a file with no infinite page stays on schema 5", DocumentCheckpointCodec.encode(plain).contains("\"schemaVersion\":5"))
        val encoded = DocumentCheckpointCodec.encode(infinite)
        assertTrue(encoded.contains("\"schemaVersion\":6"))
        assertTrue(DocumentCheckpointCodec.decode(encoded).pages.single().infinite)
        assertFalse(DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(plain)).pages.single().infinite)
        // A file from a newer app is refused with a message that says so.
        try {
            DocumentCheckpointCodec.decode(encoded.replace("\"schemaVersion\":6", "\"schemaVersion\":7"))
            fail("schema 7 should be refused")
        } catch (refused: IllegalArgumentException) {
            assertTrue(refused.message.orEmpty().contains("newer version"))
        }
    }

    @Test fun exportsCropToTheDrawnWork() {
        val page = page()
        val exact = assets.contentBounds(page, exact = true)
        assertEquals(PixelRect(10, 12, 1651, 1271), exact)
        val tiles = assets.contentBounds(page, exact = false)
        assertEquals("tile bounds hold the exact ones", PixelRect(0, 0, width, height), tiles)
        val shown = InfiniteCanvas.forOutput(page, exact)
        assertEquals(1641f, PageCropTransform.visibleWidth(shown), .5f)
        assertEquals(1259f, PageCropTransform.visibleHeight(shown), .5f)
        // A requested export size shrinks with the crop, as for a comic's export range.
        val sized = ExportRanges.sized(PageRasterExportOptions(width = width), page, shown)
        assertEquals(1641, sized.width)
        // A finite page, or an empty one, is exported whole.
        assertEquals(page.copy(infinite = false), InfiniteCanvas.forOutput(page.copy(infinite = false), exact))
        assertEquals(page, InfiniteCanvas.forOutput(page, null))
    }

    @Test fun oneUndoTakesBackTheWorkAndTheRoomItMade() {
        val journal = EngineTransactionJournal()
        val log = mutableListOf<String>()
        fun step(name: String, step: HistoryStep) = EngineTransaction({ log += "undo $name" }, { log += "redo $name" }, {}, step)
        journal.record(step("first", HistoryStep.STROKE))
        journal.record(step("stroke", HistoryStep.STROKE))
        journal.record(step("growth", HistoryStep.GROWTH))
        assertTrue(journal.undoStep())
        assertEquals(listOf("undo growth", "undo stroke"), log)
        log.clear()
        assertTrue(journal.redoStep())
        assertEquals(listOf("redo stroke", "redo growth"), log)

        // Room made before any work, to fill the window, is not a step of its own to undo.
        val fresh = EngineTransactionJournal()
        fresh.record(step("window", HistoryStep.GROWTH)); fresh.record(step("line", HistoryStep.STROKE))
        log.clear()
        assertTrue(fresh.undoStep()); assertEquals(false, fresh.undoStep())
        assertEquals(listOf("undo line"), log)
        assertTrue(fresh.canRedo)

        // The growth itself is one exact page edit: undo restores the page as it was.
        val before = page()
        grow(before, InfiniteCanvas.Growth(1, 1, 0, 0)).use { prepared ->
            assertEquals(before, prepared.edit.before)
            assertEquals(before.width + 128f, prepared.edit.after.width)
        }
    }

    @Test fun growingKeepsEveryPixelWhereItWasOnScreen() {
        val state = ViewportState(1.7f, 40f, -25f, 30f, mirrored = true)
        val oldBox = 900f; val newBox = 1000f
        val grownWidth = width + 384f; val grownHeight = height + 896f
        val kept = InfiniteCanvas.keepOnScreen(state, width.toFloat(), height.toFloat(), oldBox, grownWidth, grownHeight, newBox, 256f, 384f)
        fun onScreen(view: ViewportState, x: Float, y: Float, pageWidth: Float, pageHeight: Float, box: Float): Pair<Float, Float> {
            val boxHeight = box * pageHeight / pageWidth
            val (vx, vy) = app.inkloom.document.ViewportTransform.pageToView(x * box / pageWidth, y * box / pageWidth, box, boxHeight, view)
            // The box sits centred in the window: compare from the window centre.
            return vx - box / 2f to vy - boxHeight / 2f
        }
        listOf(0f to 0f, 1200f to 300f, 1664f to 1280f).forEach { (x, y) ->
            val (bx, by) = onScreen(state, x, y, width.toFloat(), height.toFloat(), oldBox)
            val (ax, ay) = onScreen(kept, x + 256f, y + 384f, grownWidth, grownHeight, newBox)
            assertEquals(bx, ax, .05f); assertEquals(by, ay, .05f)
        }
    }

    @Test fun anInfiniteCanvasStartsWideEnoughForWholeTiles() {
        assertEquals(1600 to 1200, InfiniteCanvas.startSize(800, 600))
        assertEquals(2000 to 1000, InfiniteCanvas.startSize(2000, 1000))
        assertTrue(InfiniteCanvas.canBecomeInfinite(InkPage(width = 1600f, height = 900f)))
        assertFalse(InfiniteCanvas.canBecomeInfinite(InkPage(width = 1200f, height = 900f)))
        assertFalse(InfiniteCanvas.canBecomeInfinite(InkPage(width = 1600f, height = 900f, pixelArt = true)))
        assertNotNull(InfiniteCanvas.tileBounds(listOf(app.inkloom.engine.v5.surface.PixelTileKey(2, 1)), 128, 1600, 1200))
    }

    @Test fun textAndOtherObjectsCountAsWorkAndPreviewsShowOnlyTheDrawing() {
        val bare = page()
        // A text box near the right edge: x and y are fractions of the page, the size page pixels.
        val note = PageElement.Text(x = 1400f / width, y = 600f / height, width = 300f, height = 100f, text = "note")
        val withText = bare.copy(elements = listOf(note))
        val objects = requireNotNull(InfiniteCanvas.elementBounds(withText))
        assertEquals(1400, objects.left); assertEquals(1700, objects.right)
        // The work's bounds take the object in, kept on the page.
        val content = requireNotNull(assets.contentBounds(withText, exact = true))
        assertEquals(width, content.right)
        assertTrue(InfiniteCanvas.plan(width, height, content) is InfiniteCanvas.Plan.Grow)
        // A turned object reaches as far as its corners.
        val turned = requireNotNull(InfiniteCanvas.elementBounds(withText.copy(elements = listOf(note.copy(rotationDegrees = 45f)))))
        assertTrue(turned.top < objects.top && turned.left < objects.left)
        // A preview of an infinite page shows the drawing; any other page shows whole.
        val dot = PixelTileSurface(width, height).apply { beginWrite("dot").run { setPixel(800, 640, red); commit().close() } }
        val small = bare.copy(layers = listOf(bare.layers.single().copy(rasterTileSurface = assets.saveRasterTileSurface(dot))))
        val area = requireNotNull(assets.previewArea(small))
        assertTrue(area.width <= 256 && area.height <= 256)
        assertEquals(null, assets.previewArea(small.copy(infinite = false)))
        val preview = assets.renderPreviewBitmap(small, 64)
        assertEquals(64, preview.width)
        assertTrue(kotlin.math.abs(64 * area.height / area.width - preview.height) <= 1)
    }

    @Test fun theEdgeShowsOnlyWhenThePageCannotCoverTheWindow() {
        // Inside the page, or past an edge the page can still grow to: no edge.
        assertFalse(InfiniteCanvas.showsEdge(width, height, PixelRect(100, 100, 1500, 1100)))
        assertFalse(InfiniteCanvas.showsEdge(width, height, PixelRect(-400, -300, 1500, 1100)))
        assertFalse(InfiniteCanvas.showsEdge(width, height, null))
        // Zoomed so far out that covering the window would pass the limits: the edge shows.
        assertTrue(InfiniteCanvas.showsEdge(width, height, PixelRect(-6000, -4000, 8000, 6000)))
        assertTrue(InfiniteCanvas.showsEdge(8192, 7168, PixelRect(-10, 0, 8000, 7000)))
        // Bounds are clipped to the page, and nothing is left of what lies off it.
        assertEquals(PixelRect(0, 0, 50, 60), InfiniteCanvas.clipped(PixelRect(-20, -30, 50, 60), width, height))
        assertEquals(null, InfiniteCanvas.clipped(PixelRect(-200, 10, -100, 60), width, height))
    }

    @Test fun selectAllOnAnInfinitePageTakesTheDrawingArea() {
        val area = PixelRect(300, 200, 900, 700)
        val mask = requireNotNull(app.inkloom.engine.v5.selection.SparseAlphaMask.rectangle(width.toFloat(), height.toFloat(), area))
        val snapshot = mask.surface.snapshot()
        assertEquals(255, snapshot.alphaAt(300, 200)); assertEquals(255, snapshot.alphaAt(899, 699))
        assertEquals(0, snapshot.alphaAt(299, 200)); assertEquals(0, snapshot.alphaAt(900, 699)); assertEquals(0, snapshot.alphaAt(500, 700))
        assertEquals(null, app.inkloom.engine.v5.selection.SparseAlphaMask.rectangle(width.toFloat(), height.toFloat(), PixelRect(10, 10, 10, 40)))
    }

    @Test fun aPanRightAfterAGrowthKeepsTheGrowthsMove() {
        // The canvas as a finger pan reads it, and the view the page's growth moves it to.
        val view = app.inkloom.ui.InkCanvasView(RuntimeEnvironment.getApplication()).apply { layout(0, 0, 800, 600) }
        val before = ViewportState(1.4f, 120f, -80f, 0f)
        view.adoptViewport(before)
        val grown = InfiniteCanvas.keepOnScreen(before, width.toFloat(), height.toFloat(), 700f,
            (width + 1024).toFloat(), height.toFloat(), 900f, 1024f, 0f)
        view.adoptViewport(grown)
        // A pan in the same frame, before the composition hands the view in, starts from the grown view.
        val panned = ViewportTransform.panByScreen(view.viewportState(), 30f, 0f, geometry = null)
        assertEquals(grown.scale, panned.scale, 1e-4f)
        assertEquals(grown.panX + 30f, panned.panX, 1e-3f)
        assertEquals(grown.panY, panned.panY, 1e-3f)
    }

    @Test
    fun aGrowthIsUndoneAfterTheSearchIndexCaughtUpWithIt() {
        val small = InkPage(id = "p", width = 2480f, height = 3508f, infinite = true)
        val grown = small.copy(width = 4096f, height = 4096f)
        val edit = PageGeometryEdit(small, grown)
        // The handwriting index fills itself in after the page changed: undo still takes the page back.
        val indexed = grown.copy(handwritingIndexFingerprint = "abc", imageOcrFingerprint = "def")
        assertEquals(small, edit.apply(indexed, undo = true))
        assertEquals(grown, edit.apply(small.copy(handwritingIndexFingerprint = "x"), undo = false))
        // Anything else that changed since still stops it.
        assertEquals(null, edit.apply(indexed.copy(title = "Other"), undo = true))
    }

    @Test
    fun aGrowthIsUndoneAndRedoneAfterMoreStrokesWereDrawnAndUndone() {
        fun ref(name: String, width: Int, height: Int, revision: Long) = RasterTileSurfaceRef(name, "s", width, height, 128, revision)
        fun page(width: Float, ref: RasterTileSurfaceRef) = InkPage(id = "p", width = width, height = 2560f, infinite = true,
            layers = listOf(InkLayer(id = "ink", name = "Layer 1", rasterTileSurface = ref)))
        val small = page(2560f, ref("small", 2560, 2560, 4)); val grown = page(3584f, ref("grown", 3584, 2560, 1))
        val edit = PageGeometryEdit(small, grown).copy(replay = true)
        // A stroke drawn after the growth and undone again leaves the same pixels under another reference.
        val later = page(3584f, ref("later", 3584, 2560, 3)).copy(title = "Renamed")
        assertEquals(small.copy(title = "Renamed"), edit.apply(later, undo = true))
        // The stroke before the growth, undone and redone, is saved anew too.
        val again = page(2560f, ref("again", 2560, 2560, 6))
        assertEquals(grown, edit.apply(again, undo = false))
        // A page of another size is not the one the edit left.
        assertEquals(null, edit.apply(small, undo = true))
        assertEquals(setOf("ink"), edit.replacedRasterLayers())
    }

    @Test
    fun aLayerThatWasEmptyWhenThePageGrewIsEmptyAgainOnTheSmallerPage() {
        val small = InkPage(id = "p", width = 2048f, height = 2048f, layers = listOf(InkLayer(id = "ink", name = "Layer 1")))
        val edit = PageGeometryEdit(small, small.copy(width = 3584f, height = 2560f)).copy(replay = true)
        // Drawn on after the growth, then undone: its blank surface still has the grown page's size.
        val now = edit.after.copy(layers = edit.after.layers.map { it.copy(rasterTileSurface = RasterTileSurfaceRef("blank", "s", 3584, 2560, 128, 7)) })
        assertEquals(small, edit.apply(now, undo = true))
    }

    @Test
    fun anUndonePageEditKeepsWhatWasDrawnOnLayersItNeverTouched() {
        fun ref(name: String) = RasterTileSurfaceRef(name, "s", 1600, 1600, 128, 1)
        val ink = InkLayer(id = "ink", name = "Layer 1", rasterTileSurface = ref("a"))
        val before = InkPage(id = "p", width = 1600f, height = 1600f, layers = listOf(ink))
        val edit = PageGeometryEdit(before, before.copy(layers = listOf(ink, InkLayer(id = "tone", name = "Tone")))).copy(replay = true)
        val now = edit.after.copy(layers = edit.after.layers.map { if (it.id == "ink") it.copy(rasterTileSurface = ref("b"), visible = false) else it })
        assertEquals(before.copy(layers = listOf(ink.copy(rasterTileSurface = ref("b"), visible = false))), edit.apply(now, undo = true))
        assertEquals(setOf("tone"), edit.replacedRasterLayers())
    }
}
