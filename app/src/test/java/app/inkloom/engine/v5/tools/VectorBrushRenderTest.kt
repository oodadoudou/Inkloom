package app.inkloom.engine.v5.tools

import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.document.VectorBrushFixtures.line
import app.inkloom.document.VectorBrushFixtures.pencil
import app.inkloom.document.VectorBrushFixtures.spray
import app.inkloom.document.VectorBrushFixtures.turnedNib
import app.inkloom.document.VectorBrushFixtures.wet
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorGeometry
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import app.inkloom.document.VectorStrokeBrush
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.raster.RecordingPaintOp
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VectorBrushRenderTest {
    private val frame = VectorFrame(256, 256, 2.56f)
    private val brushes = VectorBrushPainter()

    private fun pixels(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, frame.width, frame.height))
    private fun render(vararg strokes: VectorStroke) = pixels(VectorLayerRenderer.render(VectorLayerContent(strokes.toList()), frame, brushes))
    private fun maxDifference(a: IntArray, b: IntArray): Int = a.indices.maxOf { i ->
        (0..3).maxOf { c -> abs((a[i] ushr (c * 8) and 255) - (b[i] ushr (c * 8) and 255)) }
    }
    private fun roundPen(stroke: VectorStroke): IntArray {
        val surface = PixelTileSurface(frame.width, frame.height)
        val session = DryInkPaintOp(surface, VectorLayerRenderer.definition(stroke, frame.pixelsPerUnit))
            .begin(PaintOpContext(1L, surface.revision, "round")) as PublishablePaintOpSession
        session.apply(PaintBatch(1L, 0L, VectorLayerRenderer.samples(stroke, frame), null, false))
        session.finish(PaintBatch.empty(1L, 1L, true))
        session.publish().record.close()
        return pixels(surface)
    }

    @Test fun linesWithoutABrushRenderExactlyAsTheRoundPen() {
        val stroke = line(.5f)
        assertTrue(render(stroke).contentEquals(roundPen(stroke)))
    }

    @Test fun aKeptBrushPaintsThroughTheBrushEngineAndDeterministically() {
        val brushed = line(.5f, VectorStrokeBrush.of(pencil(), seed = 11L))
        val first = render(brushed)
        assertTrue("the brush draws", first.any { it ushr 24 > 0 })
        assertTrue("a textured stamp is not the round pen", maxDifference(first, roundPen(brushed)) > 8)
        assertTrue("the same line paints the same pixels", first.contentEquals(render(brushed)))
        assertTrue("a fresh painter paints the same pixels", first.contentEquals(
            pixels(VectorLayerRenderer.render(VectorLayerContent(listOf(brushed)), frame, VectorBrushPainter()))))
    }

    @Test fun theSeedSetsTheLinesRandomness() {
        val a = render(line(.5f, VectorStrokeBrush.of(turnedNib(), seed = 3L)))
        val b = render(line(.5f, VectorStrokeBrush.of(turnedNib(), seed = 4L)))
        assertTrue(a.contentEquals(render(line(.5f, VectorStrokeBrush.of(turnedNib(), seed = 3L)))))
        assertTrue("another seed turns the nib differently", !a.contentEquals(b))
        // Scatter follows the brush's own seed, as it does for raster strokes.
        val sprayed = render(line(.5f, VectorStrokeBrush.of(spray(), seed = 3L)))
        assertTrue(!sprayed.contentEquals(render(line(.5f, VectorStrokeBrush.of(spray().copy(renderSeed = 77), seed = 3L)))))
    }

    @Test fun missingOrWetBrushesFallBackToTheRoundPen() {
        val plain = line(.5f)
        val missing = plain.copy(brush = VectorStrokeBrush.of(pencil(), seed = 2L).copy(preset = null))
        val wet = plain.copy(brush = VectorStrokeBrush.of(wet(), seed = 2L))
        assertTrue(render(missing).contentEquals(roundPen(plain)))
        assertTrue(render(wet).contentEquals(roundPen(plain)))
        assertNull(brushes.reach(missing, frame))
    }

    @Test fun paintBoundsCoverEverySprayedParticle() {
        val sprayed = line(.5f, VectorStrokeBrush.of(spray(), seed = 8L))
        val painted = render(sprayed)
        val bounds = requireNotNull(VectorLayerRenderer.paintBounds(sprayed, frame, brushes))
        val plain = requireNotNull(VectorGeometry.bounds(sprayed, frame))
        assertTrue("spray reaches past the line width", bounds.top < plain[1] && bounds.bottom > plain[3])
        for (y in 0 until frame.height) for (x in 0 until frame.width) {
            if (painted[y * frame.width + x] ushr 24 != 0) assertTrue("($x, $y) outside $bounds", x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom)
        }
    }

    @Test fun regionRerenderOfBrushLinesMatchesAFullRender() {
        val sprayed = line(.45f, VectorStrokeBrush.of(spray(), seed = 21L))
        val pencilLine = line(.55f, VectorStrokeBrush.of(pencil(), seed = 22L))
        val before = VectorLayerContent(listOf(sprayed, pencilLine, line(.7f)))
        val target = VectorLayerRenderer.render(before, frame, brushes)
        // Thinning the pencil line re-renders only where it and the lines reaching it paint.
        val after = before.copy(strokes = listOf(sprayed, pencilLine.copy(diameter = 3f), before.strokes[2]))
        val region = requireNotNull(VectorLayerRenderer.paintBounds(pencilLine, frame, brushes))
        val record = VectorLayerRenderer.rerender(target, after, frame, region, brushes)
        assertNotNull(record)
        assertEquals(0, maxDifference(pixels(target), render(*after.strokes.toTypedArray())))
        target.apply(requireNotNull(record), PixelTileSurface.HistoryDirection.UNDO)
        assertEquals("undo restores the brush pixels", 0, maxDifference(pixels(target), render(*before.strokes.toTypedArray())))
    }

    @Test fun aLiveBrushStrokeMatchesItsReplay() {
        val program = CompiledBrushProgramV5.compile(pencil())
        val pen = VectorBrushPainter.pen(program, 0xFF102030.toInt(), .9f, -1, 12f / frame.pixelsPerUnit)
        assertNotNull("pencils are kept by vector lines", pen.brush)
        val live = PixelTileSurface(frame.width, frame.height)
        val paint = requireNotNull(brushes.paint(live, pen, frame))
        val recorder = RecordingPaintOp(paint.paintOp)
        val session = recorder.begin(PaintOpContext(77L, live.revision, "live")) as PublishablePaintOpSession
        val path = (0..40).map { i ->
            StrokeSample(i.toLong(), DocumentPoint(20f + i * 5f, 100f + (i % 7) * 6f), i * 4_000_000L, .2f + (i % 5) * .2f, .6f, 1.2f)
        }
        path.chunked(6).forEachIndexed { index, batch -> session.apply(PaintBatch(77L, index.toLong(), batch, null, false)) }
        session.finish(PaintBatch.empty(77L, path.chunked(6).size.toLong(), true))
        session.publish().record.close()
        assertEquals(77L, recorder.transactionId)
        val stroke = pen.copy(points = recorder.samples().flatMap { listOf(frame.pageX(it.point.x), frame.pageY(it.point.y), it.pressure) },
            brush = pen.brush?.copy(seed = recorder.transactionId))
        val replay = render(stroke)
        val alive = pixels(live)
        val differing = alive.indices.count { maxDifference(intArrayOf(alive[it]), intArrayOf(replay[it])) > 2 }
        assertTrue("live and replay differ only by rounding ($differing pixels)", differing <= alive.count { it != 0 } / 100)
    }

    @Test fun lineWidthEditsChangeTheBrushDabs() {
        val brush = VectorStrokeBrush.of(pencil(), seed = 5L)
        val wide = render(line(.5f, brush, diameter = 10f))
        val thin = render(line(.5f, brush, diameter = 3f))
        assertTrue(thin.count { it ushr 24 > 0 } < wide.count { it ushr 24 > 0 })
    }

}
