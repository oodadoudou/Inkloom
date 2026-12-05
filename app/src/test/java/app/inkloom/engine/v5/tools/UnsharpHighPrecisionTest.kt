package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.LinearRgba
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unsharp Mask on a high-precision page must not turn soft ink edges into negative colour (a dark ring when composited). */
class UnsharpHighPrecisionTest {
    @Test fun unsharpMaskKeepsSoftEdgesOfLightInkFromGoingNegative() {
        val source = PixelTileSurface(48, 32, pixelFormat = PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16).apply {
            beginWrite("white ink with a soft edge").use { w ->
                for (y in 8 until 24) {
                    for (x in 10 until 20) w.setLinearPixel(x, y, LinearRgba(1f, 1f, 1f, 1f))
                    w.setLinearPixel(20, y, LinearRgba(1f, 1f, 1f, .3f))
                    w.setLinearPixel(21, y, LinearRgba(1f, 1f, 1f, .1f))
                }
                w.commit().close()
            }
        }.snapshot()
        val sharpened = RasterImageFilter.apply(source, RasterImageFilter.Effect.UnsharpMask(sigma = 2f, amount = 2f)).snapshot()
        val negative = (0 until 32).flatMap { y -> (0 until 48).map { x -> x to y } }.filter { (x, y) ->
            val p = sharpened.linearPixelAt(x, y)
            p.red < 0f || p.green < 0f || p.blue < 0f
        }
        assertTrue("negative colour at $negative", negative.isEmpty())
    }
}
