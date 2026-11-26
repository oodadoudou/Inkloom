package app.inkloom.pixel

import kotlin.math.abs
import kotlin.math.roundToInt

enum class PixelShape { SQUARE, ROUND }

/** Pure pixel operations on ARGB arrays. A null selection mask means "everywhere". */
object PixelOps {

    /** Source-over of [src] (scaled by [opacity]) onto [dst], both ARGB, non-premultiplied. */
    fun over(src: Int, dst: Int, opacity: Float = 1f): Int {
        val sa = ((src ushr 24) * opacity).roundToInt().coerceIn(0, 255)
        if (sa == 0) return dst
        val da = dst ushr 24
        if (sa == 255 || da == 0) return (sa shl 24) or (src and 0xFFFFFF)
        val outA = sa + da * (255 - sa) / 255
        fun channel(shift: Int): Int {
            val s = src ushr shift and 255
            val d = dst ushr shift and 255
            return ((s * sa + d * da * (255 - sa) / 255) / outA.coerceAtLeast(1)).coerceIn(0, 255)
        }
        return (outA shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Offsets covered by a brush of [size] pixels around its centre pixel. */
    fun footprint(size: Int, shape: PixelShape): List<Pair<Int, Int>> {
        val n = size.coerceIn(1, 64)
        val start = -(n - 1) / 2
        val end = start + n - 1
        val centre = (start + end) / 2f
        val radius = n / 2f
        return buildList {
            for (dy in start..end) for (dx in start..end) {
                if (shape == PixelShape.SQUARE || n <= 2) add(dx to dy)
                else {
                    val ex = dx - centre; val ey = dy - centre
                    if (ex * ex + ey * ey <= radius * radius - .25f) add(dx to dy)
                }
            }
        }
    }

    /** Integer points from (x0,y0) to (x1,y1) inclusive (Bresenham). */
    fun line(x0: Int, y0: Int, x1: Int, y1: Int): List<Pair<Int, Int>> {
        val points = ArrayList<Pair<Int, Int>>()
        var x = x0; var y = y0
        val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            points += x to y
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
        return points
    }

    /**
     * True when [b] is the corner of an L between [a] and [c]: a and c touch diagonally and b
     * touches each of them straight on. Pixel-perfect strokes leave such corners out.
     */
    fun isCorner(a: Pair<Int, Int>, b: Pair<Int, Int>, c: Pair<Int, Int>): Boolean =
        abs(a.first - c.first) == 1 && abs(a.second - c.second) == 1 &&
            abs(a.first - b.first) + abs(a.second - b.second) == 1 &&
            abs(c.first - b.first) + abs(c.second - b.second) == 1

    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    /** Whether ordered dither at [level] paints pixel (x, y); a half level is a checkerboard. */
    fun ditherCovers(x: Int, y: Int, level: DitherLevel): Boolean =
        BAYER[(y and 3) * 4 + (x and 3)] < level.threshold

    /**
     * Paints [color] (0 erases) with the brush at each of [centres], repeated by [mirror]. With
     * [dither] only the pixels of that ordered-dither level are touched. Returns pixels changed.
     */
    fun paintCells(
        pixels: IntArray, width: Int, height: Int, centres: List<Pair<Int, Int>>,
        color: Int, size: Int, shape: PixelShape,
        dither: DitherLevel? = null, mask: BooleanArray? = null, mirror: Mirror = Mirror.NONE, wrap: Boolean = false,
    ): Int {
        var changed = 0
        val foot = footprint(size, shape)
        for ((cx, cy) in centres) for ((dx, dy) in foot) {
            var sx = cx + dx; var sy = cy + dy
            if (wrap) { sx = Math.floorMod(sx, width); sy = Math.floorMod(sy, height) }
            if (sx !in 0 until width || sy !in 0 until height) continue
            mirror.forEach(sx, sy, width, height) { x, y ->
                if (dither != null && !ditherCovers(x, y, dither)) return@forEach
                val i = y * width + x
                if (mask != null && !mask[i]) return@forEach
                if (pixels[i] != color) { pixels[i] = color; changed++ }
            }
        }
        return changed
    }

    /** Nearest-neighbour upscale for export, [fx] times wider and [fy] times taller. */
    fun scale(pixels: IntArray, width: Int, height: Int, fx: Int, fy: Int): IntArray {
        val sx = fx.coerceAtLeast(1); val sy = fy.coerceAtLeast(1)
        val ow = width * sx
        val out = IntArray(ow * height * sy)
        for (y in 0 until height * sy) for (x in 0 until ow) out[y * ow + x] = pixels[(y / sy) * width + x / sx]
        return out
    }

    /** Nearest-neighbour upscale for export. */
    fun scale(pixels: IntArray, width: Int, height: Int, factor: Int): IntArray {
        val f = factor.coerceAtLeast(1)
        val out = IntArray(width * f * height * f)
        val ow = width * f
        for (y in 0 until height * f) for (x in 0 until ow) out[y * ow + x] = pixels[(y / f) * width + x / f]
        return out
    }
}
