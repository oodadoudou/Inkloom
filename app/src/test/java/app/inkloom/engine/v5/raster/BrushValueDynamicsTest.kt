package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.InputDynamics
import app.inkloom.brushpresetv5.TipOrder
import app.inkloom.document.BrushAntiAlias
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.ChannelScales
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.stroke.StrokeShaper
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dynamics on thickness, gap and colour jitter, Direction of thickness, the new repeat methods and wet anti-aliasing, judged by the stroke. */
class BrushValueDynamicsTest {
    private val square = BrushTipMask(16, 16, ByteArray(256) { 255.toByte() })

    private fun stroke(op: PaintOp, surface: PixelTileSurface, samples: List<StrokeSample>) {
        val session = op.begin(PaintOpContext(3L, surface.revision, "dynamics")) as PublishablePaintOpSession
        session.apply(PaintBatch(3L, 0L, samples, null, false))
        session.finish(PaintBatch.empty(3L, 1L, true))
        session.publish().record.close()
    }

    private fun line(pressure: Float = 1f, channels: ChannelScales = ChannelScales.NONE, thickness: Float = 1f) =
        (0..40).map { i -> StrokeSample(i.toLong(), DocumentPoint(20f + i * 5f, 40f), i * 8_000_000L, pressure, 0f, 0f,
            thicknessScale = thickness, channels = channels) }

    private fun column(surface: PixelTileSurface, x: Int) = (0 until surface.logicalHeight).count { y -> surface.pixelAt(x, y) ushr 24 > 100 }
    private fun row(surface: PixelTileSurface, y: Int) = (0 until surface.logicalWidth).count { x -> surface.pixelAt(x, y) ushr 24 > 100 }

    /** Painted runs along the stroke's centre line: one per separate dab. */
    private fun islands(surface: PixelTileSurface): Int =
        (1 until surface.logicalWidth).count { x -> surface.pixelAt(x, 40) ushr 24 > 100 && surface.pixelAt(x - 1, 40) ushr 24 <= 100 }

    @Test fun `thickness and its dynamics thin the tip along the direction the brush sets`() {
        fun drawn(vertical: Boolean, thickness: Float): PixelTileSurface = PixelTileSurface(240, 80).also {
            stroke(StampPaintOp(it, StampBrushDefinition(diameterPixels = 20f, colorArgb = 0xff000000.toInt(), tips = listOf(square),
                spacingRatio = 2f, roundness = .5f, thicknessVertical = vertical)), it, line(thickness = thickness).take(1))
        }
        val vertical = drawn(vertical = true, thickness = 1f)
        val horizontal = drawn(vertical = false, thickness = 1f)
        assertTrue("vertical thins the height: ${column(vertical, 20)}", column(vertical, 20) in 9..11)
        assertTrue("horizontal thins the width: ${row(horizontal, 40)} wide, ${column(horizontal, 20)} tall",
            row(horizontal, 40) in 9..11 && column(horizontal, 20) >= 19)
        assertTrue("a thickness factor from dynamics thins it further", column(drawn(vertical = true, thickness = .5f), 20) in 4..6)
    }

    @Test fun `gap dynamics put dabs closer under light pressure`() {
        fun dabs(gap: Float) = PixelTileSurface(240, 80).also {
            stroke(StampPaintOp(it, StampBrushDefinition(diameterPixels = 6f, colorArgb = 0xff000000.toInt(), tips = listOf(square),
                spacingRatio = 4f)), it, line(channels = ChannelScales(gap = gap)))
        }.let(::islands)
        assertTrue("half the gap gives more dabs: ${dabs(.5f)} vs ${dabs(1f)}", dabs(.5f) > dabs(1f) * 1.6f)
    }

    @Test fun `the shaper turns pressure tilt and random into each value's factor`() {
        val program = StrokeShapingProgram(channels = StrokeShapingProgram.ChannelInputs(
            gap = InputDynamics(pressureEnabled = true, pressureMinimum = .2f),
            hue = InputDynamics(tiltEnabled = true, tiltMinimum = 0f),
            textureDensity = InputDynamics(randomEnabled = true, randomMinimum = .5f)))
        val shaper = StrokeShaper(program)
        val sample = shaper.next(StrokeSample(1L, DocumentPoint(0f, 0f), 0L, .5f, 0f, 0f))
        assertEquals(.6f, sample.channels.gap, 1e-4f)
        assertEquals("upright pen: hue jitter at its minimum", 0f, sample.channels.hue, 1e-4f)
        assertTrue(sample.channels.textureDensity in .5f..1f)
    }

    @Test fun `a value follows its pressure graph`() {
        val falling = listOf(app.inkloom.document.BrushCurvePoint(0f, 1f), app.inkloom.document.BrushCurvePoint(1f, 0f))
        val shaper = StrokeShaper(StrokeShapingProgram(channels = StrokeShapingProgram.ChannelInputs(
            textureDensity = InputDynamics(pressureEnabled = true, pressureMinimum = 0f, pressureCurve = falling))))
        assertEquals(.2f, shaper.next(StrokeSample(1L, DocumentPoint(0f, 0f), 0L, .8f, 0f, 0f)).channels.textureDensity, 1e-4f)
    }

    @Test fun `colour jitter dynamics at their minimum leave every dab the same colour`() {
        fun colours(hue: Float) = PixelTileSurface(240, 80).also {
            stroke(StampPaintOp(it, StampBrushDefinition(diameterPixels = 6f, colorArgb = 0xffff0000.toInt(), tips = listOf(square),
                spacingRatio = 3f, hueJitterDegrees = 120f)), it, line(channels = ChannelScales(hue = hue)))
        }.let { surface -> (20..220).map { x -> surface.pixelAt(x, 40) }.filter { it ushr 24 == 255 }.toSet() }
        assertEquals(1, colours(0f).size)
        assertTrue(colours(1f).size > 3)
    }

    @Test fun `one time only and one random cycle draw each tip once, then stop`() {
        listOf(TipOrder.ONCE, TipOrder.RANDOM_CYCLE).forEach { order ->
            val surface = PixelTileSurface(240, 80)
            stroke(StampPaintOp(surface, StampBrushDefinition(diameterPixels = 6f, colorArgb = 0xff000000.toInt(),
                tips = listOf(square, square, square), spacingRatio = 4f, tipOrder = order)), surface, line())
            assertEquals("$order", 3, islands(surface))
        }
        assertTrue("Reverse flips on its way back", StampPaintOp.returning(TipOrder.PING_PONG, 3, 3) && !StampPaintOp.returning(TipOrder.PING_PONG, 1, 3))
    }

    @Test fun `wet brushes follow the anti-aliasing row`() {
        fun alphas(mode: Int) = PixelTileSurface(120, 80).also {
            stroke(WetPaintOp(it, WetPaintDefinition(diameterPixels = 9.3f, colorArgb = 0xff000000.toInt(), hardness = .6f, dilution = 0f, charge = 1f, attack = 1f, antiAlias = mode)),
                it, line().take(8))
        }.let { surface -> (0 until 120).flatMap { x -> (0 until 80).map { y -> surface.pixelAt(x, y) ushr 24 } } }
        assertTrue("None leaves no half pixels", alphas(BrushAntiAlias.NONE).all { it == 0 || it >= 250 })
        assertTrue(alphas(BrushAntiAlias.MEDIUM).any { it in 5..245 })
    }
}
