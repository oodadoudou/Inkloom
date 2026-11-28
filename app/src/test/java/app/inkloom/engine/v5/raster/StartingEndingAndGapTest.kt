package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Starting and ending, At least 1 pixel and Adjust brush density by gap, judged by the stroke. */
class StartingEndingAndGapTest {
    private val width = 240

    private fun draw(op: PaintOp, surface: PixelTileSurface, step: Long = 8_000_000L): PixelTileSurface {
        val session = op.begin(PaintOpContext(4L, 0L, "taper")) as PublishablePaintOpSession
        val samples = (0..60).map { i -> StrokeSample(i.toLong(), DocumentPoint(10f + i * (width - 20) / 60f, 32f), i * step, 1f, 0f, 0f) }
        session.apply(PaintBatch(4L, 0L, samples, null, false))
        session.finish(PaintBatch.empty(4L, 1L, true))
        session.publish().record.close()
        return surface
    }

    private fun pen(program: StrokeShapingProgram, onePixel: Boolean = false, step: Long = 8_000_000L): PixelTileSurface {
        val surface = PixelTileSurface(width, 64)
        return draw(StrokeShapingPaintOp(DryInkPaintOp(surface, DryInkDefinition(16f, 0xff000000.toInt(), minimumPressureScale = 1f,
            atLeastOnePixel = onePixel)), program), surface, step)
    }

    private fun column(surface: PixelTileSurface, x: Int) = (0 until 64).count { y -> surface.pixelAt(x, y) ushr 24 > 100 }

    @Test fun `fade thins the stroke from its start over the length and then holds the minimum`() {
        val faded = pen(StrokeShapingProgram(taperMode = TaperLengthMode.FADE, taperEndLength = 80f, taperEndMinimum = .25f))
        assertEquals("full at the start", 16f, column(faded, 12).toFloat(), 1f)
        assertEquals("the minimum after the fade length", 4f, column(faded, 150).toFloat(), 1f)
        assertEquals("held to the end", column(faded, 150), column(faded, 225))
    }

    @Test fun `opacity and density targets fade the ends while size stays`() {
        val program = StrokeShapingProgram(taperStartLength = 50f, taperEndLength = 50f, taperSize = false,
            taperOpacityMinimum = .2f, taperDensityMinimum = 1f)
        val stroke = pen(program)
        assertEquals("size is not a target", column(stroke, 120), column(stroke, 30))
        val tip = stroke.pixelAt(13, 32) ushr 24
        val body = stroke.pixelAt(120, 32) ushr 24
        assertTrue("the tip is fainter than the body: $tip vs $body", tip < body * .6f)
    }

    @Test fun `starting and ending by speed shapes slow strokes less`() {
        val program = StrokeShapingProgram(taperStartLength = 80f, taperStartMinimum = 0f, taperBySpeed = true, fullSpeedPixelsPerMs = 1f)
        val slow = column(pen(program, step = 200_000_000L), 30)
        val fast = column(pen(program, step = 1_000_000L), 30)
        assertTrue("slow $slow is wider near the start than fast $fast", slow > fast + 3)
    }

    @Test fun `at least 1 pixel keeps a tapered line from vanishing`() {
        val program = StrokeShapingProgram(taperEndLength = 120f, taperEndMinimum = 0f)
        fun lastPainted(surface: PixelTileSurface) = (0 until width).last { x -> (0 until 64).any { y -> surface.pixelAt(x, y) ushr 24 > 0 } }
        val plain = lastPainted(pen(program))
        val floored = lastPainted(pen(program, onePixel = true))
        assertTrue("the floored line reaches its end ($floored) past where the plain one vanishes ($plain)", floored >= width - 11 && floored > plain)
    }

    @Test fun `thickness target flattens a stamped tip at the ends`() {
        val tip = BrushTipMask(16, 16, ByteArray(256) { 255.toByte() })
        val surface = PixelTileSurface(width, 64)
        val stamp = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 20f, colorArgb = 0xff000000.toInt(), tips = listOf(tip), spacingRatio = .1f))
        draw(StrokeShapingPaintOp(stamp, StrokeShapingProgram(taperStartLength = 60f, taperSize = false, taperThicknessMinimum = .2f)), surface)
        assertTrue("thin near the start: ${column(surface, 12)} vs ${column(surface, 150)}", column(surface, 12) < column(surface, 150) * .6f)
    }

    @Test fun `adjust density by gap keeps a narrow-gap stroke near the density of a normal one`() {
        val tip = BrushTipMask(16, 16, ByteArray(256) { 255.toByte() })
        fun body(spacing: Float, flow: Float): Int {
            val surface = PixelTileSurface(width, 64)
            draw(StampPaintOp(surface, StampBrushDefinition(diameterPixels = 20f, colorArgb = 0xff000000.toInt(), tips = listOf(tip),
                spacingRatio = spacing, flow = flow)), surface)
            return surface.pixelAt(120, 32) ushr 24
        }
        val normal = body(.15f, .2f)
        val narrowPlain = body(.05f, .2f)
        val narrowAdjusted = body(.05f, (1f - Math.pow(.8, .05 / .15)).toFloat())
        assertTrue("without it the narrow gap builds up: $narrowPlain vs $normal", narrowPlain > normal + 20)
        assertEquals("with it the density stays", normal.toFloat(), narrowAdjusted.toFloat(), 12f)
    }
}
