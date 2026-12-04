package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.line
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.pixels
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import app.inkloom.document.VectorEditFixtures.width
import app.inkloom.settings.LineWidthProcess
import app.inkloom.settings.VectorEditOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VectorControlPointsTest {
    private fun content(vararg strokes: VectorStroke) = VectorLayerContent(strokes.toList())
    private fun controls(stroke: VectorStroke) = VectorLineShape.controlPoints(stroke, frame).map { px(stroke, it) to py(stroke, it) }

    /** An arch: up from (20, 80) to (100, 20) and down to (180, 80), a point every few pixels. */
    private val arch = line(*(0..40).flatMap { i -> val x = 20f + i * 4f; listOf(x, 80f - 60f * (1f - abs(x - 100f) / 80f)) }.toFloatArray())

    @Test fun anAddedPointStaysAControlPointWithoutChangingTheLine() {
        val straight = dense(20f, 50f, 180f, 50f)
        assertEquals("a straight line has only its ends", 2, controls(straight).size)
        val added = VectorControlPoints.add(content(straight), frame, 101f, 52f, 6f).strokes.single()
        assertEquals(3, controls(added).size)
        assertTrue("the new point is where the line was touched", controls(added).any { (x, y) -> abs(x - 101f) < 1f && abs(y - 50f) < .01f })
        assertTrue("the line keeps its course", pixels(added).all { (_, y) -> abs(y - 50f) < .01f })
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val restored = json.decodeFromString(VectorLayerContent.serializer(), json.encodeToString(VectorLayerContent.serializer(), content(added))).strokes.single()
        assertEquals("the point is saved with the line", 3, controls(restored).size)
    }

    @Test fun deletingTheTopOfAnArchRunsTheLineThroughThePointsBesideIt() {
        val withTop = VectorControlPoints.add(content(arch), frame, 100f, 20f, 4f)
        val top = withTop.strokes.single()
        val deleted = VectorControlPoints.delete(withTop, frame, 100f, 20f, 6f).strokes.single()
        assertEquals(controls(top).size - 1, controls(deleted).size)
        val peak = pixels(deleted).minOf { it.second }
        assertTrue("the peak is gone", peak > 30f)
        assertEquals("the ends stay", 20f to 80f, pixels(deleted).first().let { (x, y) -> Math.round(x).toFloat() to Math.round(y).toFloat() })
    }

    @Test fun deletingAnEndShortensTheLineAndALastPairGoes() {
        val three = VectorControlPoints.add(content(dense(20f, 50f, 180f, 50f)), frame, 100f, 50f, 4f)
        val shorter = VectorControlPoints.delete(three, frame, 180f, 50f, 4f).strokes.single()
        assertEquals(100f, pixels(shorter).maxOf { it.first }, 1f)
        val gone = VectorControlPoints.delete(content(dense(20f, 50f, 180f, 50f)), frame, 20f, 50f, 4f)
        assertTrue(gone.strokes.isEmpty())
    }

    @Test fun switchCornerMakesTheSidesStraightAndBack() {
        // A curve with a middle control point at the top.
        val curve = VectorControlPoints.add(content(arch), frame, 100f, 20f, 4f)
        val corner = VectorControlPoints.switchCorner(curve, frame, 100f, 20f, 6f).strokes.single()
        val middle = VectorLineShape.controlPoints(corner, frame).let { it[it.size / 2] }
        assertTrue(VectorControlPoints.isCorner(corner, frame, middle))
        // Halfway up the left side the corner's straight span sits on the chord.
        val onLeft = pixels(corner).filter { abs(it.first - 60f) < 2f }.map { it.second }
        assertTrue("straight from end to corner: $onLeft", onLeft.all { abs(it - 50f) < 2f })
        val smooth = VectorControlPoints.switchCorner(content(corner), frame, 100f, 20f, 6f).strokes.single()
        assertFalse(VectorLineShape.controlPoints(smooth, frame).any { VectorControlPoints.isCorner(smooth, frame, it) })
    }

    @Test fun cutLineMakesTwoLinesThatMeetAtThePoint() {
        val three = VectorControlPoints.add(content(dense(20f, 50f, 180f, 50f)), frame, 100f, 50f, 4f)
        val cut = VectorControlPoints.split(three, frame, 100f, 50f, 4f)
        assertEquals(2, cut.strokes.size)
        assertEquals(pixels(cut.strokes[0]).last().first, pixels(cut.strokes[1]).first().first, .01f)
        assertTrue(cut.strokes[0].id != cut.strokes[1].id)
    }

    @Test fun widthAtAControlPointGrowsThereAndNotAtTheEnds() {
        val three = VectorControlPoints.add(content(dense(20f, 50f, 180f, 50f)), frame, 100f, 50f, 4f)
        val wider = VectorControlPoints.width(three, frame, path(100f, 50f, 160f, 50f), 6f).strokes.single()
        val middle = pixels(wider).indexOfFirst { abs(it.first - 100f) < 3f }
        assertTrue(width(wider, middle) > 2f * width(three.strokes.single(), 0))
        assertEquals("the ends keep their width", width(three.strokes.single(), 0), width(wider, 0), .05f)
    }

    @Test fun adjustOpacityFadesTheLineAtAControlPointAndCutLineKeepsIt() {
        val three = VectorControlPoints.add(content(dense(20f, 50f, 180f, 50f)), frame, 100f, 50f, 4f)
        val faded = VectorControlPoints.opacity(three, frame, path(100f, 50f, 0f, 50f), 6f)
        val stroke = faded.strokes.single()
        val samples = app.inkloom.engine.v5.tools.VectorLayerRenderer.samples(stroke, frame)
        val middle = pixels(stroke).indexOfFirst { abs(it.first - 100f) < 3f }
        assertTrue("the middle fades: ${samples[middle].opacityScale}", samples[middle].opacityScale < .6f)
        assertEquals("the ends stay opaque", 1f, samples.first().opacityScale, .01f)
        assertEquals(1f, samples.last().opacityScale, .01f)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val restored = json.decodeFromString(VectorLayerContent.serializer(), json.encodeToString(VectorLayerContent.serializer(), faded)).strokes.single()
        assertEquals("saved with the line", stroke.opacityStops, restored.opacityStops)
        val cut = VectorControlPoints.split(faded, frame, 100f, 50f, 4f).strokes
        val leftEnd = app.inkloom.engine.v5.tools.VectorLayerRenderer.samples(cut[0], frame).last().opacityScale
        val rightStart = app.inkloom.engine.v5.tools.VectorLayerRenderer.samples(cut[1], frame).first().opacityScale
        assertEquals("both halves keep the faded point", samples[middle].opacityScale, leftEnd, .05f)
        assertEquals(samples[middle].opacityScale, rightStart, .05f)
        assertEquals("an old line without opacity draws opaque", 1f,
            app.inkloom.engine.v5.tools.VectorLayerRenderer.samples(three.strokes.single(), frame)[middle].opacityScale, 0f)
    }

    @Test fun pinchPullsTheTouchedSpotAndFixEndKeepsTheEnds() {
        val straight = content(dense(20f, 50f, 180f, 50f))
        val fixed = VectorLineShape.pinch(straight, frame, path(100f, 50f, 100f, 80f), 6f, .5f, VectorLineShape.PinchSettings(area = 200f, ends = app.inkloom.settings.PinchEnds.FIX_BOTH)).strokes.single()
        assertTrue("the middle moves with the drag", pixels(fixed).any { abs(it.first - 100f) < 2f && it.second > 75f })
        assertEquals(50f, pixels(fixed).first().second, .01f)
        assertEquals(50f, pixels(fixed).last().second, .01f)
        val narrow = VectorLineShape.pinch(straight, frame, path(100f, 50f, 100f, 80f), 6f, .5f, VectorLineShape.PinchSettings(area = 32f, ends = app.inkloom.settings.PinchEnds.FREE)).strokes.single()
        assertEquals("outside the effect range the line stays", 50f, pixels(narrow).first { abs(it.first - 40f) < 3f }.second, .01f)
    }

    @Test fun pressingHarderMakesThePinchSharper() {
        val straight = content(dense(20f, 50f, 180f, 50f))
        fun pulledAt(pressure: Float) = pixels(VectorLineShape.pinch(straight, frame, path(100f, 50f, 100f, 80f, pressure = pressure), 6f, 1f,
            VectorLineShape.PinchSettings(area = 200f, ends = app.inkloom.settings.PinchEnds.FREE)).strokes.single()).first { abs(it.first - 60f) < 1.5f }.second - 50f
        assertTrue("a light press pulls the line wider: ${pulledAt(.2f)} vs ${pulledAt(1f)}", pulledAt(.2f) > pulledAt(1f) + 1f)
    }

    @Test fun adjustLineWidthThickensNarrowsAndFixesTheTouchedPartOrTheWholeLine() {
        val stroke = dense(20f, 50f, 180f, 50f, diameter = 2f)
        val under = path(95f, 50f, 105f, 50f)
        fun at(edited: VectorStroke, x: Float) = width(edited, pixels(edited).indexOfFirst { abs(it.first - x) < 1.5f })
        val thick = VectorLineWidthEdit.process(stroke, frame, under, 8f, LineWidthProcess.THICKEN, 1f, 0f, wholeLine = false)
        assertTrue(at(thick, 100f) > at(thick, 30f) + 5f)
        val thin = VectorLineWidthEdit.process(stroke, frame, under, 8f, LineWidthProcess.NARROW, .1f, 0f, wholeLine = false)
        assertTrue(at(thin, 100f) < 4f)
        val fixed = VectorLineWidthEdit.process(stroke, frame, under, 8f, LineWidthProcess.FIX, 0f, 12f, wholeLine = true)
        assertEquals("Fix width over the whole line", 12f, at(fixed, 30f), .2f)
        assertEquals(12f, at(fixed, 170f), .2f)
    }

    @Test fun theSubToolSettingsSurviveARestartAndABackup() {
        val options = VectorEditOptions(widthProcess = LineWidthProcess.SCALE_DOWN, wholeLine = true, pinchEnds = app.inkloom.settings.PinchEnds.FREE, pinchArea = 45f, allLayers = false, widthAdd = 3f)
        assertEquals(options, VectorEditOptions.decode(options.encode()))
        val settings = app.inkloom.settings.AppSettings(vectorEditOptions = options.encode())
        val restored = app.inkloom.settings.AppSettingsBackupCodec.decode(app.inkloom.settings.AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(options, VectorEditOptions.decode(restored.vectorEditOptions))
    }

    @Test fun anObjectDragMovesThatLineAndARectanglePicksTheLinesItTouches() {
        val a = dense(20f, 20f, 80f, 20f, id = "a")
        val b = dense(20f, 80f, 80f, 80f, id = "b")
        val moved = VectorLinePick.translated(content(a, b), frame, setOf("a"), 10f, 5f)
        assertEquals(30f, pixels(moved.strokes[0]).first().first, .01f)
        assertEquals(25f, pixels(moved.strokes[0]).first().second, .01f)
        assertEquals("the other line stays", pixels(b), pixels(moved.strokes[1]))
        assertEquals(setOf("a"), VectorLinePick.inRectangle(content(a, b), frame, 50f, 10f, 60f, 40f))
        assertEquals(setOf("a", "b"), VectorLinePick.inRectangle(content(a, b), frame, 10f, 10f, 30f, 90f))
    }
}
