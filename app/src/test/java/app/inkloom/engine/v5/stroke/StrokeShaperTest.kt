package app.inkloom.engine.v5.stroke

import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.PressureResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StrokeShaperTest {
    @Test fun startTaperGrowsFromTheMinimumToFullSizeOverItsLength() {
        val shaper = StrokeShaper(StrokeShapingProgram(taperStartLength = 40f, taperStartMinimum = .1f))
        val sizes = line(count = 30, step = 2f).map { shaper.next(it).sizeScale }
        assertEquals(.1f, sizes.first(), 1e-4f)
        assertTrue("monotonic start", sizes.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(.1f + .9f * .7071f, sizes[10], 1e-3f) // 20 px of 40: a quarter sine halfway
        assertEquals(1f, sizes[20], 1e-4f)
        assertEquals(1f, sizes.last(), 1e-4f)
    }

    @Test fun aPenWithoutTiltKeepsTheValuesTiltWouldChange() {
        val program = StrokeShapingProgram(neutralWithoutTilt = true, tiltOpacityMinimum = 0f,
            tiltOpacityCurve = listOf(app.inkloom.document.BrushCurvePoint(0f, 0f), app.inkloom.document.BrushCurvePoint(1f, .5f)))
        val size = app.inkloom.engine.v5.material.TiltResponse(true, 0f)
        val shaper = StrokeShaper(program)
        val (first, second) = line(count = 2, step = 2f)
        val mouse = shaper.next(first)
        assertEquals(1f, mouse.opacityScale, 0f)
        assertEquals("the size set, not the upright pen's", 1f, size.evaluate(mouse.tiltRadians), 0f)
        val pen = shaper.next(second.copy(tiltRadians = (Math.PI / 4).toFloat()))
        assertEquals(.25f, pen.opacityScale, 1e-4f)
        assertEquals(.5f, size.evaluate(pen.tiltRadians), 1e-4f)
        assertEquals("from then on 0 is an upright pen", 0f, size.evaluate(shaper.next(second.copy(tiltRadians = 0f)).tiltRadians), 1e-4f)
    }

    @Test fun startingWidensAsTheLineDoes() {
        // Measured: Line tool, size 60, Starting 300 px on Brush size, minimum 0 (width / 60 at d / 300).
        val measured = listOf(.1f to .159f, .25f to .391f, .5f to .712f, .75f to .925f, 1f to .999f)
        val shaper = StrokeShaper(StrokeShapingProgram(taperStartLength = 300f))
        val sizes = line(count = 301, step = 1f).map { shaper.next(it).sizeScale }
        measured.forEach { (t, width) -> assertEquals("at $t", width, sizes[(t * 300).toInt()], .02f) }
    }

    @Test fun startingCanThinTheGapAndTheDualBrushAlone() {
        val program = StrokeShapingProgram(taperStartLength = 40f, taperSize = false, taperGapMinimum = .2f,
            taperDual = app.inkloom.brushpresetv5.DualTaperTargets(size = 0f))
        val first = StrokeShaper(program).next(line(count = 1, step = 1f).first())
        assertEquals(1f, first.sizeScale, 1e-4f)
        assertEquals(.2f, first.channels.gap, 1e-4f)
        assertEquals(0f, first.channels.forDual(first).sizeScale, 1e-4f)
    }

    @Test fun endTaperNeedsTheStrokeLengthSoLiveDrawingKeepsTheTipFull() {
        val program = StrokeShapingProgram(taperEndLength = 30f, taperEndMinimum = 0f)
        val samples = line(count = 51, step = 2f) // 100 px long
        val live = StrokeShaper(program).let { shaper -> samples.map { shaper.next(it).sizeScale } }
        assertTrue(live.all { it == 1f })
        val final = StrokeShaper(program, StrokeShaper.pathLength(samples)).let { shaper -> samples.map { shaper.next(it).sizeScale } }
        assertEquals(0f, final.last(), 1e-4f)
        assertEquals(1f, final[35], 1e-4f) // 70 px: where the end taper begins
        assertTrue(final[45] < final[40])
    }

    @Test fun shareOfStrokeTapersOnlyApplyOnceTheLengthIsKnown() {
        val program = StrokeShapingProgram(taperMode = TaperLengthMode.FRACTION, taperStartLength = .25f, taperEndLength = .25f)
        val samples = line(count = 101, step = 1f)
        assertTrue(StrokeShaper(program).let { shaper -> samples.all { shaper.next(it).sizeScale == 1f } })
        val shaped = StrokeShaper(program, 100f).let { shaper -> samples.map { shaper.next(it).sizeScale } }
        assertEquals(0f, shaped.first(), 1e-4f)
        assertEquals(1f, shaped[50], 1e-4f)
        assertEquals(0f, shaped.last(), 1e-4f)
        assertEquals(shaped[10], shaped[90], 1e-3f)
    }

    @Test fun taperCanFadeOpacityAsWellAsSize() {
        val shaper = StrokeShaper(StrokeShapingProgram(taperStartLength = 20f, taperStartMinimum = 1f, taperOpacity = 1f))
        val shaped = line(count = 20, step = 2f).map(shaper::next)
        assertTrue(shaped.all { it.sizeScale == 1f })
        assertEquals(0f, shaped.first().opacityScale, 1e-4f)
        assertEquals(1f, shaped.last().opacityScale, 1e-4f)
    }

    @Test fun fasterStrokesShrinkWithADescendingSpeedCurve() {
        val program = StrokeShapingProgram(speedSize = PressureResponse(true, .2f, listOf(0f to 1f, 1f to 0f)))
        fun steadySize(step: Float) = StrokeShaper(program).let { shaper -> line(count = 40, step = step).map { shaper.next(it) }.last().sizeScale }
        val slow = steadySize(.5f)
        val fast = steadySize(30f)
        assertTrue("slow $slow fast $fast", fast < slow)
        assertEquals(.2f, fast, .05f)
        assertTrue(slow > .9f)
    }

    @Test fun firstSampleIsNeutralForSpeedAndDirection() {
        val program = StrokeShapingProgram(
            speedOpacity = PressureResponse(true, 0f),
            directionSize = PressureResponse(true, 0f),
        )
        val first = line(count = 1, step = 1f).single()
        assertSame(first, StrokeShaper(program).next(first))
    }

    @Test fun directionChangesSizeBetweenHorizontalAndVerticalStrokes() {
        val program = StrokeShapingProgram(directionSize = PressureResponse(true, .3f, listOf(0f to 0f, .5f to 1f, 1f to 0f)))
        val horizontal = StrokeShaper(program).let { s -> line(count = 5, step = 3f).map(s::next).last().sizeScale }
        val vertical = StrokeShaper(program).let { s -> line(count = 5, step = 3f, vertical = true).map(s::next).last().sizeScale }
        assertEquals(.3f, horizontal, 1e-3f)
        assertEquals(1f, vertical, 1e-3f)
    }

    @Test fun replayGivesTheSameFactorsAsLiveDrawingBeforeTheTail() {
        val program = StrokeShapingProgram(taperStartLength = 30f, taperEndLength = 30f,
            speedSize = PressureResponse(true, .5f))
        val samples = line(count = 80, step = 2f)
        val live = StrokeShaper(program).let { s -> samples.map(s::next) }
        val final = StrokeShaper(program, StrokeShaper.pathLength(samples)).let { s -> samples.map(s::next) }
        for (index in 0 until 60) assertEquals(live[index], final[index])
    }

    @Test fun postCorrectionSmoothsJitterAndKeepsEnds() {
        val jittered = (0..80).map { i -> sample(i, 10f + i * 3f, 64f + if (i % 2 == 0) 3f else -3f) }
        val corrected = StrokePostCorrection.apply(jittered, 1f, keepSharpAngles = false)
        assertEquals(jittered.first().point, corrected.first().point)
        assertEquals(jittered.last().point, corrected.last().point)
        val before = jittered.subList(10, 70).maxOf { abs(it.point.y - 64f) }
        val after = corrected.subList(10, 70).maxOf { abs(it.point.y - 64f) }
        assertTrue("before $before after $after", after < before * .2f)
        assertEquals(jittered.map { it.pressure }, corrected.map { it.pressure })
    }

    @Test fun postCorrectionKeepsSharpCornersWhenAsked() {
        val corner = (0..40).map { i -> sample(i, 10f + i * 2f, 20f) } + (1..40).map { i -> sample(40 + i, 90f, 20f + i * 2f) }
        val kept = StrokePostCorrection.apply(corner, 1f, keepSharpAngles = true)
        val rounded = StrokePostCorrection.apply(corner, 1f, keepSharpAngles = false)
        assertEquals(DocumentPoint(90f, 20f), kept[40].point)
        assertTrue(rounded[40].point != DocumentPoint(90f, 20f))
    }

    @Test fun bezierPostCorrectionTurnsAWobblyArcIntoASmoothCurveAndKeepsCorners() {
        // A coarse polygon drawn densely: plain correction keeps its kinks, the Bezier curve rounds them.
        val corners = (0..6).map { k -> val t = k * Math.PI / 6; (100 + 60 * kotlin.math.cos(t)).toFloat() to (100 + 60 * kotlin.math.sin(t)).toFloat() }
        val wobbly = corners.zipWithNext().flatMap { (a, b) -> (0 until 20).map { j -> val t = j / 20f; (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t) } }
            .plus(corners.last()).mapIndexed { i, (x, y) -> sample(i, x, y) }
        fun sharpest(points: List<StrokeSample>) = points.windowed(3).maxOf { (p, q, r) ->
            val a = kotlin.math.atan2(q.point.y - p.point.y, q.point.x - p.point.x); val b = kotlin.math.atan2(r.point.y - q.point.y, r.point.x - q.point.x)
            kotlin.math.abs(((b - a + 3 * Math.PI) % (2 * Math.PI) - Math.PI).toFloat()) }
        val plain = StrokePostCorrection.apply(wobbly, .1f, keepSharpAngles = false)
        val bezier = StrokePostCorrection.apply(wobbly, .1f, keepSharpAngles = false, bezier = true)
        assertTrue("plain ${sharpest(plain)} bezier ${sharpest(bezier)}", sharpest(bezier) < sharpest(plain))
        assertEquals(wobbly.last().point, bezier.last().point)
        assertEquals(wobbly.size, bezier.size)
        val corner = (0..40).map { i -> sample(i, 10f + i * 2f, 20f) } + (1..40).map { i -> sample(40 + i, 90f, 20f + i * 2f) }
        assertEquals(DocumentPoint(90f, 20f), StrokePostCorrection.apply(corner, 1f, keepSharpAngles = true, bezier = true)[40].point)
    }

    @Test fun postCorrectionSwitchedOffKeepsItsLevelButCorrectsNothing() {
        val preset = app.inkloom.brushpresetv5.BrushPresetV5(
            identity = app.inkloom.brushpresetv5.PresetIdentity(id = "pen", name = "Pen", family = app.inkloom.brushpresetv5.BrushFamily.INK, renderBrushId = "system-pen"),
            renderSeed = 1, tip = app.inkloom.brushpresetv5.TipSettings(size = 8f), deposition = app.inkloom.brushpresetv5.DepositionSettings(opacity = 1f),
            dynamics = app.inkloom.brushpresetv5.DynamicsSettings(pressure = app.inkloom.brushpresetv5.PressureMappings(), tilt = app.inkloom.brushpresetv5.TiltMappings()),
            stroke = app.inkloom.brushpresetv5.StrokeSettings(postCorrection = .6f, postCorrectionEnabled = false))
        assertEquals(0f, app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(preset).strokeShaping.postCorrection, 0f)
        assertEquals(.6f, preset.stroke!!.postCorrection, 0f)
    }

    @Test fun postCorrectionAtZeroLeavesTheStrokeAlone() {
        val samples = line(count = 10, step = 1f)
        assertSame(samples, StrokePostCorrection.apply(samples, 0f, keepSharpAngles = false))
    }

    @Test fun adjustBySpeedLetsFastStrokesKeepUpWithThePen() {
        fun lag(bySpeed: Boolean): Float {
            val stabilizer = StrokeCoordinateStabilizer(0f, 1f, brushBySpeed = app.inkloom.brushpresetv5.SpeedStabilizationMode.LESS_WHEN_FAST.takeIf { bySpeed })
            var output = DocumentPoint(0f, 0f)
            for (i in 0..30) output = stabilizer.apply(DocumentPoint(i * 40f, 0f), i * 8_000_000L)
            return 30 * 40f - output.x
        }
        fun slowLag(bySpeed: Boolean): Float {
            val stabilizer = StrokeCoordinateStabilizer(0f, 1f, brushBySpeed = app.inkloom.brushpresetv5.SpeedStabilizationMode.LESS_WHEN_FAST.takeIf { bySpeed })
            var output = DocumentPoint(0f, 0f)
            for (i in 0..30) output = stabilizer.apply(DocumentPoint(i * .5f, 0f), i * 8_000_000L)
            return 30 * .5f - output.x
        }
        assertTrue(lag(true) < lag(false) * .1f)
        assertTrue("a slow pen keeps most of its stabilization", slowLag(true) > slowLag(false) * .8f)
    }

    @Test fun increaseWhenSlowHoldsASlowPenBackMore() {
        fun slowLag(mode: app.inkloom.brushpresetv5.SpeedStabilizationMode?): Float {
            val stabilizer = StrokeCoordinateStabilizer(0f, .2f, brushBySpeed = mode)
            var output = DocumentPoint(0f, 0f)
            for (i in 0..30) output = stabilizer.apply(DocumentPoint(i * .5f, 0f), i * 8_000_000L)
            return 30 * .5f - output.x
        }
        assertTrue(slowLag(app.inkloom.brushpresetv5.SpeedStabilizationMode.MORE_WHEN_SLOW) > slowLag(null) * 1.5f)
    }

    @Test fun postCorrectionByScaleSmoothsMoreWhenZoomedOut() {
        val zigzag = (0 until 60).map { i -> sample(i, 20f + i * 2f, 20f + if (i % 2 == 0) 0f else 3f) }
        fun wobble(points: List<StrokeSample>) = points.subList(10, 50).zipWithNext { a, b -> kotlin.math.abs(a.point.y - b.point.y) }.average()
        val normal = StrokePostCorrection.apply(zigzag, .08f, keepSharpAngles = false)
        val program = StrokeShapingProgram(postCorrection = .08f, postCorrectionScale = 1f / .5f)
        val zoomedOut = StrokePostCorrection.apply(zigzag, .08f, false, StrokeShapingProgram.correctionScale(program, zigzag))
        assertTrue(wobble(zoomedOut) < wobble(normal))
    }

    @Test fun postCorrectionBySpeedCorrectsAQuickStrokeMore() {
        val program = StrokeShapingProgram(postCorrection = .5f, postCorrectionBySpeed = true)
        fun stroke(msPerSample: Long) = (0 until 20).map { i -> StrokeSample(i.toLong(), DocumentPoint(i * 4f, 0f), i * msPerSample * 1_000_000L, 1f, 0f, 0f) }
        assertTrue(StrokeShapingProgram.correctionScale(program, stroke(1)) > StrokeShapingProgram.correctionScale(program, stroke(50)))
    }

    @Test fun anEdgeProcessedAfterTheStrokeIsNotShownWhileDrawing() {
        val settings = app.inkloom.brushpresetv5.WatercolorEdgeSettings(range = 5f, afterStroke = true)
        val composite = app.inkloom.engine.v5.surface.StrokeComposite(edge = app.inkloom.engine.v5.surface.WatercolorEdge.of(settings, 1f))
        assertTrue(composite.edge != null && composite.liveEdge == null)
    }

    private fun line(count: Int, step: Float, vertical: Boolean = false) = (0 until count).map { i ->
        if (vertical) sample(i, 20f, 20f + i * step) else sample(i, 20f + i * step, 20f)
    }

    private fun sample(index: Int, x: Float, y: Float) =
        StrokeSample(index.toLong(), DocumentPoint(x, y), index * 8_000_000L, 1f, 0f, 0f)

    @Test fun fingerStrokesGetLowPressureEndsOnlyWhereTheBrushUsesPressure() {
        fun pressure(width: Boolean) = app.inkloom.brushpresetv5.CompiledBrushProgramV5.CompiledPressure(
            width, .2f, emptyList(), false, 1f, emptyList(), false, 1f, emptyList())
        val tapered = StrokeShapingProgram.withFingerTaper(StrokeShapingProgram(), pressure(true), 1f)
        assertTrue(tapered.taperStartLength > 0f && tapered.taperEndLength > 0f)
        assertEquals(.2f, tapered.taperStartMinimum, 1e-6f)
        val untouched = StrokeShapingProgram.withFingerTaper(StrokeShapingProgram(), pressure(false), 1f)
        assertEquals(0f, untouched.taperStartLength, 0f)
    }

    @Test fun aFingerStrokeEndsAtThePressureMinimumWhateverTheBrushsOwnEndTargets() {
        // A brush whose Starting and ending is off but would fade density to nothing at its ends.
        val brush = StrokeShapingProgram(taperDensityMinimum = 0f, taperGapMinimum = 0f)
        val pressure = app.inkloom.brushpresetv5.CompiledBrushProgramV5.CompiledPressure(false, 1f, emptyList(), true, .5f, emptyList(), false, 1f, emptyList())
        val tapered = StrokeShapingProgram.withFingerTaper(brush, pressure, 1f)
        val shaped = StrokeShaper(tapered, 400f).let { shaper -> line(count = 100, step = 4f).map(shaper::next) }
        assertEquals(.5f, shaped.first().opacityScale, 1e-3f)
        assertEquals(1f, shaped[50].opacityScale, 1e-3f)
    }
}
