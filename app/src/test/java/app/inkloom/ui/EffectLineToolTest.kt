package app.inkloom.ui

import androidx.compose.ui.geometry.Offset
import app.inkloom.document.EffectLineShapes
import app.inkloom.document.EffectLines
import app.inkloom.document.InkPage
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.EffectLineBase
import app.inkloom.settings.EffectLineTool
import app.inkloom.settings.EffectLineValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The Comic tool's effect line sub tools drawing with CSP's settings. */
class EffectLineToolTest {
    private val page = InkPage(width = 1000f, height = 800f)

    private fun draw(tool: EffectLineTool, gesture: EffectLineGesture, change: (EffectLineValues) -> EffectLineValues = { it }) =
        EffectLineToolDraw.lines(tool, change(EffectLineValues.defaults(tool)), gesture, page, 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 7)

    @Test
    fun rainStopsAtItsMaximumNumberOfLinesAndFallsStraightDown() {
        // A reference line far longer than 200 gaps of 20 px.
        val lines = draw(EffectLineTool.RAIN, EffectLineGesture.Line(0f, .5f, 1f, .5f)) { it.copy(gapDisarrayOn = false, maxLines = 30, sizeDisarrayOn = false) }
        val segments = EffectLines.segments(lines, 1000, 800)
        val starts = segments.map { it.x0 }.distinctBy { (it * 10).toInt() }
        assertTrue(starts.size <= 30)
        segments.forEach { assertEquals(it.x0, it.x1, .01f) }
    }

    @Test
    fun scatteredFocusLinesStartOnTheEllipseEveryTwoDegreesAndReachThePageEdge() {
        val lines = draw(EffectLineTool.SCATTERED_FOCUS, EffectLineGesture.Ellipse(.5f, .5f, .1f, .1f)) {
            it.copy(gapDisarrayOn = false, groupOn = false, startGapOn = false)
        }
        val segments = EffectLines.segments(lines, 1000, 800)
        // Each line is split where its starting taper ends; count the pieces that touch the ellipse.
        val inner = segments.filter { abs(hypot(it.x0 - 500f, it.y0 - 400f) - EffectLines.ellipseRadius(100f, 80f, kotlin.math.atan2(it.y0 - 400f, it.x0 - 500f))) < 1f }
        assertEquals(180, inner.size)
        // Starting 100 %: the lines are pointed at the ellipse and full width at the page edge.
        inner.forEach { assertEquals(0f, it.startWidth, 0f) }
        val ends = segments.map { maxOf(abs(it.x1 - 500f) / 500f, abs(it.y1 - 400f) / 400f) }
        assertTrue(ends.count { it >= .99f } >= 170)
    }

    @Test
    fun unevenReferencePositionFillsTheSpikesOfTheCenter() {
        val lines = draw(EffectLineTool.SEA_URCHIN_FLASH, EffectLineGesture.Ellipse(.5f, .5f, .1f, .125f)) { it.copy(jagNumber = 4, jagLength = 100f) }
        val fill = EffectLines.fillMask(lines, 1000, 800)!!
        fun filled(x: Int, y: Int) = fill[y * 1000 + x] != 0.toByte()
        assertTrue(filled(500, 400))
        // Four spikes rise 100 px out of the 100 px circle, peaking half way between the quarter points.
        val r = Math.toRadians(45.0)
        assertTrue(filled((500 + 180 * kotlin.math.cos(r)).toInt(), (400 + 180 * kotlin.math.sin(r)).toInt()))
        assertTrue(!filled(500 + 150, 400))
    }

    @Test
    fun eachSubToolsSettingsAreKeptApartAndSurviveSaving() {
        val prefs = CanvasPreferences().let { p ->
            p.copy(effectLines = p.effectLines.copy(tool = EffectLineTool.GLOOM).with(EffectLineTool.GLOOM, EffectLineValues.defaults(EffectLineTool.GLOOM).copy(length = 321f)))
        }
        val back = CanvasPreferences.decode(prefs.encode()).effectLines
        assertEquals(EffectLineTool.GLOOM, back.tool)
        assertEquals(321f, back.values(EffectLineTool.GLOOM).length, 0f)
        assertEquals(EffectLineValues.defaults(EffectLineTool.RAIN), back.values(EffectLineTool.RAIN))
        assertEquals(90f, back.values(EffectLineTool.RAIN).angle, 0f)
    }

    @Test
    fun drawingOnAFocusLinesLayerKeepsItsSettingsAndTakesTheNewReference() {
        val existing = draw(EffectLineTool.DENSE_FOCUS, EffectLineGesture.Ellipse(.3f, .3f, .1f, .1f)) { it.copy(brushSize = 42f) }
        val made = draw(EffectLineTool.DARK_FOCUS_CURVED, EffectLineGesture.Curve(listOf(.6f, .6f, .8f, .6f, .7f, .8f)))
        val redrawn = EffectLineToolDraw.redrawn(existing, made)
        assertEquals(42f, redrawn.thickness, 0f)
        assertEquals(listOf(.6f, .6f, .8f, .6f, .7f, .8f), redrawn.shape?.points)
    }

