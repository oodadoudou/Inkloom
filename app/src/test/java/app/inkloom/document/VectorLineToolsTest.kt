package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.line
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import app.inkloom.document.VectorEditFixtures.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import app.inkloom.settings.PolylineCurve
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The line layer's Curve, Polyline, Pressure, Change width and Change colour, as the reference app has them. */
class VectorLineToolsTest {
    private fun content(vararg strokes: VectorStroke) = VectorLayerContent(strokes.toList())
    private fun controls(stroke: VectorStroke) = VectorLineShape.controlPoints(stroke, frame).map { px(stroke, it) to py(stroke, it) }

    /** A stroke drawn along [outline] (pixel pairs) at even 2 px steps, as the figure's samples are. */
    private fun drawnAlong(outline: FloatArray): VectorStroke {
        val xy = ArrayList<Float>()
        for (i in 0 until outline.size / 2 - 1) {
            val ax = outline[i * 2]; val ay = outline[i * 2 + 1]; val bx = outline[i * 2 + 2]; val by = outline[i * 2 + 3]
            val n = maxOf(1, (hypot(bx - ax, by - ay) / 2f).toInt())
            for (s in 0 until n) { xy += ax + (bx - ax) * s / n; xy += ay + (by - ay) * s / n }
        }
        xy += outline[outline.size - 2]; xy += outline[outline.size - 1]
        return line(*xy.toFloatArray())
    }

    private fun assertControlsAt(expected: FloatArray, stroke: VectorStroke) {
        val found = controls(stroke)
        assertEquals("one control point per placed point: $found", expected.size / 2, found.size)
        for (i in found.indices) {
            val (x, y) = found[i]
            assertTrue("control point $i at ($x, $y) is the placed (${expected[i * 2]}, ${expected[i * 2 + 1]})",
                hypot(x - expected[i * 2], y - expected[i * 2 + 1]) < 2.5f)
        }
    }

