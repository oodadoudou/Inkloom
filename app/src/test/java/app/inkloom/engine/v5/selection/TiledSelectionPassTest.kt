package app.inkloom.engine.v5.selection

import android.graphics.Bitmap
import android.graphics.Color
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.tools.NativeRasterOps
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Grow, shrink, the marching-ants boundary and a blur (as feathering runs) work a selection tile by
 * tile, skipping tiles with one alpha all around them, in blocks far smaller than the page. Each
 * gives exactly what the same operation gives on one page-sized alpha.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TiledSelectionPassTest {
    private val width = 1600
    private val height = 1200
    private val smallBlocks = 600L * 600L

    /** Most of the page, with round holes, a notch at the top edge and a thin line: whole tiles inside and out. */
    private fun pageAlpha(): IntArray = IntArray(width * height) { index ->
        val x = index % width; val y = index / width
        val hole = listOf(Triple(700, 600, 260), Triple(1300, 300, 90), Triple(300, 0, 120)).any { (cx, cy, r) ->
            (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r
        } || (x in 100..1500 && y in 1000..1001)
        if (hole) 0 else 255
    }

    private fun bitmapOf(alpha: IntArray) = Bitmap.createBitmap(IntArray(alpha.size) { (alpha[it] shl 24) or 0xffffff }, width, height, Bitmap.Config.ARGB_8888)

    private fun alphaOf(bitmap: Bitmap): IntArray = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
        .let { pixels -> IntArray(pixels.size) { pixels[it] ushr 24 } }

    private fun alphaOf(mask: SparseAlphaMask?): IntArray = mask?.surface?.snapshot()?.copyAlpha(PixelRect(0, 0, width, height))
        ?.let { bytes -> IntArray(bytes.size) { bytes[it].toInt() and 0xff } } ?: IntArray(width * height)

    private fun masks(): List<Pair<String, IntArray>> = pageAlpha().let { alpha -> listOf("selection" to alpha, "inverted" to IntArray(alpha.size) { 255 - alpha[it] }) }

    private fun maskOf(alpha: IntArray) = requireNotNull(SparseAlphaMask.fromBitmapRegion(bitmapOf(alpha), 0, 0, width, height))

    private fun assertSame(message: String, expected: IntArray, actual: IntArray, border: Int = 0) {
        var differing = 0
        for (y in border until height - border) for (x in border until width - border) if (expected[y * width + x] != actual[y * width + x]) differing++
        assertEquals("$message: pixels differ", 0, differing)
    }

    @Test fun growAndShrinkMatchThePageSizedResult() {
        for ((name, alpha) in masks()) {
            val mask = maskOf(alpha)
            for (dilate in listOf(true, false)) for (shape in listOf(-1, NativeRasterOps.MORPH_ROUND, NativeRasterOps.MORPH_SQUARE)) for (radius in listOf(1, 9, 40)) {
                val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                NativeRasterOps.morphAlpha(bitmapOf(alpha), page, radius, dilate, shape)
                assertSame("$name dilate=$dilate shape=$shape radius=$radius", alphaOf(page),
                    alphaOf(mask.morphed(radius, dilate, shape, workPixels = smallBlocks)))
            }
        }
    }

    @Test fun theBoundaryMatchesThePageSizedResult() {
        for ((name, alpha) in masks()) {
            val page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            NativeRasterOps.boundaryAlpha(bitmapOf(alpha), page)
            assertSame("$name boundary", alphaOf(page), alphaOf(maskOf(alpha).boundary()))
        }
    }

    @Test fun aBlurMatchesThePageSizedResult() {
        for ((name, alpha) in masks()) for (radius in listOf(2, 17)) {
            val expected = alphaOf(boxBlur(bitmapOf(alpha), radius))
            val tiled = alphaOf(maskOf(alpha).filtered(radius, "test blur", smallBlocks) { boxBlur(it, radius) })
            // An inverted selection is blurred near its tiles only, so the page edge far from them is not faded there.
            assertSame("$name blur $radius", expected, tiled, border = if (name == "inverted") radius else 0)
        }
    }

    /** A (2r+1)² mean of alpha, with nothing beyond the bitmap's edge, as a page-edge-fading blur. */
    private fun boxBlur(source: Bitmap, radius: Int): Bitmap {
        val w = source.width; val h = source.height
        val pixels = IntArray(w * h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
        val sums = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += pixels[y * w + x] ushr 24
                sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row
            }
        }
        val area = (2 * radius + 1L) * (2 * radius + 1L)
        val out = IntArray(w * h) { index ->
            val x = index % w; val y = index / w
            val left = maxOf(0, x - radius); val right = minOf(w, x + radius + 1)
            val top = maxOf(0, y - radius); val bottom = minOf(h, y + radius + 1)
            val total = sums[bottom * (w + 1) + right] - sums[top * (w + 1) + right] - sums[bottom * (w + 1) + left] + sums[top * (w + 1) + left]
            (((total + area / 2) / area).toInt() shl 24) or (Color.WHITE and 0xffffff)
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
