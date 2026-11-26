package app.inkloom.document

/** Rows `[sourceTop, sourceTop + height)` of page [pageIndex] copied into a slice at [targetTop]. */
data class WebtoonSegment(val pageIndex: Int, val sourceTop: Int, val targetTop: Int, val height: Int)

/** One exported image: [height] rows filled by [segments] in page order. */
data class WebtoonSlice(val index: Int, val height: Int, val segments: List<WebtoonSegment>)

/**
 * CSP's webtoon export: the pages run on as one strip, cut into images of a fixed height. The last
 * image keeps whatever is left. Pages are walked in order, so each is needed for one stretch only.
 */
object WebtoonSlices {
    val WIDTH_RANGE = 100..4096
    val SLICE_RANGE = 100..8192
    const val DEFAULT_SLICE_HEIGHT = 1280

    /** A page's height in the strip when it is drawn [stripWidth] pixels wide, as the page renderer sizes it. */
    fun pageHeight(visibleWidth: Float, visibleHeight: Float, stripWidth: Int): Int =
        (stripWidth * visibleHeight / visibleWidth.coerceAtLeast(1f)).toInt().coerceAtLeast(1)

    fun plan(pageHeights: List<Int>, sliceHeight: Int): List<WebtoonSlice> {
        require(sliceHeight > 0) { "Slice height must be positive" }
        require(pageHeights.all { it > 0 }) { "Page heights must be positive" }
        val total = pageHeights.sumOf(Int::toLong)
        if (total == 0L) return emptyList()
        val count = ((total + sliceHeight - 1) / sliceHeight).toInt()
        val pageTops = pageHeights.runningFold(0L) { top, height -> top + height }
        return List(count) { index ->
            val top = index.toLong() * sliceHeight
            val bottom = minOf(top + sliceHeight, total)
            val segments = pageHeights.indices.mapNotNull { page ->
                val from = maxOf(top, pageTops[page]); val to = minOf(bottom, pageTops[page + 1])
                if (from >= to) null else WebtoonSegment(page, (from - pageTops[page]).toInt(), (from - top).toInt(), (to - from).toInt())
            }
            WebtoonSlice(index, (bottom - top).toInt(), segments)
        }
    }

    /** `Title_001.png`; wider numbers when there are more than 999 images. */
    fun entryName(title: String, index: Int, count: Int): String {
        require(index in 0 until count)
        val digits = maxOf(3, count.toString().length)
        val base = ShareFileName.of(title, "png").removeSuffix(".png")
        return "${base}_${(index + 1).toString().padStart(digits, '0')}.png"
    }
}
