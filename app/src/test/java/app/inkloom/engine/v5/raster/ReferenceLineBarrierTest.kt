package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Line art: a black ring 7 px wide (radius 30 to 37) around the centre of a 128 px page. */
class ReferenceLineBarrierTest {
    private val size = 128
    private val centre = 64f
    private fun distance(x: Int, y: Int) = hypot(x + .5f - centre, y + .5f - centre)
    private fun ringInk(x: Int, y: Int): Int {
        val d = distance(x, y)
        // Dark at the middle of the line (radius 33.5), lighter towards its edges, as an inked line.
        return if (d < 30f || d > 37f) 0 else (255 - (kotlin.math.abs(d - 33.5f) * 40f).toInt()).coerceIn(60, 255)
    }
    private val barrier = ReferenceLineBarrier(size, size, ByteArray(size * size) { ringInk(it % size, it / size).toByte() })

    @Test fun `a dab near the line paints only its centre's side`() {
        // A 24 px tap whose centre is 4 px inside the ring would reach 8 px past the line.
        val layer = paint(ReferenceLineBarrier.Options(), listOf(90f to 64f))
        for (y in 0 until size) for (x in 0 until size) {
            if (distance(x, y) >= 30f) assertEquals("paint at $x,$y beyond the line", 0, layer.pixelAt(x, y) ushr 24)
        }
        assertNotEquals(0, layer.pixelAt(88, 64) ushr 24)
    }

    @Test fun `a stroke that crosses the line paints both sides and never the line`() {
        val layer = paint(ReferenceLineBarrier.Options(), listOf(64f to 64f, 124f to 64f, 124f to 124f, 4f to 124f))
        for (y in 0 until size) for (x in 0 until size) {
            if (ringInk(x, y) > 0) assertEquals("paint on the line at $x,$y", 0, layer.pixelAt(x, y) ushr 24)
        }
        assertNotEquals("inside", 0, layer.pixelAt(80, 64) ushr 24)
        assertNotEquals("outside, where the centre went", 0, layer.pixelAt(124, 100) ushr 24)
    }

    @Test fun `area scaling moves the edge under the line and back out of it`() {
        fun reach(options: ReferenceLineBarrier.Options): Int {
            val area = requireNotNull(barrier.area(64, 64, options))
            return (64 until size).last { area.alphaAt(it, 64) != 0 } + 1 - 64
        }
        val plain = reach(ReferenceLineBarrier.Options())
        assertEquals(30, plain)
        assertEquals(plain + 3, reach(ReferenceLineBarrier.Options(areaScalingPixels = 3)))
        assertEquals(plain + 3, reach(ReferenceLineBarrier.Options(areaScalingPixels = 3, scaling = ReferenceLineBarrier.Scaling.RECTANGLE)))
        assertEquals(plain - 4, reach(ReferenceLineBarrier.Options(areaScalingPixels = -4)))
        // To darkest pixel climbs to the middle of the line and no further, however far it may grow.
        assertEquals(34, reach(ReferenceLineBarrier.Options(areaScalingPixels = 20, scaling = ReferenceLineBarrier.Scaling.DARKEST)))
    }

    @Test fun `color margin decides how faint a line still stops the brush`() {
        val faint = ReferenceLineBarrier(size, size, ByteArray(size * size) { if (it % size == 90) 40 else 0 })
        val strict = requireNotNull(faint.area(10, 10, ReferenceLineBarrier.Options(colorMargin = .1f)))
        val loose = requireNotNull(faint.area(10, 10, ReferenceLineBarrier.Options(colorMargin = .2f)))
        assertEquals(0, strict.alphaAt(100, 10))
        assertNotEquals(0, loose.alphaAt(100, 10))
    }

    @Test fun `a second stroke in the same area reuses the first flood`() {
        val first = barrier.area(64, 64, ReferenceLineBarrier.Options())
        val second = barrier.area(50, 70, ReferenceLineBarrier.Options())
        assertTrue(first === second)
    }

    /** A 24 px round brush through [points], each pixel decided by its dab's centre as on the canvas. */
    private fun paint(options: ReferenceLineBarrier.Options, points: List<Pair<Float, Float>>): PixelTileSurface {
        val layer = PixelTileSurface(size, size, 64)
        val session = DryInkPaintOp(layer, DryInkDefinition(24f, 0xff3050a0.toInt(), minimumPressureScale = 1f), clip = barrier.clip(options))
            .begin(PaintOpContext(1L, 0L, "anti-overflow")) as PublishablePaintOpSession
        points.forEachIndexed { index, (x, y) ->
            session.apply(PaintBatch(1L, index.toLong(), listOf(StrokeSample(index.toLong(), DocumentPoint(x, y), index * 8_000_000L, 1f, 0f, 0f)), null, false))
        }
        session.finish(PaintBatch.empty(1L, points.size.toLong(), true))
        session.publish().record.close()
        return layer
    }
}
