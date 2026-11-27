package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Test

/**
 * Prints what Anti-overflow costs on a 4096 px square page: the flood at stroke start (a 256 px
 * panel and the whole empty page), a later stroke in the same area, and one long stroke painted with
 * and without the clip. Numbers only; nothing here is asserted.
 */
class ReferenceLineBarrierBenchmarkTest {
    private val size = 4096

    @Test fun `print anti-overflow costs`() {
        // A grid of 3 px lines every 256 px: 256 closed panels.
        val ink = ByteArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if (x % 256 < 3 || y % 256 < 3) 255.toByte() else 0
        }
        val options = ReferenceLineBarrier.Options(areaScalingPixels = 2)
        val panel = time("panel flood + 2 px growth") { ReferenceLineBarrier(size, size, ink).area(400, 400, options) }
        val barrier = ReferenceLineBarrier(size, size, ink)
        barrier.area(400, 400, options)
        time("later stroke in the same panel") { barrier.area(450, 470, options) }
        val empty = ByteArray(size * size)
        time("empty page flood (16.8 Mpx)") { ReferenceLineBarrier(size, size, empty).area(10, 10, ReferenceLineBarrier.Options()) }
        val clip = time("panel clip mask") { AntiOverflowPaintOp.clip(requireNotNull(panel), size, size, null) }

        repeat(3) { stroke(null); stroke(clip) }
        time("long stroke, no clip") { stroke(null) }
        time("long stroke, with clip") { stroke(clip) }
    }

    /** 400 samples across the panel with a 60 px brush. */
    private fun stroke(clip: MaskTileSurfaceSnapshot?) {
        val layer = PixelTileSurface(size, size, 256)
        val session = DryInkPaintOp(layer, DryInkDefinition(60f, 0xff3050a0.toInt(), minimumPressureScale = 1f), clip)
            .begin(PaintOpContext(1L, 0L, "bench")) as PublishablePaintOpSession
        for (index in 0 until 400) {
            val x = 280f + (index % 100) * 2f
            val y = 280f + index / 100 * 50f
            session.apply(PaintBatch(1L, index.toLong(), listOf(StrokeSample(index.toLong(), DocumentPoint(x, y), index * 4_000_000L, 1f, 0f, 0f)), null, false))
        }
        session.finish(PaintBatch.empty(1L, 400L, true))
        session.publish().record.close()
    }

    private fun <T> time(label: String, block: () -> T): T {
        val start = System.nanoTime()
        val result = block()
        println("ANTI_OVERFLOW_BENCH $label: ${"%.1f".format((System.nanoTime() - start) / 1e6)} ms")
        return result
    }
}
