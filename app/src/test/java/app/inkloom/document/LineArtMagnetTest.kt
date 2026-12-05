package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class LineArtMagnetTest {
    /** A 100 × 100 map with a vertical line at x = 50. */
    private val line = LineArtMagnet(100, 100, ByteArray(100 * 100) { if (it % 100 == 50) 255.toByte() else 0 })

    @Test fun aPointNearALineLandsOnItAndOneOutOfReachStays() {
        val (x, y) = line.snap(.42f, .3f, reach = .1f)
        assertEquals(.505f, x, 1e-4f)
        assertEquals(.3f, y, .006f)
        assertEquals(.2f to .3f, line.snap(.2f, .3f, reach = .1f))
    }

    @Test fun faintAntiAliasedPixelsAreNotLine() {
        val faint = LineArtMagnet(100, 100, ByteArray(100 * 100) { if (it % 100 == 50) 60 else 0 })
        assertEquals(.45f to .3f, faint.snap(.45f, .3f, reach = .1f))
    }

    @Test fun withSnapToVectorPathsTheLassoTakesTheCentreLine() {
        val path = LineArtMagnet(100, 100, ByteArray(100 * 100), paths = listOf(floatArrayOf(.6f, 0f, .6f, 1f)))
        val (x, y) = path.snap(.55f, .4f, reach = .1f)
        assertEquals(.6f, x, 1e-5f)
        assertEquals(.4f, y, 1e-5f)
    }
}
