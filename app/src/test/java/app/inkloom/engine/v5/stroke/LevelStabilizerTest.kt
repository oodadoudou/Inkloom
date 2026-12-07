package app.inkloom.engine.v5.stroke

import app.inkloom.brushpresetv5.MotionFilteringSettings
import app.inkloom.engine.v5.coordinates.DocumentPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/** Stabilizer levels 0..15 and S-1..S-7: how much each holds the line back and smooths its jitter. */
class LevelStabilizerTest {
    private val ms = 1_000_000L

    /** A pen moving right at [speed] px/ms with a ±[jitter] px wobble, sampled every 5 ms; the outputs. */
    private fun run(level: Int, speed: Float, jitter: Float = 0f, samples: Int = 120): List<Pair<DocumentPoint, DocumentPoint>> {
        val filter = LevelStabilizer(level)
        return (0 until samples).map { i ->
            val raw = DocumentPoint(i * 5f * speed, 100f + if (jitter > 0f) jitter * sin(i * 2.1f) else 0f)
            raw to filter.apply(raw, (i + 1) * 5 * ms)
        }
    }

    private fun lag(level: Int, speed: Float) = run(level, speed).last().let { (raw, out) -> raw.x - out.x }
    private fun wobble(level: Int) = run(level, .5f, jitter = 3f).drop(60).maxOf { abs(it.second.y - 100f) }

    @Test fun `level 0 passes the pen through untouched`() {
        run(0, 1f, jitter = 3f).forEach { (raw, out) -> assertEquals(raw, out) }
    }

    @Test fun `higher levels hold the line further back and smooth more`() {
        val lags = listOf(1, 5, 10, 15).map { lag(it, 1f) }
        assertTrue("lag grows with the level: $lags", lags.zipWithNext().all { (a, b) -> b > a })
        val wobbles = listOf(1, 5, 10, 15).map(::wobble)
        assertTrue("jitter shrinks with the level: $wobbles", wobbles.zipWithNext().all { (a, b) -> b < a })
        assertTrue("15 all but removes a 3 px wobble: ${wobble(15)}", wobble(15) < .6f)
    }

    @Test fun `a resting pen settles exactly where it is`() {
        val filter = LevelStabilizer(15)
        repeat(10) { filter.apply(DocumentPoint(it * 10f, 0f), (it + 1) * 5 * ms) }
        var last = DocumentPoint(0f, 0f)
        repeat(100) { last = filter.apply(DocumentPoint(90f, 0f), (11 + it) * 5 * ms) }
        assertEquals(90f, last.x, 1e-3f)
    }

    @Test fun `S levels hold a slow pen back more than a fast one, numbered levels the same time`() {
        val s7 = StabilizerLevel.SPEED_LAST
        assertTrue("S-7 window is wider than 15", StabilizerLevel.windowMillis(s7) > StabilizerLevel.windowMillis(15))
        val slowShare = lag(s7, .2f) / .2f
        val fastShare = lag(s7, 3f) / 3f
        assertTrue("S-7 trails a slow pen for longer: $slowShare ms vs $fastShare ms", slowShare > fastShare * 2f)
        val numberedSlow = lag(15, .2f) / .2f
        val numberedFast = lag(15, 3f) / 3f
        assertEquals("15 trails by the same time at any speed", numberedSlow, numberedFast, numberedSlow * .1f)
    }

    @Test fun `labels and the stored range`() {
        assertEquals("0", StabilizerLevel.label(0))
        assertEquals("15", StabilizerLevel.label(15))
        assertEquals("S-1", StabilizerLevel.label(16))
        assertEquals("S-7", StabilizerLevel.label(22))
        assertEquals(23, StabilizerLevel.all.size)
        assertFalse(StabilizerLevel.speedAdaptive(15))
    }

    @Test fun `input without timestamps is still smoothed`() {
        val filter = LevelStabilizer(10)
        val outputs = (0 until 40).map { filter.apply(DocumentPoint(it * 4f, 0f)) }
        assertTrue("it trails the pen", outputs.last().x < 39 * 4f - 5f)
    }

    @Test fun `the level runs inside the stroke stabilizer from the global motion settings`() {
        val stabilizer = StrokeCoordinateStabilizer(0f, 0f, globalMotion = MotionFilteringSettings(level = 12))
        val outputs = (0 until 40).map { stabilizer.apply(DocumentPoint(it * 5f, 0f), (it + 1) * 5 * ms) }
        assertTrue("it trails the pen", outputs.last().x < 39 * 5f - 10f)
        assertTrue(MotionFilteringSettings(level = 1).active)
        assertFalse(MotionFilteringSettings().active)
    }
}