    @Test fun aPolylineKeepsItsPlacedPointsAsCorners() {
        val placed = floatArrayOf(20f, 80f, 70f, 20f, 120f, 80f, 170f, 20f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.STRAIGHT, false)
        val stroke = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = true)
        assertControlsAt(placed, stroke)
        val inner = VectorLineShape.controlPoints(stroke, frame).drop(1).dropLast(1)
        assertTrue("each inner point of a polyline is a corner", inner.all { VectorControlPoints.isCorner(stroke, frame, it) })
    }

    @Test fun aCurveKeepsItsPlacedPointsAsSmoothPoints() {
        val placed = floatArrayOf(20f, 80f, 60f, 30f, 110f, 70f, 170f, 25f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.SPLINE, false)
        val stroke = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = false)
        assertControlsAt(placed, stroke)
        val inner = VectorLineShape.controlPoints(stroke, frame).drop(1).dropLast(1)
        assertFalse("a curve's points are smooth", inner.any { VectorControlPoints.isCorner(stroke, frame, it) })
    }

    @Test fun movingAPlacedPointReshapesOnlyTheSpansBesideIt() {
        val placed = floatArrayOf(20f, 50f, 60f, 50f, 100f, 50f, 140f, 50f, 180f, 50f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.STRAIGHT, false)
        val polyline = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = true)
        val other = dense(20f, 90f, 180f, 90f)
        val before = content(polyline, other)
        val moved = VectorLineShape.moveControlPoint(before, frame, path(100f, 50f, 100f, 20f), 6f)
        assertSame("the line not touched is the same object, so only the edited line is drawn again", other, moved.strokes[1])
        val edited = moved.strokes[0]
        val points = (0 until edited.pointCount).map { px(edited, it) to py(edited, it) }
        assertTrue("the moved point is where the pen let go", points.any { (x, y) -> abs(x - 100f) < 1f && abs(y - 20f) < 1f })
        assertTrue("the spans outside its neighbours stay put", points.filter { (x, _) -> x <= 60f || x >= 140f }.all { (_, y) -> abs(y - 50f) < .01f })
    }

    @Test fun pressureDraggedRightThickensTheControlPointAndLeavesTheRestOfTheLine() {
        val placed = floatArrayOf(20f, 50f, 60f, 50f, 100f, 50f, 140f, 50f, 180f, 50f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.STRAIGHT, false)
        val stroke = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = true)
        val at = (0 until stroke.pointCount).minBy { abs(px(stroke, it) - 100f) }
        val before = width(stroke, at)
        val thicker = VectorLineTools.pressure(content(stroke), frame, path(100f, 50f, 200f, 50f), 6f).strokes.single()
        val atAfter = (0 until thicker.pointCount).minBy { abs(px(thicker, it) - 100f) }
        assertEquals("100 px right is 150%", before * 1.5f, width(thicker, atAfter), before * .02f)
        val outside = (0 until thicker.pointCount).filter { px(thicker, it) <= 60f || px(thicker, it) >= 140f }
        assertTrue("outside the neighbouring control points the width stays", outside.all { abs(width(thicker, it) - before) < before * .02f })
        assertEquals("the control points stay", controls(stroke).size, controls(thicker).size)
    }

    @Test fun pressureCanReachZeroWithoutFatteningAnExistingTaper() {
        val stroke = dense(20f, 50f, 180f, 50f).let {
            it.copy(controls = listOf(.25f, .5f, .75f), points = it.points.toMutableList().apply { set(2, 0f) })
        }
        val edited = VectorLineTools.pressure(content(stroke), frame, path(100f, 50f, -100f, 50f), 5f).strokes.single()
        assertEquals(0f, width(edited, 16), .001f)
        assertEquals(0f, width(edited, 0), .001f)
        assertEquals(width(stroke, 24), width(edited, 24), .001f)
    }

    @Test fun touchingWithoutChangingPressureDoesNotInsertAPoint() {
        val lines = content(dense(20f, 50f, 180f, 50f))
        assertSame(lines, VectorLineTools.pressure(lines, frame, path(100f, 50f, 100f, 65f), 6f))
    }

    @Test fun pressureRunsFromNothingToTwice() {
        assertEquals(2f, VectorLineTools.pressureRatio(10_000f), 0f)
        assertEquals(0f, VectorLineTools.pressureRatio(-10_000f), 0f)
        assertEquals(.5f, VectorLineTools.pressureRatio(-100f), 1e-6f)
    }

    @Test fun pressureOnALineBetweenPointsAddsAControlPointThere() {
        val straight = dense(20f, 50f, 180f, 50f)
        assertEquals(2, controls(straight).size)
        val edited = VectorLineTools.pressure(content(straight), frame, path(100f, 50f, 60f, 50f), 6f).strokes.single()
        assertEquals("a point is added where the pen began", 3, controls(edited).size)
        val at = (0 until edited.pointCount).minBy { abs(px(edited, it) - 100f) }
        val end = width(edited, 0)
        assertTrue("dragged left, the line is thinner there than at its ends", width(edited, at) < end * .9f)
    }

    @Test fun changeWidthAndColourRetouchOnlyTheLinesThePenPasses() {
        val top = dense(20f, 20f, 180f, 20f, diameter = 2f)
        val bottom = dense(20f, 80f, 180f, 80f, diameter = 2f)
        val lines = content(top, bottom)
        val wider = VectorLineTools.changeWidth(lines, frame, path(100f, 10f, 100f, 30f), 4f, diameter = 12f)
        assertEquals("12 px is 6 page units at 2 px per unit", 6f, wider.strokes[0].diameter, 1e-5f)
        assertEquals("the pressure profile stays", top.points, wider.strokes[0].points)
        assertSame(bottom, wider.strokes[1])
        val red = 0xFFFF0000.toInt()
        val recoloured = VectorLineTools.changeColor(lines, frame, path(100f, 70f, 100f, 90f), 4f, red)
        assertSame(top, recoloured.strokes[0])
        assertEquals(red, recoloured.strokes[1].colorArgb)
        assertNotSame(bottom, recoloured.strokes[1])
        assertSame("a line already that colour is left as it is", recoloured, VectorLineTools.changeColor(recoloured, frame, path(100f, 70f, 100f, 90f), 4f, red))
    }

    @Test fun theNewToolsRunThroughCorrectLine() {
        val stroke = dense(20f, 50f, 180f, 50f)
        val gesture = VectorCorrectionGesture(path(100f, 45f, 100f, 55f), brushRadius = 3f, reach = 4f, amount = .5f,
            penDiameter = 10f, penMinimumScale = 1f, penColorArgb = 0xFF00FF00.toInt())
        assertEquals(0xFF00FF00.toInt(), VectorCorrection.apply(content(stroke), frame, CorrectLineMode.CHANGE_COLOR, gesture).strokes.single().colorArgb)
        assertEquals(5f, VectorCorrection.apply(content(stroke), frame, CorrectLineMode.CHANGE_WIDTH, gesture).strokes.single().diameter, 1e-5f)
    }

    @Test fun placedControlPointsSaveAndReopenUnchangedAndOlderLinesStillOpen() {
        val placed = floatArrayOf(20f, 80f, 70f, 20f, 120f, 80f, 170f, 20f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.STRAIGHT, false)
        val stroke = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = true)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val saved = json.encodeToString(VectorLayerContent.serializer(), content(stroke))
        assertEquals(content(stroke), json.decodeFromString(VectorLayerContent.serializer(), saved))
        // A line saved before control points were kept opens with them derived from its shape.
        val older = """{"strokes":[{"id":"a","points":[0.1,0.5,1.0,0.9,0.5,1.0],"colorArgb":-16777216,"diameter":2.0}]}"""
        val opened = json.decodeFromString(VectorLayerContent.serializer(), older).strokes.single()
        assertEquals(null, opened.controls)
        assertEquals(2, controls(opened).size)
    }

    @Test fun erasingTheMiddleOfAPolylineLeavesEachPieceItsOwnCorners() {
        val placed = floatArrayOf(20f, 80f, 60f, 20f, 100f, 80f, 140f, 20f, 180f, 80f)
        val outline = FigureInputGeometry.joined(placed, PolylineCurve.STRAIGHT, false)
        val stroke = VectorLineTools.withAnchors(drawnAlong(outline), outline, placed, corners = true)
        val pieces = VectorGeometry.erase(content(stroke), listOf(100f, 60f, 100f, 100f), 6f, VectorEraseMode.TOUCHED_AREA, frame).strokes
        assertEquals("the middle point is cut out, leaving two lines", 2, pieces.size)
        pieces.forEach { piece ->
            val corners = VectorLineShape.controlPoints(piece, frame).filter { VectorControlPoints.isCorner(piece, frame, it) }
                .map { px(piece, it) to py(piece, it) }
            assertEquals("each piece keeps the one peak on its side: $corners", 1, corners.size)
            val (x, y) = corners.single()
            assertTrue("the corner is still at a peak ($x, $y)", (abs(x - 60f) < 2.5f || abs(x - 140f) < 2.5f) && abs(y - 20f) < 2.5f)
        }
    }
}
