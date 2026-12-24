package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerPaperTexture
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Outline and watercolour edge follow where an anti-aliased edge really runs, not whole pixels. */
class SubPixelEdgeTest {
    private val size = 96

    /** Paint of [opacity] wherever [inside] holds, anti-aliased by 8 × 8 samples a pixel. */
    private fun shape(opacity: Float = 1f, inside: (Double, Double) -> Boolean) = IntArray(size * size) { index ->
        var hits = 0
        for (sy in 0 until 8) for (sx in 0 until 8) if (inside(index % size + (sx + .5) / 8, index / size + (sy + .5) / 8)) hits++
        (hits / 64f * opacity * 255f + .5f).toInt() shl 24
    }

    private fun distances(pixels: IntArray, outside: Boolean = false) = LayerEffectPixels.distanceToShape(pixels, size, size, outside, 30f)

    /** How far the measured edge is from the true one, over pixels 2–20 px away from it. */
    private fun worst(distance: FloatArray, trueDistance: (Double, Double) -> Double): Double {
        var worst = 0.0
        for (y in 24 until size - 24) for (x in 24 until size - 24) {
            val real = trueDistance(x + .5, y + .5)
            if (real in 2.0..20.0) worst = maxOf(worst, abs(distance[y * size + x] - .5 - real))
        }
        return worst
    }

    @Test fun aSlantedEdgeIsMeasuredToAFractionOfAPixel() {
        for (degrees in listOf(0, 7, 20, 33, 45, 71)) for (shift in listOf(.0, .25, .5, .8)) {
            val nx = cos(Math.toRadians(degrees.toDouble())); val ny = sin(Math.toRadians(degrees.toDouble()))
            fun signed(x: Double, y: Double) = (x - size / 2 - shift) * nx + (y - size / 2) * ny
            val paint = shape { x, y -> signed(x, y) <= 0 }
            assertTrue("$degrees degrees, $shift", worst(distances(paint)) { x, y -> signed(x, y) } < .25)
            assertTrue("inwards, $degrees degrees, $shift", worst(distances(paint, outside = true)) { x, y -> -signed(x, y) } < .25)
        }
    }

    @Test fun aRoundDotGetsARoundOutline() {
        for (radius in listOf(4.0, 9.3)) {
            val paint = shape { x, y -> hypot(x - 48.3, y - 47.6) <= radius }
            assertTrue("radius $radius", worst(distances(paint)) { x, y -> hypot(x - 48.3, y - 47.6) - radius } < .3)
        }
    }

    @Test fun translucentPaintHasTheSameEdgeAsOpaquePaint() {
        val opaque = distances(shape { x, y -> x + y * .4 <= 60 })
        val translucent = distances(shape(.7f) { x, y -> x + y * .4 <= 60 })
        for (i in opaque.indices) assertEquals("pixel $i", opaque[i], translucent[i], .03f)
    }

    @Test fun anOutlineSlidesWithPaintThatMovesByPartOfAPixel() {
        fun ink(shift: Double) = LayerEffectPixels.edge(shape { x, _ -> x <= 40 + shift }, size, size, 5f, 0xFF000000.toInt())
            .let { row -> (0 until size).sumOf { row[48 * size + it] ushr 24 } / 255.0 }
        val start = ink(.0)
        for (shift in listOf(.25, .5, .75, 1.0)) assertEquals("$shift px", shift, ink(shift) - start, .06)
    }

    @Test fun hardEdgedPaintKeepsItsOutline() {
        val dot = IntArray(size * size).also { for (y in 40..43) for (x in 40..43) it[y * size + x] = 0xFF000000.toInt() }
        val distance = distances(dot)
        for (y in 0 until size) for (x in 0 until size) {
            val real = hypot((x - x.coerceIn(40, 43)).toDouble(), (y - y.coerceIn(40, 43)).toDouble())
            if (real <= 30) assertEquals("($x, $y)", real, distance[y * size + x].toDouble(), 1e-4)
        }
    }

    @Test fun aSoftSlantedEdgeIsTheSameWorkedOutTileByTile() {
        val paint = shape(.8f) { x, y -> hypot(x - 50.2, y - 45.7) <= 30.4 && x + y * 1.7 > 80 }
        val surface = PixelTileSurface(size, size, tileSize = 64).also { surface ->
            surface.beginWrite("shape").run { for (i in paint.indices) if (paint[i] != 0) setPixel(i % size, i / size, paint[i]); commit().close() }
        }
        val whole = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, size, size))
        for (border in listOf(LayerBorderEffect.Edge(4.4f, 0xFF3366CC), LayerBorderEffect.Watercolor(7.3f, .7f, .6f, 3f, vivid = true))) {
            val effects = PixelLayerEffects(border = border, paper = LayerPaperTexture(.4f, 130f, granulation = .8f))
            val expected = LayerEffectPixels.apply(whole, size, size, 0, 0, effects)
            val input = PixelLayerProjectionInput("ink", surface.snapshot()); val tiles = LayerEffectTiles()
            for (key in surface.snapshot().tileKeys) {
                val pixels = tiles.rgba8(input, effects, key)
                val columns = minOf(64, size - key.column * 64)
                for (y in 0 until minOf(64, size - key.row * 64)) {
                    val start = (key.row * 64 + y) * size + key.column * 64
                    assertArrayEquals("tile $key row $y", expected.copyOfRange(start, start + columns), pixels.copyOfRange(y * 64, y * 64 + columns))
                }
            }
        }
    }
}
