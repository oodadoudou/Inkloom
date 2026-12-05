package app.inkloom.engine.v5.fill

import android.graphics.Bitmap
import android.graphics.Color
import app.inkloom.document.FloodFill
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.hypot

/** The bucket in page pixels gives the full-resolution fill's own result, band by band. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class PageFillTest {
    /** A page of ink rings with soft edges, a half-transparent wash and a gap, drawn by [colourAt]. */
    private fun colourAt(x: Int, y: Int): Int {
        val ring = abs(hypot(x - 150.0, y - 330.0) - 120.0)
        if (ring < 2.5) {
            val ink = ((1.0 - (ring - 1.0).coerceAtLeast(0.0) / 1.5) * 255).toInt().coerceIn(0, 255)
            return Color.argb(255, 255 - ink, 255 - ink, 255 - ink)
        }
        if (x in 200..280 && y in 500..640) return Color.argb(110, 40, 90, 200)
        if (y == 260 && x in 20..140) return Color.BLACK
        return Color.WHITE
    }

    private fun renderer(width: Int, colour: (Int, Int) -> Int) = PageFill.Renderer { band, top ->
        val row = IntArray(width)
        for (y in 0 until band.height) {
            for (x in 0 until width) row[x] = colour(x, top + y)
            band.setPixels(row, 0, width, 0, y, width, 1)
        }
        true
    }

    private fun page(width: Int, height: Int, left: Int = 0, top: Int = 0, colour: (Int, Int) -> Int): Bitmap =
        Bitmap.createBitmap(IntArray(width * height) { colour(left + it % width, top + it / width) }, width, height, Bitmap.Config.ARGB_8888)

    /** The full-resolution fill's alpha over the whole [source], as the native fill computes it. */
    private fun reference(source: Bitmap, x: Int, y: Int, tolerance: Int, target: Int?, antiAlias: Boolean): IntArray {
        val result = FloodFill.fill(source, x, y, tolerance, targetColor = target, antiAlias = antiAlias)
        val alpha = IntArray(source.width * source.height)
        if (!result.isEmpty) {
            val pixels = IntArray(result.width * result.height)
            result.mask.getPixels(pixels, 0, result.width, 0, 0, result.width, result.height)
            for (row in 0 until result.height) for (column in 0 until result.width)
                alpha[(result.top + row) * source.width + result.left + column] = pixels[row * result.width + column] ushr 24
        }
        result.mask.recycle()
        return alpha
    }

    @Test fun aSmallPageFillsExactlyAsTheFullResolutionFill() {
        val width = 300; val height = 700
        val source = page(width, height, colour = ::colourAt)
        val cases = listOf(
            Triple(150 to 330, 20, null), Triple(150 to 330, 0, null), Triple(10 to 10, 60, null),
            Triple(240 to 560, 30, null), Triple(10 to 10, 200, null), Triple(10 to 680, 40, Color.WHITE),
        )
        for ((seed, tolerance, target) in cases) for (antiAlias in listOf(true, false)) {
            val expected = reference(source, seed.first, seed.second, tolerance, target, antiAlias)
            if (antiAlias && seed == 150 to 330 && tolerance == 20) assert(expected.any { it in 1..254 }) { "the ring's soft edge is part of the case" }
            val mask = PageFill.coverage(width, height, listOf(PageFill.seed(seed.first, seed.second)), tolerance, target, antiAlias,
                render = renderer(width, ::colourAt))
            val actual = IntArray(width * height) { mask?.alphaAt(it % width, it / width) ?: 0 }
            assertEquals("seed $seed tolerance $tolerance anti-alias $antiAlias", expected.toList(), actual.toList())
        }
    }

    @Test fun aLargePagesFillMatchesTheFullResolutionFillOnARegion() {
        val size = 4096
        // A one-pixel ring a 1600 px sample of this page would lose.
        fun colour(x: Int, y: Int) = if (abs(hypot(x - 2000.0, y - 2100.0) - 150.0) < .75) Color.BLACK else Color.WHITE
        val mask = requireNotNull(PageFill.coverage(size, size, listOf(PageFill.seed(2000, 2100)), 20, null, true, render = renderer(size, ::colour)))
        val left = 1800; val top = 1900; val regionSize = 400
        val expected = reference(page(regionSize, regionSize, left, top, ::colour), 200, 200, 20, null, true)
        val actual = IntArray(regionSize * regionSize) { mask.alphaAt(left + it % regionSize, top + it / regionSize) }
        assertEquals(expected.toList(), actual.toList())
        val snapshot = mask.snapshot()
        snapshot.tileInfo.forEach { tile ->
            val x = tile.key.column * snapshot.tileSize; val y = tile.key.row * snapshot.tileSize
            assert(x + snapshot.tileSize > left && x < left + regionSize && y + snapshot.tileSize > top && y < top + regionSize) {
                "fill outside the ring at tile $x, $y"
            }
        }
    }

    @Test fun withConnectedPixelsOnlyOffEveryPixelOfTheColourFillsAsTheFullResolutionFill() {
        val width = 300; val height = 700
        val source = page(width, height, colour = ::colourAt)
        for ((seed, tolerance) in listOf((10 to 10) to 20, (150 to 330) to 60, (240 to 560) to 30)) {
            val result = FloodFill.fill(source, seed.first, seed.second, tolerance, connectedOnly = false)
            val expected = IntArray(width * height)
            val pixels = IntArray(result.width * result.height)
            result.mask.getPixels(pixels, 0, result.width, 0, 0, result.width, result.height)
            for (row in 0 until result.height) for (column in 0 until result.width)
                expected[(result.top + row) * width + result.left + column] = pixels[row * result.width + column] ushr 24
            val mask = PageFill.coverage(width, height, listOf(PageFill.seed(seed.first, seed.second)), tolerance, null, antiAlias = true,
                connectedOnly = false, render = renderer(width, ::colourAt))
            assertEquals("seed $seed", expected.toList(), IntArray(width * height) { mask?.alphaAt(it % width, it / width) ?: 0 }.toList())
        }
    }
}
