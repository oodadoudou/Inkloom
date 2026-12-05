package app.inkloom.engine.v5.raster

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.hypot

/** Anti-overflow on the largest page keeps its memory bounded while areas are found and kept. */
class LargePageAntiOverflowTest {
    @Test fun paintingTheOpenPageWithSeveralAreaScalingsOnAn8192PageDoesNotRunOutOfMemory() {
        val size = 8192
        // One small inked ring; everything around it is one open area covering the page.
        val ink = ByteArray(size * size)
        for (y in 3900..4300) for (x in 3900..4300) if (kotlin.math.abs(hypot(x - 4100.0, y - 4100.0) - 150.0) < 3) ink[y * size + x] = -1
        val barrier = ReferenceLineBarrier(size, size, ink)
        for (scaling in 0..5) {
            val area = requireNotNull(barrier.area(10, 10, ReferenceLineBarrier.Options(areaScalingPixels = scaling)))
            assertEquals("the far corner is in the open area", 255, area.alphaAt(size - 1, size - 1))
            assertEquals("the ring's inside is not", 0, area.alphaAt(4100, 4100))
        }
    }
}
