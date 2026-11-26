package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FigureGeometryTest {
    private fun points(outline: FloatArray) = (0 until outline.size / 2).map { outline[it * 2] to outline[it * 2 + 1] }

    @Test fun lineAndRectangleFollowTheDrag() {
        assertEquals(listOf(1f to 2f, 30f to 40f), points(FigureGeometry.dragged(FigureKind.LINE, 1f, 2f, 30f, 40f)))
        val rect = points(FigureGeometry.dragged(FigureKind.RECTANGLE, 50f, 60f, 10f, 20f))
        assertEquals(listOf(50f to 60f, 10f to 60f, 10f to 20f, 50f to 20f, 50f to 60f), rect)
    }

    @Test fun ellipseStaysOnTheEllipseInTheBox() {
        val ring = points(FigureGeometry.dragged(FigureKind.ELLIPSE, 0f, 0f, 200f, 100f))
        assertTrue(ring.size > 24)
        assertTrue(ring.all { (x, y) -> kotlin.math.abs(((x - 100f) / 100f).let { it * it } + ((y - 50f) / 50f).let { it * it } - 1f) < 1e-3f })
        assertEquals(ring.first(), ring.last())
        assertEquals("starts at the top", 100f to 0f, ring.first().let { (x, y) -> Math.round(x).toFloat() to Math.round(y).toFloat() })
    }

    @Test fun polygonHasItsSides() {
        val hexagon = points(FigureGeometry.dragged(FigureKind.POLYGON, 0f, 0f, 100f, 100f, sides = 6))
        assertEquals(7, hexagon.size)
        val sides = hexagon.zipWithNext().map { (a, b) -> hypot(b.first - a.first, b.second - a.second) }
        assertEquals(sides.max(), sides.min(), .01f)
        assertEquals(4, points(FigureGeometry.dragged(FigureKind.POLYGON, 0f, 0f, 100f, 100f, sides = 1)).size)
    }

    @Test fun curvePassesThroughItsMiddlePoint() {
        val curve = points(FigureGeometry.curve(0f, 0f, 200f, 0f, 100f, 80f))
        assertEquals(0f to 0f, curve.first()); assertEquals(200f to 0f, curve.last())
        assertTrue(curve.any { hypot(it.first - 100f, it.second - 80f) < 1f })
        assertTrue("never beyond its middle", curve.all { it.second <= 80.001f })
    }

    @Test fun splinePassesThroughItsPointsAndPolylineIsStraight() {
        val placed = floatArrayOf(0f, 0f, 100f, 50f, 200f, 0f, 300f, 60f)
        val spline = points(FigureGeometry.through(placed, smooth = true, closed = false))
        for (i in 0 until 4) assertTrue(spline.any { hypot(it.first - placed[i * 2], it.second - placed[i * 2 + 1]) < 1e-3f })
        assertTrue(spline.size > 20)
        assertEquals(4, points(FigureGeometry.through(placed, smooth = false, closed = false)).size)
        val closed = points(FigureGeometry.through(placed, smooth = false, closed = true))
        assertEquals(5, closed.size); assertEquals(closed.first(), closed.last())
    }
}
