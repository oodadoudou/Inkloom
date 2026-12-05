package app.inkloom.engine.v5.fill

/** One bit a pixel over a [width] × [height] raster, row-major: an eighth of a BooleanArray. */
class BitPlane(val width: Int, val height: Int) {
    init { require(width > 0 && height > 0) }
    private val words = LongArray(((width.toLong() * height + 63) / 64).toInt())

    operator fun get(index: Int): Boolean = words[index ushr 6] and (1L shl index) != 0L
    fun set(index: Int) { words[index ushr 6] = words[index ushr 6] or (1L shl index) }
    fun clear(index: Int) { words[index ushr 6] = words[index ushr 6] and (1L shl index).inv() }
    operator fun set(index: Int, value: Boolean) { if (value) set(index) else clear(index) }

    fun copy(): BitPlane = BitPlane(width, height).also { words.copyInto(it.words) }

    fun isEmpty(): Boolean = words.all { it == 0L }

    companion object {
        fun bytes(width: Int, height: Int): Long = (width.toLong() * height + 63) / 64 * 8
    }
}

/** [MaskGrowth] on bit planes, step for step, so its result is the same pixel for pixel. */
object BitGrowth {
    /**
     * Adds to [mask] every pixel reachable within [steps] steps of it, alternating 4- and 8-neighbour
     * steps. With [allowed], growth only enters pixels where it is true.
     */
    fun grow(mask: BitPlane, steps: Int, allowed: ((Int) -> Boolean)? = null) {
        if (steps <= 0) return
        val width = mask.width; val height = mask.height
        var frontier = boundary(mask)
        var step = 1
        while (step <= steps && frontier.size > 0) {
            val diagonal = step % 2 == 0
            val next = IntList(frontier.size * 2)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                val x = index % width
                val y = index / width
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    if (!diagonal && dx != 0 && dy != 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                    val neighbour = ny * width + nx
                    if (mask[neighbour] || (allowed != null && !allowed(neighbour))) continue
                    mask.set(neighbour)
                    next.add(neighbour)
                }
            }
            frontier = if (diagonal) next else next.also { it.addAll(frontier) }
            step += 1
        }
    }

    private fun boundary(mask: BitPlane): IntList {
        val width = mask.width; val height = mask.height
        val result = IntList(256)
        for (y in 0 until height) for (x in 0 until width) {
            val index = y * width + x
            if (!mask[index]) continue
            val edge = (x > 0 && !mask[index - 1]) || (x < width - 1 && !mask[index + 1]) ||
                (y > 0 && !mask[index - width]) || (y < height - 1 && !mask[index + width]) ||
                (x > 0 && y > 0 && !mask[index - width - 1]) || (x < width - 1 && y > 0 && !mask[index - width + 1]) ||
                (x > 0 && y < height - 1 && !mask[index + width - 1]) || (x < width - 1 && y < height - 1 && !mask[index + width + 1])
            if (edge) result.add(index)
        }
        return result
    }
}
