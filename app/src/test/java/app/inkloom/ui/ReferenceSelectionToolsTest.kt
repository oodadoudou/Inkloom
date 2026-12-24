package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.document.InkLayer
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.RegionSampling
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The selection pen and eraser, the magic wand and the bucket as the reference app has them: brush
 * strokes of selection, the three sampling modes, the enclosed transparent area running under its
 * lines, and the layers used as the selection source.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReferenceSelectionToolsTest {
    private val page = 400

    private fun surface(draw: (Int, Int) -> Int?): PixelTileSurface = PixelTileSurface(page, page).also { surface ->
        surface.beginWrite("art").use { write ->
            for (y in 0 until page) for (x in 0 until page) draw(x, y)?.let { write.setPixel(x, y, it) }
            write.commit().close()
        }
    }

    /** A view showing the page at its own size, so view points are page pixels. */
    private fun view(layers: Map<String, PixelTileSurface>, active: String = layers.keys.first()) =
        InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, page, page)
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = active
            setRasterLayerSurfaces(layers)
            bindDocumentSelectionState(DocumentSelectionRuntime().stateFor("doc", "page", page, page))
        }

    private fun stroke(target: InkCanvasView, vararg xy: Int) {
        val last = xy.size / 2 - 1
        for (i in 0..maxOf(last, 1)) {
            val point = minOf(i, last)
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = xy[2 * point].toFloat(); y = xy[2 * point + 1].toFloat(); pressure = 1f; size = .01f }
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; maxOf(last, 1) -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            MotionEvent.obtain(10L, 10L + i * 16L, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { target.onTouchEvent(it) } finally { it.recycle() } }
        }
        shadowOf(Looper.getMainLooper()).idle()
        target.flushPendingPublications()
        shadowOf(Looper.getMainLooper()).idle()
        target.finishPendingFill()
    }

    /** A straight stroke from (x0, y0) to (x1, y1) through points 5 px apart. */
    private fun line(x0: Int, y0: Int, x1: Int, y1: Int): IntArray {
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0)) / 5
        return IntArray(2 * (steps + 1)) { i -> val s = i / 2; if (i % 2 == 0) x0 + (x1 - x0) * s / steps else y0 + (y1 - y0) * s / steps }
    }

    private fun InkCanvasView.alpha(x: Int, y: Int) = selectionMaskSurfaceSnapshot()?.alphaAt(x, y) ?: 0

    @Test fun draggingInsideAMarqueeMovesWhatIsSelected() {
        val art = surface { x, y -> if (x in 100..140 && y in 100..140) Color.RED else null }
        val view = view(mapOf("ink" to art))
        view.tool = EditorTool.SELECT
        view.selectionShape = SelectionShape.RECTANGLE
        stroke(view, *line(80, 80, 200, 200))
        assertEquals(255, view.alpha(120, 120))
        stroke(view, *line(120, 120, 220, 220))
        assertTrue("the drag opens the move instead of a new marquee", view.finishSelectionTransform(apply = true))
        shadowOf(Looper.getMainLooper()).idle(); view.flushPendingPublications(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the picture went with the pen", Color.RED, art.snapshot().pixelAt(220, 220))
        assertEquals(0, art.snapshot().pixelAt(102, 102))
    }

    private fun selectionPen(view: InkCanvasView, settings: AppSettings) = view.apply {
        tool = EditorTool.SELECT
        selectionShape = SelectionShape.BRUSH
        selectionBrushSize = settings.selectionBrushSize
        selectionPenProgram = compiledBrushProgramV5Cache.resolvePreset(SelectionPenBrush.preset(settings))
    }

    @Test fun theSelectionPenPaintsSelectionTheEraserTakesItAwayAndUndoReturnsEach() {
        val canvas = selectionPen(view(mapOf("ink" to PixelTileSurface(page, page))), AppSettings(selectionBrushSize = 40f))
        canvas.selectionMode = SelectionMode.REPLACE
        stroke(canvas, *line(100, 200, 300, 200))
        assertEquals("on the stroke", 255, canvas.alpha(200, 200))
        assertEquals("inside the 40 px brush", 255, canvas.alpha(200, 217))
        assertEquals("past the brush", 0, canvas.alpha(200, 224))
        assertEquals("beyond the stroke's end", 0, canvas.alpha(330, 200))
        val edge = (214..226).map { canvas.alpha(200, it) }
        assertTrue("the hardest edge is a pixel or two of anti-aliasing: $edge", edge.count { it in 1..254 } in 1..3)
        // The selection eraser: the same brush taking selection away.
        canvas.selectionMode = SelectionMode.SUBTRACT
        stroke(canvas, *line(200, 120, 200, 280))
        assertEquals("erased across the stroke", 0, canvas.alpha(200, 200))
        assertEquals("kept beside the eraser", 255, canvas.alpha(150, 200))
        canvas.undo()
        assertEquals("undo returns the erased selection", 255, canvas.alpha(200, 200))
        canvas.undo()
        assertEquals("undo takes the pen's stroke away", 0, canvas.alpha(200, 200))
        assertEquals(0, canvas.alpha(150, 200))
    }

    @Test fun theSoftestSelectionPenSelectsPartlyTowardsItsEdge() {
        val canvas = selectionPen(view(mapOf("ink" to PixelTileSurface(page, page))), AppSettings(selectionBrushSize = 60f, selectionPenHardness = 0))
        stroke(canvas, *line(100, 200, 300, 200))
        val profile = (200..235).map { canvas.alpha(200, it) }
        assertTrue("the centre is selected: $profile", profile.first() > 200)
        assertTrue("the edge is partly selected: $profile", profile.count { it in 20..235 } >= 8)
        assertEquals("nothing past the brush", 0, canvas.alpha(200, 235))
    }

    @Test fun theMagicWandTakesTheColourDifferenceOnAGradient() {
        // Grey rising one step a pixel from the left: x is the grey level.
        val gradient = surface { x, _ -> x.coerceAtMost(255).let { Color.rgb(it, it, it) } }
        for (tolerance in listOf(10, 40, 120)) {
            val canvas = view(mapOf("ink" to gradient)).apply {
                tool = EditorTool.SELECT
                selectionShape = SelectionShape.MAGIC_WAND
                selectionEnclosedTransparent = false
                selectionContiguous = true
                referenceTarget = ReferenceTarget.ACTIVE_LAYER
                selectionThreshold = (tolerance + .5f) / 255f
            }
            stroke(canvas, 10, 200)
            assertEquals("the touched grey at ±$tolerance", 255, canvas.alpha(10, 200))
            assertEquals("within ±$tolerance", 255, canvas.alpha(10 + tolerance - 2, 200))
            assertEquals("past ±$tolerance", 0, canvas.alpha(10 + tolerance + 3, 200))
            assertEquals("darker within ±$tolerance", 255, canvas.alpha(1, 200))
        }
    }

    /** A box of 12 px lines, outside 100..311, inside 112..299. */
    private fun box(x: Int, y: Int) = x in 100..311 && y in 100..311 && !(x in 112..299 && y in 112..299)

    private fun bucket(layers: Map<String, PixelTileSurface>, active: String, configure: InkCanvasView.() -> Unit): MaskTileSurfaceSnapshot =
        requireNotNull(bucketOrNull(layers, active, configure)) { "the bucket filled nothing" }

    private fun bucketOrNull(layers: Map<String, PixelTileSurface>, active: String, configure: InkCanvasView.() -> Unit): MaskTileSurfaceSnapshot? {
        var committed: MaskTileSurfaceSnapshot? = null
        val canvas = view(layers, active).apply {
            tool = EditorTool.FILL
            fillEnclosedTransparent = true
            fillAntiAlias = true
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
            configure()
        }
        stroke(canvas, 200, 200)
        return committed
    }

    @Test fun theEnclosedAreaRunsUnderItsLinesAndGrowsBy0_2And5Pixels() {
        val lines = surface { x, y -> if (box(x, y)) Color.BLACK else null }
        for (growth in listOf(0, 2, 5)) {
            val mask = bucket(mapOf("ink" to lines), "ink") { fillAreaScalingPixels = growth.toFloat() }
            val edge = 112 - 4 - growth
            assertEquals("inside, +$growth", 255, mask.alphaAt(200, 200))
            assertTrue("under the line to its edge, +$growth: ${mask.alphaAt(edge + 1, 200)}", mask.alphaAt(edge + 1, 200) > 200)
            assertEquals("no further under the line, +$growth", 0, mask.alphaAt(edge - 2, 200))
            assertEquals("never past the line, +$growth", 0, mask.alphaAt(50, 200))
        }
    }

    @Test fun theEnclosedAreaIsAntiAliasedAlongARoundLine() {
        // A ring 8 px wide with anti-aliased edges, around (200, 200).
        val ring = surface { x, y ->
            val d = kotlin.math.hypot(x - 200.0, y - 200.0)
            val cover = (minOf(d - 92.0, 108.0 - d) + .5).coerceIn(0.0, 1.0)
            if (cover > 0) Color.argb((cover * 255).toInt(), 0, 0, 0) else null
        }
        val mask = bucket(mapOf("ink" to ring), "ink") { fillEnclosedTransparent = false; fillSensitivity = .1f }
        val rim = (0 until 360 step 3).map { a ->
            val r = Math.toRadians(a.toDouble())
            (85..95).map { d -> mask.alphaAt((200 + d * kotlin.math.cos(r)).toInt(), (200 + d * kotlin.math.sin(r)).toInt()) }
        }.flatten()
        assertTrue("the fill's rim has partly covered pixels", rim.any { it in 1..254 })
        assertEquals("inside", 255, mask.alphaAt(200, 200))
        assertEquals("outside the ring", 0, mask.alphaAt(20, 20))
    }

    @Test fun theBucketSamplesTheLayersUsedAsTheSelectionSource() {
        val lines = surface { x, y -> if (box(x, y)) Color.BLACK else null }
        // A bar across the inside of the box on a layer that is not a selection source.
        val other = surface { x, y -> if (y in 190..210 && x in 150..250) Color.RED else null }
        val layers = mapOf("ink" to PixelTileSurface(page, page), "lines" to lines, "other" to other)
        fun configured(target: ReferenceTarget): InkCanvasView.() -> Unit = {
            setDocumentLayers(listOf(InkLayer(id = "ink", name = "ink"), InkLayer(id = "lines", name = "lines", reference = true),
                InkLayer(id = "other", name = "other")))
            referenceTarget = target
        }
        val sources = bucket(layers, "ink", configured(ReferenceTarget.REFERENCE_LAYERS))
        assertEquals("the bar on a layer that is not a source is filled over", 255, sources.alphaAt(200, 200))
        assertEquals("the source layer's box holds the fill", 0, sources.alphaAt(50, 50))
        val current = bucket(layers, "ink", configured(ReferenceTarget.ACTIVE_LAYER))
        assertEquals("the empty current layer fills everywhere", 255, current.alphaAt(50, 50))
        // In the merged image the tap lands on the opaque bar: no transparent area to fill.
        assertEquals("the merged image is opaque under the tap", null, bucketOrNull(layers, "ink", configured(ReferenceTarget.ALL_VISIBLE)))
    }

    private fun <T> withPreferences(preferences: app.inkloom.settings.CanvasPreferences, run: () -> T): T {
        val before = ActiveCanvasPreferences.value
        ActiveCanvasPreferences.value = preferences
        return try { run() } finally { ActiveCanvasPreferences.value = before }
    }

    @Test fun ignoringFilledAreasTheBucketGoesOnThroughItsOwnColour() {
        // An earlier fill in the drawing colour, soft at its edge, lies across the page.
        fun bar(color: Int) = surface { x, _ -> when (x) { in 291..309 -> color; 290, 310 -> (color ushr 1 and 0x7f7f7f) or (0x7f shl 24); else -> null } }
        fun beyond(ignore: Boolean, layers: Map<String, PixelTileSurface>): Int = withPreferences(app.inkloom.settings.CanvasPreferences(
            fill = app.inkloom.settings.FillExtras(ignoreFilled = ignore))) {
            bucket(layers, "ink") { inkColor = Color.BLUE; referenceTarget = ReferenceTarget.ALL_VISIBLE }.alphaAt(370, 200)
        }
        assertEquals("otherwise it is an edge", 0, beyond(false, mapOf("ink" to bar(Color.BLUE))))
        assertEquals("it is no edge", 255, beyond(true, mapOf("ink" to bar(Color.BLUE))))
        assertEquals("another colour stays an edge", 0, beyond(true, mapOf("ink" to bar(Color.RED))))
        assertEquals("so does the same colour on another layer", 0, beyond(true, mapOf("ink" to PixelTileSurface(page, page), "lines" to bar(Color.BLUE))))
    }

    @Test fun whatIsSelectedBoundsTheWandUnlessItIsIgnored() {
        fun beyond(ignore: Boolean): Int = withPreferences(app.inkloom.settings.CanvasPreferences(
            autoSelect = app.inkloom.settings.AutoSelectExtras(ignoreSelected = ignore))) {
            // Lines along the top and the bottom, so nothing passes round the ends of the strip.
            val view = view(mapOf("ink" to surface { _, y -> if (y < 20 || y >= 380) Color.BLACK else null }))
            view.tool = EditorTool.SELECT
            view.selectionShape = SelectionShape.RECTANGLE
            stroke(view, *line(190, 5, 210, 395))
            assertEquals(255, view.alpha(200, 200))
            view.selectionShape = SelectionShape.MAGIC_WAND
            view.selectionEnclosedTransparent = true
            stroke(view, 300, 200)
            assertEquals("the touched side", 255, view.alpha(300, 200))
            assertEquals("what was selected stays so", 255, view.alpha(200, 200))
            view.alpha(100, 200)
        }
        assertEquals("the selected strip is an edge", 0, beyond(ignore = false))
        assertEquals("ignored, it is none", 255, beyond(ignore = true))
    }

    @Test fun theWandAndBucketRowsFollowTheReferenceOrder() {
        val language = app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
        fun labels(state: RegionSamplingState) = regionSamplingSettings(state, RegionSamplingIds("t", "g", "p"), language,
            {}, {}, {}, {}, {}, {}).map { it.label }
        val enclosed = labels(RegionSamplingState(RegionSampling.ENCLOSED_TRANSPARENT, 0, 0f, 0f, ReferenceTarget.ACTIVE_LAYER, true))
        assertEquals(listOf("选区取样模式", "透明容差范围", "防止溢出范围", "取样来源", "消除锯齿"), enclosed)
        val all = labels(RegionSamplingState(RegionSampling.ALL_COLORS, 0, 0f, 0f, ReferenceTarget.ACTIVE_LAYER, true))
        assertEquals(listOf("选区取样模式", "色差范围", "取样来源", "消除锯齿"), all)
        assertEquals(listOf(ReferenceTarget.ACTIVE_LAYER, ReferenceTarget.REFERENCE_LAYERS, ReferenceTarget.ALL_VISIBLE), SamplingSources.take(3))
    }

    private fun selectionRows(shape: app.inkloom.settings.SelectionShape, extras: app.inkloom.settings.AutoSelectExtras = app.inkloom.settings.AutoSelectExtras(),
                              mixed: Boolean = false) = toolSettings(app.inkloom.model.EditorTool.SELECT, ToolSettingsInput(app.inkloom.settings.AppSettings(
        language = app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE, selectionShape = shape, lassoMultipleInput = mixed,
        canvasPreferences = app.inkloom.settings.CanvasPreferences().copy(autoSelect = extras).encode()), {})).filter { it.always }.map { it.label }

    @Test fun theWandShowsItsOptionsWithoutOpeningMore() {
        val rows = selectionRows(app.inkloom.settings.SelectionShape.MAGIC_WAND)
        assertTrue(rows.containsAll(listOf("选区取样模式", "透明容差范围", "取样来源", "膨胀宽度")))
    }

    @Test fun eachTapOfTheWandAddsOrTakesAway() {
        assertEquals(listOf(SelectionMode.ADD, SelectionMode.SUBTRACT), selectionModes(SelectionShape.MAGIC_WAND))
        assertEquals(SelectionMode.ADD, shownSelectionMode(SelectionShape.MAGIC_WAND, SelectionMode.REPLACE))
        assertEquals(SelectionMode.SUBTRACT, shownSelectionMode(SelectionShape.MAGIC_WAND, SelectionMode.SUBTRACT))
        assertEquals(SelectionMode.REPLACE, shownSelectionMode(SelectionShape.RECTANGLE, SelectionMode.REPLACE))
    }

    @Test fun theLassoShowsItsSamplingOnlyWhenItSelectsEnclosedAreas() {
        val plain = selectionRows(app.inkloom.settings.SelectionShape.FREEFORM)
        assertTrue(plain.containsAll(listOf("消除锯齿", "选择闭合区域")))
        assertFalse("选区取样模式" in plain)
        assertFalse("one stroke closes by itself", "确定 · 取消" in plain)
        assertTrue("选区取样模式" in selectionRows(app.inkloom.settings.SelectionShape.FREEFORM, app.inkloom.settings.AutoSelectExtras(lassoEnclosed = true)))
        assertTrue("确定 · 取消" in selectionRows(app.inkloom.settings.SelectionShape.POLYLINE))
        assertTrue("确定 · 取消" in selectionRows(app.inkloom.settings.SelectionShape.FREEFORM, mixed = true))
    }

    @Test fun theLassosChoicesAreKeptAcrossARestart() {
        val extras = app.inkloom.settings.AutoSelectExtras(fewerMisses = true, ignoreSelected = true, lassoAntiAlias = false, lassoEnclosed = true,
            lassoSampling = RegionSampling.DRAWN, lassoTransparencyTolerance = 40, lassoColorTolerance = .2f, lassoGapPixels = 6f, lassoExpandPixels = 3f,
            lassoFewerMisses = true, lassoIgnoreSelected = true)
        val stored = app.inkloom.settings.CanvasPreferences().copy(autoSelect = extras).encode()
        assertEquals(extras, app.inkloom.settings.CanvasPreferences.decode(stored).autoSelect)
    }

    @Test fun aSecondTapAtTheSamePlaceClosesTheMixedLasso() {
        val taps = DoubleTap()
        taps.down(10f, 10f, 0); assertFalse(taps.up(11f, 10f, 60, 5f))
        taps.down(12f, 11f, 200); assertTrue(taps.up(12f, 11f, 260, 5f))
        taps.down(12f, 11f, 400); assertFalse("a third tap starts over", taps.up(12f, 11f, 450, 5f))
        taps.down(60f, 11f, 500); assertFalse("elsewhere", taps.up(60f, 11f, 550, 5f))
        taps.down(60f, 11f, 600); assertFalse("a stroke is no tap", taps.up(90f, 40f, 700, 5f))
        taps.down(60f, 11f, 3000); assertFalse("too late", taps.up(60f, 11f, 3050, 5f))
    }
}