    @Test
    fun theObjectToolMovesTheReferenceLineAndBendsOneLineByItsOwnControlPoint() {
        val speed = draw(EffectLineTool.SCATTERED_SPEED, EffectLineGesture.Line(.2f, .2f, .2f, .8f)) { it.copy(makeCurve = true, angle = 0f) }
        val moved = EffectLineHandles.dragged(speed, EffectLineHandle.Move, Offset(200f, 400f), Offset(300f, 400f), 1000f, 800f)
        assertEquals(.3f, moved.shape!!.points!![0], 1e-4f)
        val bends = EffectLineHandles.handles(speed, 1000f, 800f).filter { it.first is EffectLineHandle.Bend }
        assertEquals(EffectLineShapes.axes(speed, speed.shape!!, 1000f, 800f).size, bends.size)
        val (handle, at) = bends[bends.size / 2]
        val bent = EffectLineHandles.dragged(speed, handle, at, at + Offset(0f, 50f), 1000f, 800f)
        val line = (handle as EffectLineHandle.Bend).line
        // Only the dragged line bows, by the 50 px its control point moved; the others stay straight.
        val axes = EffectLineShapes.axes(bent, bent.shape!!, 1000f, 800f)
        val resolved = EffectLineShapes.bends(axes, bent.shape!!, around = false)
        axes.forEach { axis ->
            assertEquals(if (axis.index == line) 50f else 0f, EffectLineShapes.bow(axis, bent.shape!!, resolved), .5f)
        }
        // A wider gap renumbers the lines; the bend stays on the line at the same place.
        val wider = bent.copy(shape = bent.shape!!.copy(gapDistance = bent.shape!!.gapDistance * 2f))
        val widerAxes = EffectLineShapes.axes(wider, wider.shape!!, 1000f, 800f)
        val widerBends = EffectLineShapes.bends(widerAxes, wider.shape!!, around = false)
        val bowed = widerAxes.filter { EffectLineShapes.bow(it, wider.shape!!, widerBends) > 1f }
        val place = axes.first { it.index == line }.place
        assertEquals(1, bowed.size)
        assertEquals(place, bowed.single().place, 3f * wider.shape!!.gapDistance / 480f)
        val shown = EffectLineHandles.handles(bent, 1000f, 800f).first { it.first == handle }.second
        assertEquals(at.y + 50f, shown.y, .5f)
        // The layer's pixels, which the canvas and every export (PNG, PSD, .clip) show, bow there too.
        fun inkNear(lines: app.inkloom.document.LayerGenerator.EffectLines, x: Float, y: Float): Int {
            val pixels = app.inkloom.document.GeneratedLayerRenderer.render(lines, 1000, 800, 300f,
                app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
            return (-2..2).maxOf { dy -> (-2..2).maxOf { dx -> pixels.pixelAt(x.toInt() + dx, y.toInt() + dy) ushr 24 } }
        }
        assertTrue(inkNear(bent, shown.x, shown.y) > 0)
        assertEquals(0, inkNear(speed, shown.x, shown.y))
    }

    @Test
    fun speedLinesWithASplineReferenceSpreadAlongTheCurveThroughTheTappedPoints() {
        val lines = draw(EffectLineTool.SCATTERED_SPEED, EffectLineGesture.Spline(listOf(.2f, .2f, .5f, .5f, .2f, .8f))) {
            it.copy(angle = 0f, extend = false, base = EffectLineBase.START, startGapOn = false, curve = app.inkloom.settings.EffectLineCurve.SPLINE)
        }
        val reference = EffectLineShapes.referenceLine(lines, lines.shape!!, 1000f, 800f)
        assertTrue(reference.size > 3)
        assertTrue(reference.minOf { hypot(it.first - 500f, it.second - 400f) } < 1f)
        // The lines start on the curve: near its middle they start well right of the straight line between the ends.
        assertTrue(EffectLineShapes.axes(lines, lines.shape!!, 1000f, 800f).any { it.x0 > 450f })
    }

    @Test
    fun choosingASubToolForALinesLayerKeepsWhereItIsAndItsColour() {
        val placed = draw(EffectLineTool.SCATTERED_FOCUS, EffectLineGesture.Ellipse(.3f, .7f, .1f, .1f)).copy(colorArgb = 0xFF336699)
        val dense = EffectLineBuild.restyled(placed, EffectLineValues.defaults(EffectLineTool.DENSE_FOCUS))
        assertEquals(.3f to .7f, dense.centerX to dense.centerY)
        assertEquals(0xFF336699, dense.colorArgb)
        assertEquals(36, dense.unevenCount)
    }

    @Test
    fun objectToolRowsKeepABezierSpeedLineCurved() {
        val speed = EffectLineTool.entries.first { it.kind == app.inkloom.document.EffectLineKind.SPEED }
        val drawn = EffectLineToolDraw.lines(speed, EffectLineValues.defaults(speed).copy(curve = app.inkloom.settings.EffectLineCurve.CUBIC),
            EffectLineGesture.Spline(listOf(.1f, .5f, .3f, .2f, .6f, .8f, .9f, .5f)), InkPage(), 0, 0, 1)
        assertEquals(3, drawn.shape!!.bezierOrder)
        val restyled = EffectLineBuild.restyled(drawn, EffectLineValues.defaults(speed).copy(brushSize = 9f))
        assertEquals(3, restyled.shape!!.bezierOrder)
    }

    @Test
    fun antiAliasingNoneWeakMediumAndStrongDrawDifferentEdgesAndReadBack() {
        val focus = EffectLineTool.entries.first { it.kind == app.inkloom.document.EffectLineKind.FOCUS }
        val drawn = (0..3).map { level -> draw(focus, EffectLineGesture.Ellipse(.5f, .5f, .2f, .2f)) { it.copy(antiAlias = level, brushSize = 6f) } }
        val edges = drawn.map { lines -> EffectLines.coverage(lines, 300, 240).sumOf { it.toInt() and 255 } }
        assertEquals(4, edges.toSet().size)
        drawn.forEachIndexed { level, lines -> assertEquals(level, EffectLineBuild.values(lines, EffectLineValues.defaults(focus)).antiAlias) }
    }
}
