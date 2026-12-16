package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.KeyEvent
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.FigureKind
import app.inkloom.document.VectorControlPoints
import app.inkloom.document.VectorLineShape
import app.inkloom.settings.AppSettings
import app.inkloom.document.PageCrop
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The line layer's Pressure, Change width and Change colour on the real canvas: one undo each, and redo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class LineLayerToolsCanvasTest {
    private val line = VectorStroke(id = "line", points = (0..20).flatMap { listOf(.1f + it * .04f, .5f, 1f) }, colorArgb = Color.BLACK, diameter = .01f)
    private val lines = VectorLayerContent(listOf(line))

    private fun canvas(mode: CorrectLineMode) = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, 400, 400)
        activeLayerId = "lines"
        layerOrder = listOf("lines")
        setRasterLayerSurfaces(mapOf("lines" to PixelTileSurface(400, 400)))
        setVectorLayers(mapOf("lines" to lines), PageCrop())
        inkColor = Color.RED
        correctLineMode = mode
        vectorEditOptions = vectorEditOptions.copy(allLayers = false)
        tool = EditorTool.CORRECT_LINE
    }

    private fun InkCanvasView.drag(vararg xy: Float) {
        fun stylus(action: Int, x: Float, y: Float, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, xy[0], xy[1], 10L)
        for (i in 1 until xy.size / 2 - 1) stylus(MotionEvent.ACTION_MOVE, xy[i * 2], xy[i * 2 + 1], 10L + i * 8L)
        stylus(MotionEvent.ACTION_UP, xy[xy.size - 2], xy[xy.size - 1], 10L + xy.size * 8L)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun InkCanvasView.assertUndoAndRedo(edited: VectorLayerContent) {
        undo(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("one undo brings the line back", lines, vectorContent("lines"))
        redo(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals("redo makes the same edit", edited, vectorContent("lines"))
    }

    @Test fun `change colour gives the line the drawing colour, undone and redone`() {
        val view = canvas(CorrectLineMode.CHANGE_COLOR)
        view.drag(200f, 180f, 200f, 200f, 200f, 220f)
        val edited = requireNotNull(view.vectorContent("lines"))
        assertEquals(Color.RED, edited.strokes.single().colorArgb)
        view.assertUndoAndRedo(edited)
    }

    @Test fun `change width gives the line the brush size, undone and redone`() {
        val view = canvas(CorrectLineMode.CHANGE_WIDTH)
        view.drag(200f, 180f, 200f, 200f, 200f, 220f)
        val edited = requireNotNull(view.vectorContent("lines"))
        assertNotEquals(line.diameter, edited.strokes.single().diameter)
        assertEquals("only the width changes", line.points, edited.strokes.single().points)
        view.assertUndoAndRedo(edited)
    }

    @Test fun `pressure dragged right thickens the line where it began, undone and redone`() {
        val view = canvas(CorrectLineMode.PRESSURE)
        view.drag(200f, 200f, 240f, 200f, 280f, 200f)
        val edited = requireNotNull(view.vectorContent("lines"))
        assertNotEquals(lines, edited)
        view.assertUndoAndRedo(edited)
    }

    @Test fun `a polyline placed on a line layer keeps its points as corner control points, undone and redone`() {
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            activeLayerId = "lines"
            layerOrder = listOf("lines")
            setRasterLayerSurfaces(mapOf("lines" to PixelTileSurface(400, 400)))
            val layer = app.inkloom.document.InkLayer(id = "lines", name = "Lines", vector = VectorLayerContent())
            setDocumentLayers(listOf(layer))
            setVectorLayers(mapOf("lines" to requireNotNull(layer.vector)), PageCrop())
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("pen", "Pen", family = BrushFamily.INK, renderBrushId = "pen"),
                renderSeed = 1, tip = TipSettings(size = 8f, hardness = 1f), deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings(), brushColor = Color.BLACK)
            tool = EditorTool.SHAPE
            shapeFigure = FigureKind.POLYLINE
        }
        val placed = listOf(60f to 300f, 140f to 100f, 220f to 300f, 300f to 100f)
        placed.forEach { (x, y) -> view.drag(x, y, x, y); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500)) }
        view.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        view.awaitV5StrokeWorkerIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()
        val drawn = requireNotNull(view.vectorContent("lines"))
        val stroke = drawn.strokes.single()
        // Positions are fractions of the page: the 400 px surface's pixels (the width per unit does not matter here).
        val frame = app.inkloom.document.VectorFrame(400, 400, 1f)
        val controls = VectorLineShape.controlPoints(stroke, frame)
        assertEquals("one control point per placed point", placed.size, controls.size)
        controls.forEachIndexed { i, index ->
            val x = frame.pixelX(stroke.x(index)); val y = frame.pixelY(stroke.y(index))
            assertTrue("control point $i at ($x, $y) is the placed ${placed[i]}", kotlin.math.hypot(x - placed[i].first, y - placed[i].second) < 3f)
        }
        assertTrue("the inner points are corners", controls.drop(1).dropLast(1).all { VectorControlPoints.isCorner(stroke, frame, it) })
        view.undo(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(VectorLayerContent(), view.vectorContent("lines"))
        view.redo(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(drawn, view.vectorContent("lines"))
    }
}
