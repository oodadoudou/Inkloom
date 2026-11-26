package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * CSP Filter > Correct line > Remove dust. Ink specks, and with [RasterImageFilter.Effect.RemoveDust.holes]
 * paper holes in ink, whose bounds fit in a square of the dust size take the colour around them.
 * Paper is transparent or near-white, so a speck on a white scan turns white and one on a
 * transparent layer turns transparent.
 *
 * Each tile labels the connected areas of a region one dust size wider on every side. An area
 * that reaches the region's edge is bigger than dust, so every tile judges an area the same way
 * and tile edges never show.
 */
internal object RasterDustFilter {
    fun apply(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect.RemoveDust, selection: MaskTileSurfaceSnapshot?,
              cancelled: () -> Boolean): PixelTileSurface {
        val passes = (if (effect.specks) 1 else 0) + (if (effect.holes) 1 else 0)
        // Filling holes after removing specks can see one speck's worth further.
        val reach = (effect.size + 1) * passes.coerceAtLeast(1) + 1
        return RasterEffectFilter.render(source, selection, RasterEffectFilter.haloKeys(source, 0), cancelled) { left, top, w, h, out ->
            val rw = w + reach * 2; val rh = h + reach * 2
            val rgba = RasterEffectFilter.region(source, left - reach, top - reach, rw, rh).rgba
            if (effect.specks) clean(rgba, rw, rh, effect.size, ink = true)
            if (effect.holes) clean(rgba, rw, rh, effect.size, ink = false)
            for (y in 0 until h) rgba.copyInto(out, y * w * 4, ((y + reach) * rw + reach) * 4, ((y + reach) * rw + reach + w) * 4)
        }
    }

    /**
     * Replaces, in place, every small area of ink ([ink]) or of paper with the mean colour of the
     * pixels bordering it. Ink joins on 8 neighbours and paper on 4, so a diagonal line still
     * closes a hole.
     */
    fun clean(rgba: FloatArray, width: Int, height: Int, size: Int, ink: Boolean) {
        val count = width * height
        val wanted = BooleanArray(count) { isPaper(rgba, it) != ink }
        val seen = BooleanArray(count)
        val members = IntArray(count)
        for (start in 0 until count) {
            if (!wanted[start] || seen[start]) continue
            var found = 0; var head = 0
            members[found++] = start; seen[start] = true
            var minX = start % width; var maxX = minX; var minY = start / width; var maxY = minY
            var edge = false
            while (head < found) {
                val at = members[head++]
                val x = at % width; val y = at / width
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) edge = true
                minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    if ((dx == 0 && dy == 0) || (!ink && dx != 0 && dy != 0)) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val next = ny * width + nx
                    if (wanted[next] && !seen[next]) { seen[next] = true; members[found++] = next }
                }
            }
            if (edge || maxX - minX + 1 > size || maxY - minY + 1 > size) continue
            fillWithSurroundings(rgba, width, height, members, found, wanted)
        }
    }

    private fun fillWithSurroundings(rgba: FloatArray, width: Int, height: Int, members: IntArray, count: Int, wanted: BooleanArray) {
        // Premultiplied mean of the 4-neighbours outside the area, each counted once per contact.
        var r = 0f; var g = 0f; var b = 0f; var a = 0f; var n = 0
        for (i in 0 until count) {
            val at = members[i]; val x = at % width; val y = at / width
            for ((dx, dy) in NEIGHBOURS) {
                val nx = x + dx; val ny = y + dy
                if (nx !in 0 until width || ny !in 0 until height) continue
                val next = ny * width + nx
                if (wanted[next]) continue
                val alpha = rgba[next * 4 + 3]
                r += rgba[next * 4] * alpha; g += rgba[next * 4 + 1] * alpha; b += rgba[next * 4 + 2] * alpha; a += alpha; n++
            }
        }
        val alpha = if (n == 0) 0f else a / n
        for (i in 0 until count) {
            val o = members[i] * 4
            if (alpha <= 0f) { rgba[o] = 0f; rgba[o + 1] = 0f; rgba[o + 2] = 0f; rgba[o + 3] = 0f; continue }
            rgba[o] = r / a; rgba[o + 1] = g / a; rgba[o + 2] = b / a; rgba[o + 3] = alpha
        }
    }

    /** Transparent, or so light that it reads as white paper. */
    private fun isPaper(rgba: FloatArray, at: Int): Boolean {
        val o = at * 4
        return rgba[o + 3] < PAPER_ALPHA || minOf(rgba[o], rgba[o + 1], rgba[o + 2]) >= PAPER_WHITE
    }

    private val NEIGHBOURS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private const val PAPER_ALPHA = .03f
    private const val PAPER_WHITE = .9f
    const val MAX_SIZE = 50
}
