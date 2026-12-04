package app.inkloom.document

import app.inkloom.settings.StrokeInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class StrokeCorrectionTest {
    /** A line along x with the hand shaking ±3 px up and down. */
    private val shaky = FloatArray(200) { if (it % 2 == 0) it * 1f else if ((it / 2) % 2 == 0) 3f else -3f }

    private fun shake(xy: FloatArray) = (0 until xy.size / 2).maxOf { abs(xy[it * 2 + 1]) }

    @Test
    fun stabilizationSteadiesAShakingPenAndOffDrawsItAsItIs() {
        val steadier = StrokeSteadier(level = 20, bySpeed = false, pxPerUnit = 1f)
        val steadied = FloatArray(shaky.size).also { out ->
            for (i in 0 until shaky.size / 2) steadier.next(shaky[i * 2], shaky[i * 2 + 1]).let { (x, y) -> out[i * 2] = x; out[i * 2 + 1] = y }
        }
        assertTrue("Steadied shake ${shake(steadied.copyOfRange(20, steadied.size))}", shake(steadied.copyOfRange(20, steadied.size)) < 1f)
        val off = StrokeSteadier(level = 0, bySpeed = false, pxPerUnit = 1f)
        for (i in 0 until shaky.size / 2) assertEquals(shaky[i * 2 + 1], off.next(shaky[i * 2], shaky[i * 2 + 1]).second, 0f)
    }

    @Test
    fun postCorrectionSmoothsTheLineAndKeepsBothEnds() {
        val input = StrokeInput(postCorrection = true, postCorrectionLevel = 40)
        val line = StrokeCorrection.corrected(shaky, input, pxPerUnit = 1f)
        assertTrue(shake(line.copyOfRange(4, line.size - 4)) < 1.5f)
        assertEquals(shaky[0], line[0], 0f); assertEquals(shaky[1], line[1], 0f)
        assertEquals(shaky[shaky.size - 2], line[line.size - 2], 0f); assertEquals(shaky[shaky.size - 1], line[line.size - 1], 0f)
        assertArrayEquals(shaky, StrokeCorrection.corrected(shaky, StrokeInput(), pxPerUnit = 1f), 0f)
    }

    @Test
    fun sharpenCornersKeepsTheCornerWhereSmoothingWouldRoundIt() {
        // Right along x for 100 px, then down for 100 px.
        val corner = FloatArray(202) { i -> val n = i / 2; if (i % 2 == 0) (if (n <= 50) n * 2f else 100f) else (if (n <= 50) 0f else (n - 50) * 2f) }
        fun nearest(xy: FloatArray) = (0 until xy.size / 2).minOf { hypot(xy[it * 2] - 100f, xy[it * 2 + 1]) }
        val rounded = StrokeCorrection.corrected(corner, StrokeInput(postCorrection = true, postCorrectionLevel = 60), 1f)
        val sharp = StrokeCorrection.corrected(corner, StrokeInput(postCorrection = true, postCorrectionLevel = 60, sharpenCorners = true), 1f)
        assertTrue(nearest(rounded) > 2f)
        assertEquals(0f, nearest(sharp), .01f)
    }

    @Test
    fun bezierCurveDrawsTheShakyLineSmoothFromEndToEnd() {
        val input = StrokeInput(postCorrection = true, postCorrectionLevel = 50, postCorrectionBezier = true)
        val line = StrokeCorrection.corrected(shaky, input, pxPerUnit = 1f)
        assertTrue(shake(line) <= 3f)
        assertEquals(shaky[shaky.size - 2], line[line.size - 2], .01f)
        assertEquals(0f, line[0], 0f)
    }
}
