package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.input.InputPhase
import app.inkloom.engine.v5.input.InputSample
import app.inkloom.engine.v5.input.InputSampleBatch
import app.inkloom.engine.v5.input.InputTool
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.brushpresetv5.InputDynamics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class CurvedStrokeSessionTest {
    private fun input(index: Int, x: Float, y: Float, phase: InputPhase, pressure: Float = .5f) = InputSample(index.toLong(), phase,
        InputTool.STYLUS, DocumentPoint(x, y), (index + 1) * 8_000_000L, (index + 1) * 8_000_000L, pressure, 0f, 0f)

    /** What a stroke through [points] hands to the brush after each report, the pen lifting where it last was. */
    private fun batches(points: List<Pair<Float, Float>>): List<List<StrokeSample>> {
        val session = CurvedStrokeSession(DirectStrokeSession(1L, 4f), 4f)
        val output = mutableListOf(session.begin(input(0, points[0].first, points[0].second, InputPhase.DOWN)).samples)
        for (i in 1 until points.size)
            output += session.append(InputSampleBatch.owned(listOf(input(i, points[i].first, points[i].second, InputPhase.MOVE, .5f + i * .01f)))).samples
        output += session.finish(input(points.size, points.last().first, points.last().second, InputPhase.UP, 0f)).samples
        return output
    }

    private fun turns(path: List<StrokeSample>): List<Float> = path.zipWithNext().filter { (a, b) -> a.point != b.point }
        .map { (a, b) -> atan2(b.point.y - a.point.y, b.point.x - a.point.x) }
        .zipWithNext { a, b -> abs(((b - a + 3 * PI) % (2 * PI) - PI).toFloat()) }

    /** 3000 px/s at 120 reports a second round a circle of 40 px: 25 px and 36 degrees from report to report. */
    private val quickArc = (0..8).map { val angle = it * (PI / 5).toFloat(); 100f + 40f * cos(angle) to 100f + 40f * sin(angle) }

    @Test fun aQuickArcIsRoundAndHasNoCorners() {
        val path = batches(quickArc).flatten()
        val off = path.maxOf { abs(hypot(it.point.x - 100f, it.point.y - 100f) - 40f) }
        assertTrue("within half a pixel of the circle: $off", off < .5f)
        assertTrue("no corner anywhere: ${turns(path).max()}", turns(path).max() < .16f)
        // The reports themselves stay where the pen was, in order and with their own pressure.
        val reports = path.filter { it.reportShare == 1f }.dropLast(1)
        assertEquals(quickArc.map { DocumentPoint(it.first, it.second) }, reports.map { it.point })
        assertEquals(.55f, reports[5].pressure, 1e-6f)
    }

    @Test fun aStraightLineStaysStraightAndGainsNoSamples() {
        val path = batches((0..6).map { it * 30f to 10f + it * 15f }).flatten()
        assertEquals("seven reports and the pen lifting", 8, path.size)
    }

    @Test fun onlyALongStretchWaitsForTheReportAfterIt() {
        assertEquals(listOf(1, 1, 1, 1, 1), batches(listOf(0f to 0f, 2f to 0f, 3f to 2f, 3f to 4f)).map { it.size })
        val quick = batches(listOf(0f to 0f, 30f to 0f, 60f to 0f, 90f to 0f))
        assertEquals("one report behind, made up when the pen lifts", listOf(1, 0, 1, 1, 2), quick.map { it.size })
    }

    @Test fun aTurnBackAndRestingReportsAreSafe() {
        val path = batches(listOf(0f to 0f, 40f to 0f, 40f to 0f, 40f to 0f, 0f to 0f, 0f to 0f, 30f to 30f)).flatten()
        assertTrue(path.all { it.point.x.isFinite() && it.point.y.isFinite() })
        assertTrue("never far outside the pen's path", path.all { it.point.x in -6f..46f && it.point.y in -6f..36f })
        assertEquals(DocumentPoint(30f, 30f), path.last().point)
    }

    @Test fun speedAndRandomReadTheSameAtEachReport() {
        val program = StrokeShapingProgram(speedSize = PressureResponse(true, 0f, listOf(0f to 0f, 1f to 1f)), randomSizeMinimum = .3f, randomSeed = 7,
            channels = StrokeShapingProgram.ChannelInputs(gap = InputDynamics(speedEnabled = true, randomEnabled = true)))
        val points = quickArc.mapIndexed { i, (x, y) -> x + i * i * 2f to y }
        val curved = batches(points).flatten().dropLast(1)
        val straight = curved.filter { it.reportShare == 1f }
        fun shaped(samples: List<StrokeSample>) = StrokeShaper(program).let { shaper -> samples.flatMap(shaper::nextSegment).filter { it.reportShare == 1f } }
        // The curve is a little longer than the straight way, so its speed reads a little higher.
        shaped(curved).zip(shaped(straight)).forEach { (a, b) ->
            assertEquals(b.sizeScale, a.sizeScale, .05f)
            assertEquals(b.channels.gap, a.channels.gap, .05f)
        }
    }
}
