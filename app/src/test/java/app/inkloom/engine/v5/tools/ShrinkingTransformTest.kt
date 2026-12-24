package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.LinearRgba
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A picture made smaller keeps all its thin lines: one-pixel lines, 37 px apart, whatever the way it is shrunk. */
class ShrinkingTransformTest {
    private val size = 1024
    private val gap = 37

    private fun lines(format: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888) = PixelTileSurface(size, size, pixelFormat = format).apply {
        beginWrite("lines").use { write ->
            for (y in 0 until size) for (x in gap until size step gap) {
                if (format.isHighPrecision) write.setLinearPixel(x, y, LinearRgba(0f, 0f, 0f, 1f)) else write.setPixel(x, y, 0xff000000.toInt())
            }
            write.commit().close()
        }
    }
    private val everything = MaskTileSurface(size, size, initialDefaultAlpha = 255).snapshot()

    /** How much of each line is left along row [y], as a share of a whole pixel. */
    private fun ink(surface: PixelTileSurface, y: Int, scale: Float, left: Float): List<Float> =
        (gap until size step gap).map { line ->
            val at = left + (line + .5f) * scale
            val reach = gap * scale / 2
            ((at - reach).toInt()..(at + reach).toInt()).filter { it in 0 until surface.logicalWidth }.sumOf { x ->
                if (surface.pixelFormat.isHighPrecision) surface.linearPixelAt(x, y).alpha.toDouble() else (surface.pixelAt(x, y) ushr 24) / 255.0
            }.toFloat()
        }.dropLast(1)

    private fun assertWhole(name: String, ink: List<Float>, scale: Float) =
        assertTrue("$name: the lines keep ${ink.min()}..${ink.max()} of $scale", ink.min() > scale * .4f && ink.max() < scale * 1.8f)

    @Test fun aScaledSelectionKeepsEveryLine() {
        for (format in PixelTileFormat.entries) for (interpolation in listOf(SelectionInterpolation.BILINEAR, SelectionInterpolation.BICUBIC, SelectionInterpolation.LANCZOS3))
            for (scale in listOf(.6f, 1 / 3f, .25f, .11f)) {
                val surface = lines(format)
                RasterSelectionTransformSession(surface, everything).use { session ->
                    val result = session.update(SelectionAffineTransform(0f, 0f, scaleX = scale, scaleY = scale), interpolation)
                    assertWhole("$format $interpolation", ink(surface, (size * scale / 2).toInt(), scale, 0f), scale)
                    val half = (size * scale / 2).toInt()
                    assertEquals("the selection shrinks with it", 255, result.selection.alphaAt(half, half))
                    assertEquals(0, result.selection.alphaAt((size * scale).toInt() + 4, half))
                }
            }
    }

    @Test fun squashedOneWayThePictureStaysSharpTheOther() {
        val surface = lines()
        RasterSelectionTransformSession(surface, everything).use { session ->
            session.update(SelectionAffineTransform(0f, 0f, scaleX = 1f, scaleY = .2f), SelectionInterpolation.BILINEAR)
            assertEquals(255, surface.pixelAt(gap, 100) ushr 24)
            assertEquals(0, surface.pixelAt(gap + 1, 100) ushr 24)
        }
    }

    @Test fun perspectiveAndMeshKeepEveryLineToo() {
        val small = size / 3f
        val corners = listOf(0f to 0f, small to 0f, small to small, 0f to small)
        val mesh = (0..3).flatMap { y -> (0..3).map { x -> small * x / 3 to small * y / 3 } }
        val end = size.toFloat()
        for ((name, transform) in listOf("perspective" to SelectionProjectiveMapping(0f, 0f, end, end, corners), "mesh" to SelectionMeshMapping(0f, 0f, end, end, mesh))) {
            val surface = lines()
            RasterSelectionTransformSession(surface, everything).use { session ->
                session.update(transform, SelectionInterpolation.BILINEAR)
                assertWhole(name, ink(surface, 170, 1 / 3f, 0f), 1 / 3f)
            }
        }
    }

    @Test fun aSmallerCanvasKeepsEveryLine() {
        for (interpolation in listOf(PixelInterpolation.SMOOTH, PixelInterpolation.CLEAR, PixelInterpolation.HIGH_ACCURACY)) for (scale in listOf(.6f, .3f, .1f)) {
            val side = (size * scale).toInt()
            val exact = side / size.toFloat()
            val smaller = PixelSurfaceResampling.resample(lines().snapshot(), side, side, exact, exact, interpolation = interpolation)
            val ink = ink(smaller, side / 2, exact, 0f)
            assertTrue("$interpolation $scale: ${ink.min()}..${ink.max()}", ink.min() > exact * .7f && ink.max() < exact * 1.35f)
        }
    }

    @Test fun aBentMeshOfABigPictureIsRoundNotEdged() {
        val big = 4000f
        // The picture bent round a quarter of a circle.
        val nodes = (0..3).flatMap { y -> (0..3).map { x ->
            val angle = Math.PI / 2 * x / 3; val radius = 3000 - y * 700
            (2000 + radius * sin(angle)).toFloat() to (3500 - radius * cos(angle)).toFloat()
        } }
        val started = System.nanoTime()
        val mapping = SelectionMeshMapping(0f, 0f, big, big, nodes)
        println("mesh built in ${(System.nanoTime() - started) / 1_000_000} ms")
        // Between two vertices of the sheet the picture lies on the straight line; the curve is where the mapping itself says.
        var worst = 0f
        for (at in 1 until 1000) {
            val place = big * at / 1000
            val drawn = mapping.forward(place, 1f)
            val back = mapping.inverse(drawn.first, drawn.second)
            if (back.first > -1e9f) worst = maxOf(worst, hypot(back.first - place, back.second - 1f))
        }
        assertTrue("the drawn picture strays $worst px from the curve", worst < 1.5f)
        assertTrue(abs(mapping.forward(0f, 0f).first - 2000f) < .1f)
    }
}
