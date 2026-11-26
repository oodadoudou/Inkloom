package app.inkloom.pixel

/**
 * Pixel-art filters on whole pixels (ARGB, non-premultiplied), ported from 像素. None of them adds
 * soft edges; [mask] (row-major, true where allowed) limits what may change.
 */
object PixelFilters {
    enum class Kind { OUTLINE, SEL_OUT, CLEANUP, THICKEN, THIN, CLEAN_JAGGIES, ANTI_ALIAS, MOSAIC }

    fun apply(kind: Kind, pixels: IntArray, width: Int, height: Int, mask: BooleanArray?, color: Int, size: Int): IntArray = when (kind) {
        Kind.OUTLINE -> outline(pixels.copyOf(), width, height, color or (0xFF shl 24), mask)
        Kind.SEL_OUT -> selOut(pixels.copyOf(), width, height, mask)
        Kind.CLEANUP -> cleanup(pixels.copyOf(), width, height, mask)
        Kind.THICKEN -> thicken(pixels.copyOf(), width, height, mask)
        Kind.THIN -> thin(pixels.copyOf(), width, height, mask)
        Kind.CLEAN_JAGGIES -> cleanJaggies(pixels.copyOf(), width, height, mask)
        Kind.ANTI_ALIAS -> antiAlias(pixels.copyOf(), width, height, mask)
        Kind.MOSAIC -> mosaic(pixels.copyOf(), width, height, mask, size)
    }

    private fun painted(p: Int) = p ushr 24 != 0
    private fun allowed(mask: BooleanArray?, i: Int) = mask == null || mask[i]

    private fun neighbours(i: Int, width: Int, height: Int, diagonal: Boolean): List<Int> {
        val x = i % width; val y = i / width
        return buildList {
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0 || (!diagonal && dx != 0 && dy != 0)) continue
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until width && ny in 0 until height) add(ny * width + nx)
            }
        }
    }

    /** [color] on clear pixels touching a painted one straight on. */
    private fun outline(pixels: IntArray, width: Int, height: Int, color: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        for (i in pixels.indices) if (!painted(source[i]) && allowed(mask, i) &&
            neighbours(i, width, height, false).any { painted(source[it]) }) pixels[i] = color
        return pixels
    }

    /** Sel-out: the outline takes a darker shade of the colour it borders, so it follows the fill. */
    private fun selOut(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        for (i in pixels.indices) {
            if (painted(source[i]) || !allowed(mask, i)) continue
            val next = neighbours(i, width, height, false).firstOrNull { painted(source[it]) } ?: continue
            pixels[i] = darker(source[next])
        }
        return pixels
    }

    private fun darker(p: Int): Int {
        fun ch(shift: Int) = ((p ushr shift and 255) * 0.62f).toInt()
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Painted pixels with no painted neighbour, corners included, are cleared. */
    private fun cleanup(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        for (i in pixels.indices) if (painted(source[i]) && allowed(mask, i) &&
            neighbours(i, width, height, true).none { painted(source[it]) }) pixels[i] = 0
        return pixels
    }

    /** Clear pixels touching a painted one straight on take that pixel's colour. */
    private fun thicken(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        for (i in pixels.indices) {
            if (painted(source[i]) || !allowed(mask, i)) continue
            neighbours(i, width, height, false).firstOrNull { painted(source[it]) }?.let { pixels[i] = source[it] }
        }
        return pixels
    }

    /** Strokes lose a pixel on each side; lines one or two pixels wide, and their ends, stay. */
    private fun thin(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        fun at(x: Int, y: Int) = x in 0 until width && y in 0 until height && painted(source[y * width + x])
        fun edge(x: Int, y: Int, dx: Int, dy: Int) =
            !at(x - dx, y - dy) && at(x + dx, y + dy) && at(x + 2 * dx, y + 2 * dy) && (at(x + dy, y + dx) || at(x - dy, y - dx))
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (!allowed(mask, i) || !at(x, y)) continue
            if (edge(x, y, 1, 0) || edge(x, y, -1, 0) || edge(x, y, 0, 1) || edge(x, y, 0, -1)) pixels[i] = 0
        }
        return pixels
    }

    /** Pixel-perfect for finished art: the doubled corner of a one-pixel line's step is cleared. */
    private fun cleanJaggies(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        fun same(x: Int, y: Int, c: Int) = x in 0 until width && y in 0 until height && pixels[y * width + x] == c
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val c = source[i]
            if (!allowed(mask, i) || !painted(c)) continue
            val left = same(x - 1, y, c); val right = same(x + 1, y, c)
            val up = same(x, y - 1, c); val down = same(x, y + 1, c)
            if (listOf(left, right, up, down).count { it } != 2 || (left && right) || (up && down)) continue
            val dx = if (left) -1 else 1; val dy = if (up) -1 else 1
            if (same(x + dx, y + dy, c)) continue
            if (same(x + 2 * dx, y, c) && same(x, y + 2 * dy, c)) continue
            pixels[i] = 0
        }
        return pixels
    }

    /** Hand anti-aliasing: the inside corner of each staircase step takes a colour halfway to the line. */
    private fun antiAlias(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?): IntArray {
        val source = pixels.copyOf()
        fun at(x: Int, y: Int) = if (x in 0 until width && y in 0 until height) source[y * width + x] else 0
        fun luma(p: Int) = .299f * (p shr 16 and 255) + .587f * (p shr 8 and 255) + .114f * (p and 255)
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val p = source[i]
            if (!allowed(mask, i) || !painted(p)) continue
            for ((hx, vy) in listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1)) {
                val h = at(x + hx, y); val v = at(x, y + vy)
                if (!painted(h) || h != v || h == p || luma(p) <= luma(h)) continue
                if (at(x + hx, y + vy) == h || at(x - hx, y) == h || at(x, y - vy) == h) continue
                fun ch(shift: Int) = ((p ushr shift and 255) + (h ushr shift and 255)) / 2
                pixels[i] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
                break
            }
        }
        return pixels
    }

    /** Each [size]-pixel block takes its most common colour, clear counting as one. */
    private fun mosaic(pixels: IntArray, width: Int, height: Int, mask: BooleanArray?, size: Int): IntArray {
        val n = size.coerceIn(1, 64)
        val source = pixels.copyOf()
        val counts = HashMap<Int, Int>()
        for (by in 0 until height step n) for (bx in 0 until width step n) {
            counts.clear()
            var best = 0; var bestCount = 0
            for (y in by until minOf(by + n, height)) for (x in bx until minOf(bx + n, width)) {
                val i = y * width + x
                if (!allowed(mask, i)) continue
                val c = source[i].let { if (painted(it)) it else 0 }
                val k = (counts[c] ?: 0) + 1
                counts[c] = k
                if (k > bestCount) { best = c; bestCount = k }
            }
            if (bestCount == 0) continue
            for (y in by until minOf(by + n, height)) for (x in bx until minOf(bx + n, width)) {
                val i = y * width + x
                if (allowed(mask, i)) pixels[i] = best
            }
        }
        return pixels
    }
}
