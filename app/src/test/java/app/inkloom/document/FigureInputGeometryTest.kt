package app.inkloom.document

import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class FigureInputGeometryTest {
    @Test
    fun startFromCenterGrowsTheBoxBothWaysFromWhereThePenWentDown() {
        val box = FigureInputGeometry.box(100f, 100f, 150f, 120f, FigureOptions(startFromCenter = true))
        assertArrayEquals(floatArrayOf(50f, 80f, 150f, 120f), box, 0.001f)
    }

    @Test
    fun aspectRatioIsKeptOnThePageWhenPointsArePageFractions() {
        // A 2:1 ratio on a 2000 × 1000 page, dragged in page fractions.
        val box = FigureInputGeometry.box(0f, 0f, .5f, .1f, FigureOptions(aspect = FigureAspect.RATIO, aspectWidth = 2f, aspectHeight = 1f),
            1f / 2000f, 1f / 1000f)
        val widthPx = (box[2] - box[0]) * 2000f
        val heightPx = (box[3] - box[1]) * 1000f
        assertEquals(2f, widthPx / heightPx, 0.001f)
    }

    @Test
    fun aspectSizeDrawsThatManyPagePixelsAtAnyZoom() {
        // View pixels at 50 %: two page pixels to one view pixel.
        val box = FigureInputGeometry.box(10f, 10f, 12f, 11f, FigureOptions(aspect = FigureAspect.SIZE, aspectWidth = 300f, aspectHeight = 100f), .5f, .5f)
        assertEquals(150f, box[2] - box[0], 0.001f)
        assertEquals(50f, box[3] - box[1], 0.001f)
    }

    @Test
    fun snapAngleTurnsTheLineToTheNearestStepAndKeepsItsLength() {
        val options = FigureOptions(lineSnap = true, lineSnapDegrees = 45f)
        val (x, y) = FigureInputGeometry.lineEnd(0f, 0f, 100f, 80f, options)
        assertEquals(45.0, Math.toDegrees(atan2(y, x).toDouble()), 0.01)
        assertEquals(hypot(100f, 80f), hypot(x, y), 0.01f)
        // Off: the pen is where it is.
        assertEquals(100f to 80f, FigureInputGeometry.lineEnd(0f, 0f, 100f, 80f, FigureOptions()))
    }

    @Test
    fun quadraticBezierRunsFromAnchorToAnchorAndLeavesAnUnusedControlOut() {
        val points = floatArrayOf(0f, 0f, 50f, 100f, 100f, 0f, 150f, 50f)
        val line = FigureInputGeometry.joined(points, PolylineCurve.QUADRATIC, closed = false)
        assertEquals(0f, line[0], 0f); assertEquals(0f, line[1], 0f)
        assertEquals(100f, line[line.size - 2], 0.001f); assertEquals(0f, line[line.size - 1], 0.001f)
        // The control pulls the curve up to half its height.
        assertEquals(50f, (0 until line.size / 2).maxOf { line[it * 2 + 1] }, 0.5f)
    }

    @Test
    fun cubicBezierByClickTakesTwoControlsPerSegment() {
        val points = floatArrayOf(0f, 0f, 0f, 100f, 100f, 100f, 100f, 0f)
        val line = FigureInputGeometry.joined(points, PolylineCurve.CUBIC, closed = false)
        assertEquals(100f, line[line.size - 2], 0.001f)
        assertEquals(75f, (0 until line.size / 2).maxOf { line[it * 2 + 1] }, 0.5f)
    }

    @Test
    fun tapsAddAndDeletePointsButLeaveTheEndsAlone() {
        val points = floatArrayOf(0f, 0f, 50f, 0f, 100f, 0f, 100f, 100f)
        val deleted = FigureInputGeometry.addOrDelete(points, 51f, 1f, 4f)
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f), deleted, 0f)
        val added = FigureInputGeometry.addOrDelete(points, 100f, 40f, 4f)
        assertArrayEquals(floatArrayOf(0f, 0f, 50f, 0f, 100f, 0f, 100f, 40f, 100f, 100f), added, 0f)
        assertNull(FigureInputGeometry.addOrDelete(points, 0f, 1f, 4f))
        assertNull(FigureInputGeometry.addOrDelete(points, 100f, 99f, 4f))
    }
}
