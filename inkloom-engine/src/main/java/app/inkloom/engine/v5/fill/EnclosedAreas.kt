package app.inkloom.engine.v5.fill

import app.inkloom.settings.FillExpansionShape

/**
 * The lasso's "select enclosed areas": of the areas in a crop of the page, those lying wholly inside
 * the drawn outline. An area that reaches past the outline is left out, so a loose loop round a
 * drawing takes what the lines close off and none of the open page. Pure pixel code on
 * unpremultiplied ARGB ints.
 */
object EnclosedAreas {
    enum class Match {
        /** Areas no more opaque than the tolerance. */
        TRANSPARENT,
        /** Areas of touching pixels within the tolerance of one colour. */
        COLOR,
        /** Drawn areas: whatever is not fully transparent. */
        OPAQUE,
    }

    data class Options(
        val match: Match,
        val tolerance: Int = 0,
        val closeGapPixels: Int = 0,
        val underLinePixels: Int = 0,
        val tipPixels: Int = 0,
        /** Grows the result by this much, over anything. */
        val expandPixels: Int = 0,
    )

    /**
     * The selected pixels. [enclosure] is the outline's coverage; a pixel is inside where it is not
     * 0. [blocked] pixels (what is selected already) belong to no area.
     */
    fun compute(pixels: IntArray, width: Int, height: Int, enclosure: ByteArray, options: Options, blocked: BooleanArray? = null): BooleanArray {
        val count = width * height
        require(width > 0 && height > 0 && pixels.size == count && enclosure.size == count && (blocked == null || blocked.size == count)) {
            "buffers do not match $width x $height"
        }
        val tolerance = options.tolerance.coerceIn(0, 255)
        val free = BooleanArray(count) { blocked?.get(it) != true }
        val owner = if (options.match == Match.COLOR) colourAreas(pixels, free, width, height, tolerance) else {
            val fillable = BooleanArray(count) {
                val alpha = pixels[it] ushr 24
                free[it] && if (options.match == Match.OPAQUE) alpha > 0 else alpha <= tolerance
            }
            BucketRegion.closedAreas(fillable, width, height, if (options.match == Match.OPAQUE) 0 else options.closeGapPixels.coerceIn(0, EncloseFill.MAX_PIXELS))
        }
        val leaves = BooleanArray(count)
        for (index in 0 until count) if (enclosure[index].toInt() == 0 && owner[index] >= 0) leaves[owner[index]] = true
        val region = BooleanArray(count) { owner[it] >= 0 && !leaves[owner[it]] }
        if (options.match == Match.TRANSPARENT) {
            val fillable = BooleanArray(count) { pixels[it] ushr 24 <= tolerance }
            BucketRegion.intoTips(region, pixels, fillable, width, height, 0, tolerance, options.tipPixels)
            BucketRegion.underLines(region, fillable, width, height, options.underLinePixels.coerceIn(0, EncloseFill.MAX_PIXELS))
        }
        BucketRegion.scale(region, pixels, width, height, options.expandPixels.coerceIn(0, EncloseFill.MAX_PIXELS), FillExpansionShape.ROUND)
        return region
    }

    /** Areas of touching pixels within [tolerance] of the first pixel each is met at. */
    private fun colourAreas(pixels: IntArray, free: BooleanArray, width: Int, height: Int, tolerance: Int): IntArray {
        val owner = IntArray(pixels.size) { -1 }
        val stack = IntList(1024)
        var next = 0
        for (start in pixels.indices) {
            if (!free[start] || owner[start] >= 0) continue
            val id = next++
            val target = pixels[start]
            owner[start] = id
            stack.clear(); stack.add(start)
            while (stack.size > 0) {
                val index = stack.pop()
                val x = index % width
                fun visit(to: Int) {
                    if (free[to] && owner[to] < 0 && BucketRegion.difference(pixels[to], target) <= tolerance) { owner[to] = id; stack.add(to) }
                }
                if (x > 0) visit(index - 1)
                if (x < width - 1) visit(index + 1)
                if (index >= width) visit(index - width)
                if (index + width < pixels.size) visit(index + width)
            }
        }
        return owner
    }
}
