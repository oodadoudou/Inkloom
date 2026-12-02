package app.inkloom.pixel

/**
 * Where symmetry repeats a pixel. The centre is kept in half pixels ([cx2], [cy2]: twice the
 * real coordinate), so an axis can run through a pixel's middle or along the line between two
 * pixels. Every image is an exact quarter turn or mirror, so radial strokes stay whole pixels.
 */
class Mirror private constructor(val mode: Symmetry, val cx2: Int, val cy2: Int,
    /** Turns and mirrors that are no quarter turn (six-way and other line counts): 2×2 matrices, row by row, identity left out. */
    val angular: FloatArray? = null) {

    /** Calls [action] for (x, y) and each of its images inside the canvas (some may repeat). */
    inline fun forEach(x: Int, y: Int, width: Int, height: Int, action: (Int, Int) -> Unit) {
        action(x, y)
        angular?.let { m ->
            // Each image lands on the pixel nearest the turned (or mirrored) pixel's middle.
            val ox = x + .5f - cx2 / 2f; val oy = y + .5f - cy2 / 2f
            var k = 0
            while (k < m.size) {
                val ix = kotlin.math.floor(cx2 / 2f + m[k] * ox + m[k + 1] * oy).toInt()
                val iy = kotlin.math.floor(cy2 / 2f + m[k + 2] * ox + m[k + 3] * oy).toInt()
                k += 4
                if (ix in 0 until width && iy in 0 until height && (ix != x || iy != y)) action(ix, iy)
            }
            return
        }
        if (mode == Symmetry.NONE) return
        val p = 2 * x + 1 - cx2
        val q = 2 * y + 1 - cy2
        val t = mode.transforms
        var k = 4
        while (k < t.size) {
            val px = cx2 + t[k] * p + t[k + 1] * q
            val qy = cy2 + t[k + 2] * p + t[k + 3] * q
            k += 4
            // An image must land on a pixel's middle (odd in half pixels).
            if (px and 1 == 0 || qy and 1 == 0) continue
            val ix = (px - 1) / 2; val iy = (qy - 1) / 2
            if (ix in 0 until width && iy in 0 until height && (ix != x || iy != y)) action(ix, iy)
        }
    }

    companion object {
        val NONE = Mirror(Symmetry.NONE, 0, 0)

        /**
         * Symmetry that is no quarter turn: each of [matrices] (2×2, row by row, identity left out) about a
         * centre in half pixels; null centre is the canvas middle.
         */
        fun angular(matrices: FloatArray, width: Int, height: Int, centre: Pair<Int, Int>? = null): Mirror =
            if (matrices.isEmpty()) NONE else Mirror(Symmetry.NONE, (centre?.first ?: width).coerceIn(0, 2 * width), (centre?.second ?: height).coerceIn(0, 2 * height), matrices)

        /**
         * [mode] about a centre in half pixels; null centre is the canvas middle. Diagonals and
         * quarter turns need both coordinates on the same footing (both whole or both half
         * pixels), so the vertical one moves down half a pixel when they differ.
         */
        fun of(mode: Symmetry, width: Int, height: Int, centre: Pair<Int, Int>? = null): Mirror {
            if (mode == Symmetry.NONE) return NONE
            val cx = (centre?.first ?: width).coerceIn(0, 2 * width)
            var cy = (centre?.second ?: height).coerceIn(0, 2 * height)
            if (mode.turns && (cx + cy) % 2 != 0) cy = if (cy < 2 * height) cy + 1 else cy - 1
            return Mirror(mode, cx, cy)
        }
    }
}

/** Symmetry modes: mirrors across the centre's axes or diagonal, and 4- or 8-way turns about it. */
enum class Symmetry(vararg matrices: Int) {
    NONE(1, 0, 0, 1),
    X(1, 0, 0, 1, -1, 0, 0, 1),
    Y(1, 0, 0, 1, 1, 0, 0, -1),
    BOTH(1, 0, 0, 1, -1, 0, 0, 1, 1, 0, 0, -1, -1, 0, 0, -1),
    DIAGONAL(1, 0, 0, 1, 0, 1, 1, 0),
    RADIAL_4(1, 0, 0, 1, 0, -1, 1, 0, -1, 0, 0, -1, 0, 1, -1, 0),
    RADIAL_8(1, 0, 0, 1, 0, -1, 1, 0, -1, 0, 0, -1, 0, 1, -1, 0, -1, 0, 0, 1, 1, 0, 0, -1, 0, 1, 1, 0, 0, -1, -1, 0);

    /** 2×2 matrices (row by row) acting on offsets from the centre; the first is the identity. */
    val transforms: IntArray = matrices

    /** Modes that swap x and y, so the centre must sit evenly on both axes. */
    val turns get() = this == DIAGONAL || this == RADIAL_4 || this == RADIAL_8
}
