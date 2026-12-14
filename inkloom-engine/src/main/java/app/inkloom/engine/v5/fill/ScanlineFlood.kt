package app.inkloom.engine.v5.fill

/**
 * The connected flood the magic wand and the bucket share, line for line with the native fill: it
 * walks whole spans and keeps its own growable stack on the heap, so a full 8192 x 8192 canvas
 * neither recurses nor queues a pixel twice.
 */
object ScanlineFlood {
    /**
     * Marks in a new array every pixel connected to ([seedX], [seedY]) (4-neighbours) for which
     * [fillable] holds. Null when the seed lies outside the [width] x [height] area or is not fillable.
     */
    fun fill(width: Int, height: Int, seedX: Int, seedY: Int, fillable: (Int) -> Boolean): BooleanArray? {
        if (width <= 0 || height <= 0 || seedX !in 0 until width || seedY !in 0 until height) return null
        if (width.toLong() * height > Int.MAX_VALUE) return null
        val seed = seedY * width + seedX
        if (!fillable(seed)) return null
        val selected = BooleanArray(width * height)
        // One bit per pixel: a pixel enters the stack at most once.
        val queued = LongArray(((width.toLong() * height + 63) / 64).toInt())
        fun isQueued(index: Int) = queued[index ushr 6] and (1L shl (index and 63)) != 0L
        var stack = IntArray(256)
        var size = 0
        fun push(index: Int) {
            if (isQueued(index) || selected[index] || !fillable(index)) return
            if (size == stack.size) stack = stack.copyOf(stack.size * 2)
            stack[size++] = index
            queued[index ushr 6] = queued[index ushr 6] or (1L shl (index and 63))
        }
        push(seed)
        while (size > 0) {
            val index = stack[--size]
            if (selected[index]) continue
            val y = index / width
            val row = y * width
            var x = index - row
            while (x > 0 && !selected[row + x - 1] && fillable(row + x - 1)) x--
            var spanUp = false
            var spanDown = false
            while (x < width && !selected[row + x] && fillable(row + x)) {
                selected[row + x] = true
                if (y > 0) {
                    val above = row - width + x
                    val candidate = !selected[above] && !isQueued(above) && fillable(above)
                    if (!spanUp && candidate) { push(above); spanUp = true } else if (spanUp && !candidate) spanUp = false
                }
                if (y + 1 < height) {
                    val below = row + width + x
                    val candidate = !selected[below] && !isQueued(below) && fillable(below)
                    if (!spanDown && candidate) { push(below); spanDown = true } else if (spanDown && !candidate) spanDown = false
                }
                x++
            }
        }
        return selected
    }
}
