package app.inkloom.engine.v5.fill

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The span flood the wand and the bucket share: edges, seeds outside, and a whole maximum-size canvas. */
class ScanlineFloodTest {
    /** The plain 4-neighbour flood the span walk must match pixel for pixel. */
    private fun reference(width: Int, height: Int, x: Int, y: Int, fillable: BooleanArray): BooleanArray {
        val out = BooleanArray(width * height)
        if (!fillable[y * width + x]) return out
        val queue = ArrayDeque<Int>().apply { add(y * width + x) }
        out[y * width + x] = true
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            val cx = i % width
            for (n in intArrayOf(if (cx > 0) i - 1 else -1, if (cx + 1 < width) i + 1 else -1, i - width, i + width)) {
                if (n < 0 || n >= out.size || out[n] || !fillable[n]) continue
                out[n] = true; queue.add(n)
            }
        }
        return out
    }

    @Test fun matchesThePlainFloodOnNoisyMazes() {
        val width = 97; val height = 61
        for (seed in 1..12) {
            val random = Random(seed)
            val fillable = BooleanArray(width * height) { random.nextFloat() < .62f }
            val x = random.nextInt(width); val y = random.nextInt(height)
            fillable[y * width + x] = true
            val flood = requireNotNull(ScanlineFlood.fill(width, height, x, y) { fillable[it] })
            assertArrayEquals("maze $seed", reference(width, height, x, y, fillable), flood)
        }
    }

    @Test fun seedsOnEveryEdgeAndCornerFillTheWholeOpenArea() {
        val width = 40; val height = 30
        // An open area with a closed bar down the middle row, so each half fills on its own.
        val fillable = BooleanArray(width * height) { it / width != 15 }
        val top = width * 15
        val seeds = listOf(0 to 0, width - 1 to 0, 0 to height - 1, width - 1 to height - 1,
            17 to 0, 17 to height - 1, 0 to 7, width - 1 to 7, 0 to 22, width - 1 to 22)
        for ((x, y) in seeds) {
            val flood = requireNotNull(ScanlineFlood.fill(width, height, x, y) { fillable[it] }) { "seed $x,$y" }
            val expected = if (y < 15) top else width * height - top - width
            assertEquals("seed $x,$y", expected, flood.count { it })
            assertTrue("seed $x,$y keeps to its half", if (y < 15) !flood[top + width] else !flood[0])
        }
    }

    @Test fun aSeedOutsideTheAreaOrOnABlockedPixelFillsNothing() {
        val fillable = BooleanArray(20 * 10) { it != 5 }
        for ((x, y) in listOf(-1 to 0, 0 to -1, 20 to 3, 3 to 10, Int.MIN_VALUE to 0, 0 to Int.MAX_VALUE))
            assertNull("seed $x,$y", ScanlineFlood.fill(20, 10, x, y) { fillable[it] })
        assertNull("blocked seed", ScanlineFlood.fill(20, 10, 5, 0) { fillable[it] })
        assertNull("no area", ScanlineFlood.fill(0, 10, 0, 0) { true })
    }

    @Test fun aWholeMaximumCanvasFillsWithoutRecursionOrAHugeQueue() {
        val side = 8192
        var reads = 0L
        val flood = requireNotNull(ScanlineFlood.fill(side, side, side - 1, side / 2) { reads++; true })
        assertEquals(side.toLong() * side, flood.count { it }.toLong())
        // Each pixel is tested a bounded number of times, never once per queued neighbour.
        assertTrue("$reads reads", reads < 4L * side * side)
    }

    @Test fun aCombOfOnePixelTeethStaysBounded() {
        // Vertical teeth joined at the bottom: the worst case for a span stack.
        val width = 2049; val height = 2048
        val fillable = BooleanArray(width * height) { val x = it % width; val y = it / width; x % 2 == 0 || y == height - 1 }
        val flood = requireNotNull(ScanlineFlood.fill(width, height, 0, 0) { fillable[it] })
        assertEquals(fillable.count { it }, flood.count { it })
    }
}
