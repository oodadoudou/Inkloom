package app.inkloom.engine.v5.runtime

import app.inkloom.engine.v5.input.InputTool
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class StrokeRegularizerTest {
    private fun sample(x: Float, y: Float, index: Int) = RawDocumentSample(x, y, index * 10_000_000L,
        index * 10_000_000L, .2f + index / 100f, .3f, .4f, InputTool.STYLUS)

    @Test fun jitteredLineBecomesStraightAndRetainsSensorValues() {
        val raw = List(31) { i -> sample(100f + i * 10f, 200f + if (i in 1..29) sin(i.toFloat()) * 3f else 0f, i) }
        val fit = requireNotNull(StrokeRegularizer.fit(raw))
        assertEquals(StrokeRegularizer.Kind.LINE, fit.kind)
        assertTrue(fit.samples.all { abs(it.y - 200f) < .001f })
        assertEquals(raw.first().x, fit.samples.first().x)
        assertEquals(raw.last().x, fit.samples.last().x)
        assertTrue(fit.samples.all { it.tiltRadians == .3f && it.orientationRadians == .4f })
        assertTrue(fit.samples.map { it.pressure }.distinct().size > 10)
        assertTrue(fit.samples.zipWithNext().all { it.first.eventTimeNanos <= it.second.eventTimeNanos })
    }

    @Test fun curvedStrokeRemainsACurveInsteadOfBeingStraightened() {
        val raw = List(51) { i -> val t = i / 50f; sample(100f + t * 300f, 200f - 300f * t * (1f - t), i) }
        val fit = requireNotNull(StrokeRegularizer.fit(raw))
        assertEquals(StrokeRegularizer.Kind.CURVE, fit.kind)
        assertTrue(fit.samples.minOf { it.y } < 140f)
        assertEquals(raw.first().y, fit.samples.first().y, .001f)
        assertEquals(raw.last().y, fit.samples.last().y, .001f)
        val adjusted = StrokeRegularizer.moveEndpoint(fit.samples, 100f, 500f)
        assertEquals(100f, adjusted.last().x, .001f)
        assertEquals(500f, adjusted.last().y, .001f)
        assertEquals(fit.samples.first(), adjusted.first())
    }

    @Test fun smallMarksAndScribblesAreNotReplaced() {
        assertNull(StrokeRegularizer.fit(List(10) { sample(it.toFloat(), 10f, it) }))
        assertNull(StrokeRegularizer.fit(List(101) { i -> sample(100f + 120f * sin(i * .3f), 150f + 90f * cos(i * .5f), i) }))
    }

    private fun wobble(i: Int) = sin(i * 1.7f) * 2.5f

    @Test fun heldLoopsBecomeCirclesAndEllipses() {
        val circle = List(121) { i -> val a = i / 120f * 2f * PI.toFloat() * 1.02f; sample(300f + (100f + wobble(i)) * cos(a), 300f + (100f + wobble(i)) * sin(a), i) }
        val fit = requireNotNull(StrokeRegularizer.fit(circle))
        assertEquals(StrokeRegularizer.Kind.CIRCLE, fit.kind)
        val shape = fit.shape as HeldShape.Ellipse
        assertEquals(300f, shape.cx, 3f); assertEquals(300f, shape.cy, 3f); assertEquals(100f, shape.a, 4f)
        assertTrue("every sample is on the circle", fit.samples.all { abs(hypot(it.x - shape.cx, it.y - shape.cy) - shape.a) < .01f })
        assertEquals("the loop closes", fit.samples.first().x, fit.samples.last().x, .01f)

        val ellipse = List(121) { i -> val a = i / 120f * 2f * PI.toFloat(); sample(300f + 160f * cos(a) + wobble(i), 300f + 70f * sin(a), i) }
        val oval = requireNotNull(StrokeRegularizer.fit(ellipse))
        assertEquals(StrokeRegularizer.Kind.ELLIPSE, oval.kind)
        val e = oval.shape as HeldShape.Ellipse
        assertEquals(160f, maxOf(e.a, e.b), 8f); assertEquals(70f, minOf(e.a, e.b), 6f)
        assertEquals("starts where the pen started", 460f, oval.samples.first().x, 6f)
    }

    @Test fun heldArcsStayCircular() {
        val arc = List(61) { i -> val a = PI.toFloat() * (1f + i / 60f * .8f); sample(400f + (150f + wobble(i)) * cos(a), 400f + (150f + wobble(i)) * sin(a), i) }
        val fit = requireNotNull(StrokeRegularizer.fit(arc))
        assertEquals(StrokeRegularizer.Kind.ARC, fit.kind)
        val shape = fit.shape as HeldShape.Arc
        assertEquals(150f, shape.radius, 4f)
        assertEquals(arc.first().x, fit.samples.first().x, 3f); assertEquals(arc.last().y, fit.samples.last().y, 4f)
    }

    @Test fun shapesAreReshapedByTheirHandles() {
        val arc = requireNotNull(HeldShape.Arc.through(0f to 100f, 100f to 0f, 200f to 100f))
        assertEquals(100f, arc.radius, .01f)
        val raised = arc.withHandle(1, 100f, 50f) as HeldShape.Arc
        assertEquals("the arc still passes the moved middle", 50f, raised.point(.5f).second, .1f)
        assertEquals(0f, raised.point(0f).first, .1f); assertEquals(200f, raised.point(1f).first, .1f)

        val circle = HeldShape.Ellipse(0f, 0f, 50f, 50f, 0f, 0f, 1f, circle = true)
        assertEquals(80f, (circle.withHandle(1, 0f, 80f) as HeldShape.Ellipse).b, .01f)
        val ellipse = HeldShape.Ellipse(0f, 0f, 100f, 40f, 0f, 0f, 1f, circle = false)
        val turned = ellipse.withHandle(1, 0f, 120f) as HeldShape.Ellipse
        assertEquals(120f, turned.a, .01f); assertEquals(PI.toFloat() / 2f, turned.rotation, .001f)
        assertEquals(40f, turned.b, .01f)
        val curve = HeldShape.Quadratic(0f, 0f, 50f, 100f, 100f, 0f)
        assertEquals(30f, curve.withHandle(1, 50f, 30f).point(.5f).second, .01f)
        val samples = curve.samples(List(10) { sample(it * 10f, 0f, it) })
        assertEquals(100f, samples.last().x, .01f)
    }

    /** A hand-drawn path through [corners], with a little wobble, [step] pixels per sample. */
    private fun traced(vararg corners: Pair<Float, Float>, step: Float = 4f): List<RawDocumentSample> {
        val out = ArrayList<RawDocumentSample>()
        for (k in 0 until corners.size - 1) {
            val (ax, ay) = corners[k]; val (bx, by) = corners[k + 1]
            val n = maxOf(2, (hypot(bx - ax, by - ay) / step).toInt())
            val nx = -(by - ay) / hypot(bx - ax, by - ay); val ny = (bx - ax) / hypot(bx - ax, by - ay)
            for (i in (if (k == 0) 0 else 1)..n) {
                val t = i.toFloat() / n; val w = if (i == 0 || i == n) 0f else sin(out.size * 1.3f) * 1.2f
                out += sample(ax + (bx - ax) * t + nx * w, ay + (by - ay) * t + ny * w, out.size)
            }
        }
        return out
    }

    @Test fun heldZigzagBecomesAPolyline() {
        val fit = requireNotNull(StrokeRegularizer.fit(traced(100f to 300f, 200f to 100f, 300f to 300f, 400f to 100f)))
        assertEquals(StrokeRegularizer.Kind.POLYLINE, fit.kind)
        val shape = fit.shape as HeldPolyline
        assertFalse(shape.closed)
        assertEquals(4, shape.points.size)
        assertEquals(200f, shape.points[1].first, 3f); assertEquals(100f, shape.points[1].second, 3f)
        assertTrue("the corner is painted exactly", fit.samples.any { hypot(it.x - shape.points[1].first, it.y - shape.points[1].second) < .01f })
        assertEquals(100f, fit.samples.first().x, .5f); assertEquals(400f, fit.samples.last().x, .5f)
    }

    @Test fun heldVeeOfTwoSegmentsBecomesAPolyline() {
        val fit = requireNotNull(StrokeRegularizer.fit(traced(100f to 100f, 160f to 300f, 220f to 100f)))
        assertEquals(StrokeRegularizer.Kind.POLYLINE, fit.kind)
        assertEquals(3, (fit.shape as HeldPolyline).points.size)
    }

    @Test fun heldTriangleCloses() {
        val fit = requireNotNull(StrokeRegularizer.fit(traced(100f to 400f, 200f to 150f, 460f to 400f, 100f to 400f)))
        assertEquals(StrokeRegularizer.Kind.TRIANGLE, fit.kind)
        val shape = fit.shape as HeldPolyline
        assertTrue(shape.closed); assertEquals(3, shape.points.size)
        assertEquals(200f, shape.points[1].first, 3f); assertEquals(150f, shape.points[1].second, 3f)
        assertEquals("the loop closes", fit.samples.first().x, fit.samples.last().x, .01f)
    }

    @Test fun nearlyEquilateralTriangleBecomesEquilateral() {
        val h = 200f * sqrt(3f) / 2f
        val fit = requireNotNull(StrokeRegularizer.fit(traced(200f to 400f, 300f to 400f - h * 1.05f, 400f to 400f, 200f to 400f)))
        assertEquals(StrokeRegularizer.Kind.TRIANGLE, fit.kind)
        val p = (fit.shape as HeldPolyline).points
        val sides = (0 until 3).map { hypot(p[(it + 1) % 3].first - p[it].first, p[(it + 1) % 3].second - p[it].second) }
        assertEquals(sides.max(), sides.min(), .01f)
    }

    @Test fun heldRectangleBecomesLevelRectangle() {
        val fit = requireNotNull(StrokeRegularizer.fit(traced(100f to 100f, 402f to 103f, 400f to 300f, 98f to 298f, 100f to 100f)))
        assertEquals(StrokeRegularizer.Kind.RECTANGLE, fit.kind)
        val p = (fit.shape as HeldPolyline).points
        assertEquals(4, p.size)
        assertEquals("level top", p[0].second, p[1].second, .01f)
        assertEquals("upright side", p[1].first, p[2].first, .01f)
        assertEquals(300f, hypot(p[1].first - p[0].first, p[1].second - p[0].second), 5f)
        assertEquals(200f, hypot(p[2].first - p[1].first, p[2].second - p[1].second), 5f)
        assertEquals("starts at the first corner drawn", 100f, p[0].first, 3f)
    }

    @Test fun heldRotatedRectangleKeepsItsAngle() {
        val a = PI.toFloat() / 6f; val c = cos(a); val s = sin(a)
        fun r(u: Float, v: Float) = 300f + u * c - v * s to 300f + u * s + v * c
        val fit = requireNotNull(StrokeRegularizer.fit(traced(r(-150f, -60f), r(150f, -60f), r(150f, 60f), r(-150f, 60f), r(-150f, -60f))))
        assertEquals(StrokeRegularizer.Kind.RECTANGLE, fit.kind)
        val p = (fit.shape as HeldPolyline).points
        val angle = atan2(p[1].second - p[0].second, p[1].first - p[0].first)
        assertEquals(a, angle, .03f)
        val dot = (p[1].first - p[0].first) * (p[2].first - p[1].first) + (p[1].second - p[0].second) * (p[2].second - p[1].second)
        assertEquals("right angles", 0f, dot, 1f)
    }

    @Test fun heldSquareBecomesSquare() {
        val fit = requireNotNull(StrokeRegularizer.fit(traced(100f to 100f, 300f to 100f, 300f to 290f, 100f to 290f, 100f to 100f)))
        assertEquals(StrokeRegularizer.Kind.RECTANGLE, fit.kind)
        val p = (fit.shape as HeldPolyline).points
        assertEquals(hypot(p[1].first - p[0].first, p[1].second - p[0].second), hypot(p[2].first - p[1].first, p[2].second - p[1].second), .01f)
    }

    @Test fun rectangleCornerHandleKeepsItARectangle() {
        val rect = HeldPolyline(listOf(0f to 0f, 100f to 0f, 100f to 50f, 0f to 50f), closed = true, kind = StrokeRegularizer.Kind.RECTANGLE)
        val moved = rect.withHandle(2, 150f, 80f) as HeldPolyline
        assertEquals(listOf(0f to 0f, 150f to 0f, 150f to 80f, 0f to 80f), moved.points)
        val polyline = HeldPolyline(listOf(0f to 0f, 50f to 50f, 100f to 0f), closed = false)
        assertEquals(50f to 20f, (polyline.withHandle(1, 50f, 20f) as HeldPolyline).points[1])
    }
}
