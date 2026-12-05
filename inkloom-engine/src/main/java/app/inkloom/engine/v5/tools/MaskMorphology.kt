package app.inkloom.engine.v5.tools

/**
 * The Kotlin twin of v5_raster_ops.cpp's mask morphology (morph_mask and scaled_fill_mask), line
 * for line, used where the native library is not loaded (host-side tests). [source] holds 1 for
 * selected pixels; the result is the expanded or shrunk mask, and shrinking also clears the
 * [radius] pixels along the mask's own border, as the native code does.
 */
internal object MaskMorphology {
    /** Shape -1: four-neighbour distance; 0: round (exact Euclidean); 1: square. */
    fun morph(source: BooleanArray, width: Int, height: Int, radius: Int, dilate: Boolean, shape: Int): BooleanArray {
        require(source.size == width * height)
        if (radius <= 0) return source.copyOf()
        if (shape < 0) {
            val distance = if (dilate) cityBlock(source, width, height) else cityBlock(BooleanArray(source.size) { !source[it] }, width, height)
            return BooleanArray(source.size) { index ->
                if (dilate) distance[index] <= radius
                else source[index] && distance[index] > radius && edgeDistance(index, width, height) > radius
            }
        }
        val limit = if (shape == 1) radius else radius * radius
        val targets = if (dilate) source else BooleanArray(source.size) { !source[it] }
        val distance = if (shape == 1) chessboard(targets, width, height) else squaredEuclidean(targets, width, height)
        return BooleanArray(source.size) { index ->
            if (dilate) distance[index] <= limit
            else source[index] && distance[index] > limit && edgeDistance(index, width, height) > radius
        }
    }

    private fun edgeDistance(index: Int, width: Int, height: Int): Int {
        val x = index % width; val y = index / width
        return minOf(minOf(x + 1, y + 1), minOf(width - x, height - y))
    }

    private fun cityBlock(target: BooleanArray, width: Int, height: Int): IntArray {
        val infinity = width + height + 1
        val distance = IntArray(target.size) { if (target[it]) 0 else infinity }
        for (y in 0 until height) for (x in 0 until width) {
            val index = y * width + x
            if (x > 0) distance[index] = minOf(distance[index], distance[index - 1] + 1)
            if (y > 0) distance[index] = minOf(distance[index], distance[index - width] + 1)
        }
        for (y in height - 1 downTo 0) for (x in width - 1 downTo 0) {
            val index = y * width + x
            if (x + 1 < width) distance[index] = minOf(distance[index], distance[index + 1] + 1)
            if (y + 1 < height) distance[index] = minOf(distance[index], distance[index + width] + 1)
        }
        return distance
    }

    private fun chessboard(target: BooleanArray, width: Int, height: Int): IntArray {
        val infinity = width + height + 1
        val output = IntArray(target.size) { if (target[it]) 0 else infinity }
        for (y in 0 until height) for (x in 0 until width) {
            val index = y * width + x
            if (x > 0) output[index] = minOf(output[index], output[index - 1] + 1)
            if (y > 0) for (dx in -1..1) if (x + dx in 0 until width) output[index] = minOf(output[index], output[index - width + dx] + 1)
        }
        for (y in height - 1 downTo 0) for (x in width - 1 downTo 0) {
            val index = y * width + x
            if (x + 1 < width) output[index] = minOf(output[index], output[index + 1] + 1)
            if (y + 1 < height) for (dx in -1..1) if (x + dx in 0 until width) output[index] = minOf(output[index], output[index + width + dx] + 1)
        }
        return output
    }

    /** Felzenszwalb–Huttenlocher squared Euclidean distance, as round_distance_transform. */
    private fun squaredEuclidean(target: BooleanArray, width: Int, height: Int): IntArray {
        val infinity = width * width + height * height + 1
        val maximum = maxOf(width, height)
        val input = IntArray(maximum); val transformed = IntArray(maximum); val sites = IntArray(maximum)
        val breaks = DoubleArray(maximum + 1)
        fun transform(length: Int) {
            var last = -1
            for (q in 0 until length) {
                if (input[q] >= infinity) continue
                var crossing = 0.0
                while (last >= 0) {
                    val p = sites[last]
                    crossing = (input[q].toDouble() + q * q - input[p] - p * p) / (2.0 * (q - p))
                    if (crossing > breaks[last]) break
                    last--
                }
                last++
                sites[last] = q
                breaks[last] = if (last == 0) Double.NEGATIVE_INFINITY else crossing
                breaks[last + 1] = Double.POSITIVE_INFINITY
            }
            if (last < 0) { transformed.fill(infinity, 0, length); return }
            var active = 0
            for (q in 0 until length) {
                while (breaks[active + 1] < q) active++
                val delta = q - sites[active]
                transformed[q] = delta * delta + input[sites[active]]
            }
        }
        val vertical = IntArray(width * height)
        for (x in 0 until width) {
            for (y in 0 until height) input[y] = if (target[y * width + x]) 0 else infinity
            transform(height)
            for (y in 0 until height) vertical[y * width + x] = transformed[y]
        }
        val output = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) input[x] = vertical[y * width + x]
            transform(width)
            for (x in 0 until width) output[y * width + x] = transformed[x]
        }
        return output
    }
}
