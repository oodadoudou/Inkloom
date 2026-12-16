package app.inkloom

import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.*
import app.inkloom.document.*
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.text
import app.inkloom.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Exercise the real Android input, renderer, history and checkpoint paths without changing user settings. */
class LineLayerDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val device = InstrumentationRegistry.getInstrumentation()
    private val layer = PixelTileSurface(400, 400)
    private lateinit var view: InkCanvasView

    private fun onMain(block: InkCanvasView.() -> Unit) {
        device.runOnMainSync { view.block() }
        view.awaitV5StrokeWorkerIdleForTest()
        device.waitForIdleSync()
    }

    private fun canvas() {
        device.runOnMainSync {
            view = InkCanvasView(device.targetContext).apply {
                layout(0, 0, 400, 400)
                pageModelWidth = 400f
                pageModelHeight = 400f
                activeLayerId = "lines"
                layerOrder = listOf("lines")
                setRasterLayerSurfaces(mapOf("lines" to layer))
                bindDocumentSelectionState(DocumentSelectionRuntime().stateFor("doc", "page", 400, 400))
            }
        }
    }

    private fun InkCanvasView.drag(x: Float, y: Float, endX: Float = x, endY: Float = y) {
        val down = SystemClock.uptimeMillis()
        val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val count = if (x == endX && y == endY) 1 else 20
        for (i in 0..count) {
            val point = MotionEvent.PointerCoords().apply {
                this.x = x + (endX - x) * i / count
                this.y = y + (endY - y) * i / count
                pressure = 1f
                size = .01f
            }
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; count -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            val event = MotionEvent.obtain(down, down + i * 8L, action, 1, arrayOf(pointer), arrayOf(point),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            try { onTouchEvent(event) } finally { event.recycle() }
        }
    }

    @Test fun placedLinesCanBeEditedUndoneAndReopened() {
        canvas()
        onMain {
            val lines = VectorLayerContent()
            setDocumentLayers(listOf(InkLayer(id = "lines", name = "Lines", vector = lines)))
            setVectorLayers(mapOf("lines" to lines), PageCrop())
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("pen", "Pen", family = BrushFamily.INK, renderBrushId = "pen"),
                renderSeed = 1, tip = TipSettings(size = 16f, hardness = 1f), deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings(), brushColor = Color.BLACK)
        }
        fun content() = requireNotNull(view.vectorContent("lines"))
        fun place(kind: FigureKind, y: Float) = onMain {
            tool = EditorTool.SHAPE
            shapeFigure = kind
            drag(50f, y)
            drag(200f, y - 70f)
            drag(350f, y)
            onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        }
        place(FigureKind.POLYLINE, 150f)
        assertEquals(1, content().strokes.single().corners?.size)
        place(FigureKind.SPLINE, 350f)
        val curve = content().strokes[1]
        assertEquals(1, curve.controls?.size)
        assertTrue(curve.corners.isNullOrEmpty())
        fun edit(mode: CorrectLineMode, x: Float, y: Float, endX: Float, endY: Float): VectorStroke {
            val before = content()
            onMain {
                tool = EditorTool.CORRECT_LINE
                correctLineMode = mode
                baseWidth = 48f
                inkColor = Color.RED
                drag(x, y, endX, endY)
            }
            val after = content()
            assertNotEquals(mode.name, before, after)
            assertEquals(curve, after.strokes[1])
            onMain { undo() }
            assertEquals(before, content())
            onMain { redo() }
            assertEquals(after, content())
            return after.strokes.first()
        }
        edit(CorrectLineMode.CONTROL_POINTS, 200f, 80f, 200f, 110f)
        val wider = edit(CorrectLineMode.CHANGE_WIDTH, 200f, 90f, 200f, 130f)
        val pressure = edit(CorrectLineMode.PRESSURE, 200f, 110f, 300f, 110f)
        assertNotEquals(wider.points, pressure.points)
        assertEquals(Color.RED, edit(CorrectLineMode.CHANGE_COLOR, 200f, 90f, 200f, 130f).colorArgb)
        assertTrue(layer.snapshot().tileCount > 0)
        val doc = InkDocument(title = "Lines", pages = listOf(InkPage(layers = listOf(InkLayer(name = "Lines", vector = content())))))
        val store = FileDocumentStore(device.targetContext.filesDir)
        try {
            store.save(doc)
            val reopened = requireNotNull(FileDocumentStore(device.targetContext.filesDir).get(doc.id))
            assertEquals(content(), reopened.pages.single().layers.single().vector)
        } finally { store.deletePermanently(doc.id) }
    }

    @Test fun editingAnOpenNotebookWritesTheLineBackToItsPage() {
        val context = device.targetContext
        val page = InkPage(layers = defaultInkLayers().map {
            if (it.id == LayerIds.INK) it.copy(vector = VectorLayerContent()) else it
        })
        val note = InkDocument(title = "Line test ${System.nanoTime()}", pages = listOf(page))
        val store = FileDocumentStore(context.filesDir)
        val settings = app.inkloom.settings.AppSettingsStore(context)
        val before = settings.load()
        settings.save(before.copy(notebookShapeOutput = ShapeOutput.BRUSH, figureKind = FigureKind.POLYLINE))
        val resume = NotebookResumeStore(context)
        val previous = resume.latest(store.list())
        try {
            store.save(note)
            resume.opened(note)
            val label = app.inkloom.settings.AppSettingsStore(context).load().language.text("Continue", "续写") + " · " + note.title
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var model: InkloomViewModel
                fun openNote() {
                    compose.waitUntil(15000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithText(label).performClick()
                    compose.waitUntil(15000) {
                        scenario.onActivity { activity ->
                            model = ViewModelProvider(activity)[InkloomViewModel::class.java]
                            fun find(v: View) {
                                if (v is InkCanvasView && v.isShown && v.width > 0) view = v
                                else if (v is ViewGroup) repeat(v.childCount) { find(v.getChildAt(it)) }
                            }
                            find(activity.window.decorView)
                        }
                        ::view.isInitialized && view.isAttachedToWindow && view.vectorContent(LayerIds.INK) != null
                    }
                    assertEquals(page.id, model.currentPage()?.id)
                    assertEquals(LayerIds.INK, view.activeLayerId)
                }
                openNote()
                compose.waitForIdle()
                var rejected: String? = null
                onMain {
                    onPaintCapabilityRejected = { rejected = it }
                    tool = EditorTool.SHAPE
                    assertNotNull("surface", activeRasterSnapshotForTest())
                    assertEquals(FigureKind.POLYLINE, shapeFigure)
                    drag(width * .15f, height * .6f)
                    drag(width * .5f, height * .3f)
                    drag(width * .85f, height * .6f)
                    assertNotNull("draft missing, rejection=$rejected, tool=$tool, size=${width}x$height", figureTool.draft)
                    assertTrue(onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
                }
                fun saved() = model.currentPage()?.layers?.firstOrNull { it.id == LayerIds.INK }?.vector?.strokes?.singleOrNull()
                assertNull("Active layer ${view.activeLayerId}, canvas lines ${view.vectorContent(LayerIds.INK)?.strokes?.size}, page lines ${saved()?.id}", rejected)
                try {
                    compose.waitUntil(6000) { saved()?.corners?.size == 1 }
                } catch (failure: Throwable) {
                    val lines = view.vectorContent(LayerIds.INK)?.strokes
                    throw AssertionError("canvas=${lines?.size}, corners=${lines?.firstOrNull()?.corners}, " +
                        "saved=${saved()?.id}, pixels=${view.activeRasterSnapshotForTest()?.tileCount}, rejection=$rejected", failure)
                }
                val original = requireNotNull(saved())
                val back = app.inkloom.settings.AppSettingsStore(context).load().language.text("Gallery", "图库")
                compose.onNodeWithContentDescription(back).performClick()
                openNote()
                assertEquals(original, view.vectorContent(LayerIds.INK)?.strokes?.single())
                onMain {
                    tool = EditorTool.CORRECT_LINE
                    correctLineMode = CorrectLineMode.CHANGE_COLOR
                    inkColor = Color.MAGENTA
                    drag(width * .5f, height * .25f, width * .5f, height * .35f)
                }
                compose.waitUntil(15000) { saved()?.colorArgb == Color.MAGENTA }
                compose.onNodeWithContentDescription(back).performClick()
                openNote()
                val restored = requireNotNull(view.vectorContent(LayerIds.INK)).strokes.single()
                assertEquals(original.copy(colorArgb = Color.MAGENTA), restored)
            }
        } finally {
            store.deletePermanently(note.id)
            previous?.let(resume::opened)
            settings.save(before)
        }
    }

    @Test fun selectionPenEraserAndTransformCancel() {
        canvas()
        layer.beginWrite("paint").use { write ->
            for (y in 180..220) for (x in 100..300) write.setPixel(x, y, Color.BLUE)
            write.commit().close()
        }
        val settings = AppSettings(selectionBrushSize = 40f)
        onMain {
            tool = EditorTool.SELECT
            selectionShape = SelectionShape.BRUSH
            selectionBrushSize = 40f
            selectionPenProgram = compiledBrushProgramV5Cache.resolvePreset(SelectionPenBrush.preset(settings))
            selectionMode = SelectionMode.REPLACE
            drag(100f, 200f, 300f, 200f)
            flushPendingMaskPublications()
        }
        fun alpha() = view.selectionMaskSurfaceSnapshot()?.alphaAt(200, 200) ?: 0
        assertEquals(255, alpha())
        onMain {
            selectionMode = SelectionMode.SUBTRACT
            drag(200f, 120f, 200f, 280f)
            flushPendingMaskPublications()
        }
        assertEquals(0, alpha())
        onMain { undo() }
        assertEquals(255, alpha())
        fun pixels() = layer.snapshot().copyPremultipliedPixels(PixelRect(0, 0, 400, 400))
        val before = pixels()
        onMain {
            assertTrue(enterFreeTransform())
            rotateSelectionTransform90(clockwise = true)
            assertFalse(before.contentEquals(pixels()))
            assertTrue(finishSelectionTransform(apply = false))
        }
        assertArrayEquals(before, pixels())
    }
}
