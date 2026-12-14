package app.inkloom.engine.v5.fill

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** The page fill keeps each pixel's colour difference, holding bytes only for tiles where it varies. */
class PageFillDifferencesTest {
    private val white = 0xffffffff.toInt()

    /** A page of paper with a ragged scribble, gathered in uneven bands as the band reader would. */
    private fun gather(width: Int, height: Int, band: Int, pixel: (Int, Int) -> Int): PageFill.Differences {
        val differences = PageFill.Differences(width, height, white)
        while (!differences.complete) {
            val top = differences.rows
            val rows = minOf(band, height - top)
            differences.add(IntArray(width * rows) { pixel(it % width, top + it / width) }, rows)
        }
        return differences
    }

    @Test fun everyPixelReadsItsOwnDifference() {
        val random = Random(7)
        val scribble = IntArray(300 * 200) { if (random.nextInt(9) == 0) random.nextInt() or (0xff shl 24) else white }
        // Ink inside a band of rows and columns that crosses tile edges; paper and a solid block elsewhere.
        fun pixel(x: Int, y: Int) = when {
            x in 70..150 && y in 50..130 -> scribble[y * 300 + x]
            x >= 256 && y >= 128 -> 0xff000000.toInt()
            else -> white
        }
        for (band in intArrayOf(37, 64, 256)) {
            val differences = gather(300, 200, band, ::pixel)
            for (y in 0 until 200) for (x in 0 until 300) {
                val expected = BucketRegion.difference(pixel(x, y), white)
                assertEquals("band $band at ($x, $y)", expected, differences.values.get(x, y))
                assertEquals("band $band at index of ($x, $y)", expected, differences.values[y * 300 + x])
            }
            // Only the tiles the scribble touches keep their bytes: columns 64..191 by rows 0..191.
            assertEquals("band $band", 2L * 3 * 64 * 64, differences.values.retainedBytes)
        }
    }

    @Test fun aLargePageOfPaperAndLinesKeepsAFewTilesOfBytes() {
        val side = 8192
        // A one-pixel ring, as on a drawn page: everything else is paper.
        val differences = gather(side, side, 256) { x, y ->
            val dx = x - 4096; val dy = y - 4096
            if (kotlin.math.abs(kotlin.math.sqrt((dx * dx + dy * dy).toDouble()) - 3000) < .75) 0xff000000.toInt() else white
        }
        val bytes = differences.values.retainedBytes
        assertEquals("only the tiles the ring crosses vary", true, bytes in 1L..(4L shl 20))
        assertEquals(0, differences.values.get(10, 10))
        assertEquals(255, differences.values.get(4096 + 3000, 4096))
    }
}
