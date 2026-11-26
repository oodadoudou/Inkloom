package app.inkloom.pixel

/**
 * Character-motion helpers from 像素's plans: from one drawing (straight ARGB, [width] × [height]) they
 * make the frames of a small loop, moving whole pixels only.
 */
object MotionHelpers {
    enum class Kind { BOB, BREATHE, SHAKE, SQUASH, DRIFT, BOIL }

    fun frames(kind: Kind, pixels: IntArray, width: Int, height: Int, seed: Long = 7L): List<IntArray> = when (kind) {
        // Idle bob: up a pixel, back, down a pixel, back.
        Kind.BOB -> listOf(0, -1, 0, 1).map { shift(pixels, width, height, 0, it) }
        // Breathing: the drawing grows a pixel taller and settles, standing on its feet.
        Kind.BREATHE -> listOf(0, 1, 0).map { stretch(pixels, width, height, 0, it) }
        // Jitter and shake: a one-pixel nudge each frame.
        Kind.SHAKE -> kotlin.random.Random(seed).let { r -> List(4) { shift(pixels, width, height, r.nextInt(-1, 2), r.nextInt(-1, 2)) } }
        // Squash and stretch about the feet: wider and shorter, as drawn, narrower and taller.
        Kind.SQUASH -> listOf(2 to -2, 0 to 0, -2 to 2).map { (dw, dh) -> stretch(pixels, width, height, dw, dh) }
        // Frame offset: the drawing slides a pixel along each frame.
        Kind.DRIFT -> List(4) { shift(pixels, width, height, it, 0) }
        // Wiggle and boil: outline pixels wander by a pixel, differently each frame.
        Kind.BOIL -> List(3) { boil(pixels, width, height, seed + it) }
    }

    /**
     * Colour cycling: one frame per colour of [ramp]; in frame i every pixel of a ramp colour takes the
     * colour i steps further along it (wrapping), the classic palette-cycling effect for water, fire and lights.
     */
    fun colorCycle(pixels: IntArray, ramp: List<Int>): List<IntArray> {
        val colors = ramp.map { it or (0xFF shl 24) }.distinct()
        if (colors.size < 2) return listOf(pixels.copyOf())
        val index = colors.withIndex().associate { (i, c) -> (c and 0xFFFFFF) to i }
        return List(colors.size) { step ->
            IntArray(pixels.size) { i ->
                val p = pixels[i]
                val at = if (p ushr 24 == 0) null else index[p and 0xFFFFFF]
                if (at == null) p else (p and (0xFF shl 24)) or (colors[(at + step) % colors.size] and 0xFFFFFF)
            }
        }
    }

    fun shift(pixels: IntArray, width: Int, height: Int, dx: Int, dy: Int): IntArray {
        val out = IntArray(pixels.size)
        for (y in 0 until height) for (x in 0 until width) {
            val sx = x - dx; val sy = y - dy
            if (sx in 0 until width && sy in 0 until height) out[y * width + x] = pixels[sy * width + sx]
        }
        return out
    }

    /** The drawing's painted box resized by [dw] × [dh] pixels, kept centred and standing on its bottom row. */
    fun stretch(pixels: IntArray, width: Int, height: Int, dw: Int, dh: Int): IntArray {
        var left = width; var top = height; var right = -1; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) if (pixels[y * width + x] ushr 24 != 0) {
            if (x < left) left = x; if (x > right) right = x; if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < 0 || (dw == 0 && dh == 0)) return pixels.copyOf()
        val bw = right - left + 1; val bh = bottom - top + 1
        val nw = (bw + dw).coerceAtLeast(1); val nh = (bh + dh).coerceAtLeast(1)
        val nl = left + (bw - nw) / 2; val nt = bottom + 1 - nh
        val out = IntArray(pixels.size)
        for (y in 0 until nh) for (x in 0 until nw) {
            val tx = nl + x; val ty = nt + y
            if (tx !in 0 until width || ty !in 0 until height) continue
            out[ty * width + tx] = pixels[(top + y * bh / nh) * width + left + x * bw / nw]
        }
        return out
    }

    /** Each painted pixel on the drawing's edge moves to a clear neighbour now and then. */
    fun boil(pixels: IntArray, width: Int, height: Int, seed: Long): IntArray {
        val random = kotlin.random.Random(seed)
        val out = pixels.copyOf()
        val steps = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        for (y in 0 until height) for (x in 0 until width) {
            val p = pixels[y * width + x]
            if (p ushr 24 == 0 || random.nextFloat() >= .25f) continue
            val (dx, dy) = steps[random.nextInt(steps.size)]
            val nx = x + dx; val ny = y + dy
            if (nx !in 0 until width || ny !in 0 until height || pixels[ny * width + nx] ushr 24 != 0) continue
            // Only pixels on the edge of the drawing wander, so fills stay solid.
            out[ny * width + nx] = p; out[y * width + x] = 0
        }
        return out
    }
}
