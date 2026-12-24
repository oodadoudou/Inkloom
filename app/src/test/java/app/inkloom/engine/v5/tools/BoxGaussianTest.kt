package app.inkloom.engine.v5.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp

/** The blur the filters share spreads exactly as far as it is asked to, at any size. */
class BoxGaussianTest {
    private fun spike(box: BoxGaussian, size: Int): FloatArray =
        FloatArray(size).also { it[size / 2] = 1f; box.blur(it, size, 1, 1) }

    /** One row: the spread across it is the blur's, since a single row loses the same share everywhere. */
    private fun sigmaOf(row: FloatArray): Double {
        val total = row.sumOf { it.toDouble() }; val middle = row.size / 2
        return Math.sqrt(row.withIndex().sumOf { (i, v) -> v.toDouble() * (i - middle) * (i - middle) } / total)
    }

    @Test fun everySizeSpreadsExactlyAsAsked() {
        for (sigma in listOf(.3f, .5f, .8f, 1f, 1.3f, 2f, 2.6f, 5f, 7.7f, 20f, 64f)) {
            val box = BoxGaussian.ofSigma(sigma)
            assertEquals("sigma $sigma", sigma.toDouble(), sigmaOf(spike(box, box.halo * 2 + 5)), sigma * .002)
        }
    }

    @Test fun aLongerBlurIsNeverAsSharpAsAShorterOne() {
        var last = Float.MAX_VALUE
        for (step in 2..200) {
            val box = BoxGaussian.ofSigma(step / 10f)
            val row = spike(box, 201); val peak = row[100] / row.sum()
            assertTrue("sigma ${step / 10f}", peak < last); last = peak
        }
    }

    @Test fun itLooksLikeAGaussianAndKeepsWithinItsHalo() {
        val sigma = 6f; val box = BoxGaussian.ofSigma(sigma); val row = spike(box, 121); val total = row.sum()
        for (i in row.indices) {
            val ideal = exp(-(i - 60f) * (i - 60f) / (2f * sigma * sigma)) / (sigma * 2.5066283f)
            // Three boxes peak about 5 % lower than the true curve; nowhere are they further off.
            assertTrue("pixel $i", abs(row[i] / total - ideal) < .004f)
            if (abs(i - 60) > box.halo) assertEquals(0f, row[i], 1e-6f)
        }
    }

    @Test fun aWholeRadiusIsThreePlainBoxesAndZeroIsNothing() {
        val plane = FloatArray(49).also { it[24] = 1f }
        BoxGaussian.ofRadius(1f).blur(plane, 7, 7, 1)
        assertEquals("7/27 in each direction", 7f / 27f * 7f / 27f, plane[24], 1e-5f)
        val same = FloatArray(49).also { it[24] = 1f }
        BoxGaussian.ofSigma(0f).blur(same, 7, 7, 1)
        assertEquals(1f, same[24], 0f)
    }

    @Test fun interleavedChannelsDoNotMix() {
        val plane = FloatArray(20 * 20 * 4) { if (it % 4 == 2) 1f else 0f }
        BoxGaussian.ofSigma(1.7f).blur(plane, 20, 20, 4)
        assertTrue(plane.withIndex().all { (i, v) -> if (i % 4 == 2) v > 0f else v == 0f })
    }
}
