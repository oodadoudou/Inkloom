package app.inkloom.engine.v5.surface

import android.graphics.Color
import app.inkloom.engine.v5.fill.PageFill
import app.inkloom.engine.v5.tools.RasterSelectionTransformSession
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import app.inkloom.engine.v5.tools.SelectionInterpolation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot

/** Moving a soft selection takes each pixel by its coverage and leaves the rest behind exactly. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SoftSelectionMoveTest {
    private val width = 160
    private val height = 96
    private val page = PixelRect(0, 0, width, height)

    /** A thick red stroke whose edge fades out over four pixels, as a soft pen draws it. */
    private fun stroke(): PixelTileSurface = PixelTileSurface(width, height, 64).apply {
        beginWrite("stroke").use { write ->
            for (y in 0 until height) for (x in 0 until width) {
                val distance = segmentDistance(x + .5, y + .5, 20.0, 30.0, 60.0, 60.0)
                val alpha = ((1.0 - (distance - 10.0) / 4.0).coerceIn(0.0, 1.0) * 255).toInt()
                if (alpha > 0) write.setPixel(x, y, premultiplied(alpha, 230, 30, 40))
            }
            write.commit().close()
        }
    }

    private fun segmentDistance(x: Double, y: Double, x0: Double, y0: Double, x1: Double, y1: Double): Double {
        val dx = x1 - x0; val dy = y1 - y0
        val t = (((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        return hypot(x - x0 - t * dx, y - y0 - t * dy)
    }

    private fun premultiplied(alpha: Int, red: Int, green: Int, blue: Int) =
        (alpha shl 24) or ((red * alpha + 127) / 255 shl 16) or ((green * alpha + 127) / 255 shl 8) or ((blue * alpha + 127) / 255)

    private fun straight(color: Int): Int {
        val alpha = color ushr 24
        if (alpha == 0) return 0
        fun channel(shift: Int) = ((color ushr shift and 255) * 255 + alpha / 2) / alpha
        return Color.argb(alpha, channel(16).coerceAtMost(255), channel(8).coerceAtMost(255), channel(0).coerceAtMost(255))
    }

    /** The magic wand in colour mode with anti-aliasing, clicked in the middle of the stroke. */
    private fun wand(surface: PixelTileSurface, tolerance: Int): MaskTileSurfaceSnapshot {
        val pixels = surface.snapshot().copyPremultipliedPixels(page)
        val mask = requireNotNull(PageFill.coverage(width, height, listOf(PageFill.seed(40, 45)), tolerance, null, antiAlias = true,
            tileSize = MaskTileSurface.SELECTION_TILE_SIZE, render = PageFill.Renderer { band, top ->
                val row = IntArray(width)
                for (y in 0 until band.height) {
                    for (x in 0 until width) row[x] = if (top + y < height) straight(pixels[(top + y) * width + x]) else 0
                    band.setPixels(row, 0, width, 0, y, width, 1)
                }
                true
            }))
        return mask.snapshot()
    }

    /** A selection whose edge fades over many pixels, so every coverage value turns up. */
    private fun feathered(): MaskTileSurfaceSnapshot = MaskTileSurface(width, height, MaskTileSurface.SELECTION_TILE_SIZE).apply {
        beginWrite("feather").use { write ->
            for (y in 0 until height) for (x in 0 until width) {
                val alpha = ((80.0 - x) * 255 / 70).toInt().coerceIn(0, 255)
                if (alpha > 0) write.setAlpha(x, y, alpha)
            }
            write.commit().close()
        }
    }.snapshot()

    private fun assertOldPlusNewIsTheOriginal(selection: MaskTileSurfaceSnapshot, label: String) {
        val partial = (0 until width * height).count { selection.alphaAt(it % width, it / width) in 1..254 }
        assertTrue("$label: the selection has a soft edge", partial > 0)
        for (interpolation in SelectionInterpolation.entries) {
            val surface = stroke()
            val before = surface.snapshot().copyPremultipliedPixels(page)
            RasterSelectionTransformSession(surface, selection).use { session ->
                session.update(SelectionAffineTransform(40f, 45f, translateX = 80f), interpolation)
                requireNotNull(session.commit()).transactionRecord?.close()
            }
            val after = surface.snapshot().copyPremultipliedPixels(page)
            for (y in 0 until height) for (x in 0 until 80) {
                val original = before[y * width + x]
                val left = after[y * width + x]
                val moved = after[y * width + x + 80]
                for (shift in intArrayOf(24, 16, 8, 0)) assertEquals("$label $interpolation ($x, $y) channel $shift",
                    original ushr shift and 255, (left ushr shift and 255) + (moved ushr shift and 255))
            }
        }
    }

    @Test fun aWandSelectionOfAnAntiAliasedStrokeMovesWithoutLosingOrAddingAnything() {
        assertOldPlusNewIsTheOriginal(wand(stroke(), 64), "wand ±64")
        assertOldPlusNewIsTheOriginal(wand(stroke(), 200), "wand ±200")
    }

    @Test fun aFeatheredSelectionMovesWithoutLosingOrAddingAnything() {
        assertOldPlusNewIsTheOriginal(feathered(), "feather")
    }
}
