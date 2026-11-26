package app.inkloom.engine.v5.runtime

import app.inkloom.document.FigureGeometry
import app.inkloom.document.FigureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FigureSamplesTest {
    @Test fun samplesFollowTheOutlineAtFullPressureKeepingCorners() {
        val outline = FigureGeometry.dragged(FigureKind.RECTANGLE, 10f, 20f, 110f, 70f)
        val samples = FigureSamples.along(outline, 5_000L)
        assertTrue(samples.all { it.pressure == 1f && it.tiltRadians == 0f })
        assertTrue("no gap over a pixel", samples.zipWithNext().all { (a, b) -> hypot(b.x - a.x, b.y - a.y) <= 1.0001f })
        for (corner in listOf(10f to 20f, 110f to 20f, 110f to 70f, 10f to 70f)) {
            assertTrue("corner $corner", samples.any { hypot(it.x - corner.first, it.y - corner.second) < 1e-3f })
        }
        assertEquals("closed", samples.first().x, samples.last().x, 1e-3f)
        assertEquals(5_000L, samples.first().eventTimeNanos)
        assertTrue(samples.zipWithNext().all { (a, b) -> b.eventTimeNanos > a.eventTimeNanos })
    }

    @Test fun longOutlinesAreCapped() {
        val samples = FigureSamples.along(floatArrayOf(0f, 0f, 100_000f, 0f), 0L)
        assertTrue(samples.size <= FigureSamples.MAX_SAMPLES + 1)
        assertEquals(100_000f, samples.last().x, .01f)
    }

    @Test fun degenerateOutlinesGiveOneSample() {
        assertEquals(1, FigureSamples.along(floatArrayOf(5f, 5f, 5f, 5f), 0L).size)
        assertTrue(FigureSamples.along(FloatArray(0), 0L).isEmpty())
    }
}
