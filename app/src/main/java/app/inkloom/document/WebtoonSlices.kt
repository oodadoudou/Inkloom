package app.inkloom.document

/** Rows `[sourceTop, sourceTop + height)` of page [pageIndex] copied into a slice at [targetTop]. */
data class WebtoonSegment(val pageIndex: Int, val sourceTop: Int, val targetTop: Int, val height: Int)

/** CSP's Export webtoon file formats. */
enum class WebtoonFormat(val extension: String) { JPEG("jpg"), PNG("png") }

/**
 * CSP's Export webtoon file settings: each page its own image (Export pages separately), the pages
 * as one image (Export as one continuous page), or the strip cut every [WebtoonExportOptions.divideHeight] rows (Divide vertically).
 */
enum class WebtoonLayout { SEPARATE, CONTINUOUS, DIVIDE }

/** What Export webtoon writes: pages [firstPage]..[lastPage] (0-based, inclusive) [width] px wide. */
data class WebtoonExportOptions(
    val width: Int,
    val format: WebtoonFormat = WebtoonFormat.PNG,
    val layout: WebtoonLayout = WebtoonLayout.DIVIDE,
    val divideHeight: Int = WebtoonSlices.DEFAULT_SLICE_HEIGHT,
    val firstPage: Int = 0,
    val lastPage: Int = Int.MAX_VALUE,
    val quality: Int = 95,
)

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

    /** The images [layout] makes of pages [pageHeights] tall: one per page, one for all, or cut every [divideHeight] rows. */
    fun plan(pageHeights: List<Int>, layout: WebtoonLayout, divideHeight: Int): List<WebtoonSlice> = when (layout) {
        WebtoonLayout.DIVIDE -> plan(pageHeights, divideHeight)
        WebtoonLayout.CONTINUOUS -> plan(pageHeights, pageHeights.sum().coerceAtLeast(1))
        WebtoonLayout.SEPARATE -> pageHeights.mapIndexed { index, height -> WebtoonSlice(index, height, listOf(WebtoonSegment(index, 0, 0, height))) }
    }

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

    /** `Title_001.png`; wider numbers when there are more than 999 images; a single image is just `Title.png`. */
    fun entryName(title: String, index: Int, count: Int, extension: String = "png"): String {
        require(index in 0 until count)
        val base = ShareFileName.of(title, extension).removeSuffix(".$extension")
        if (count == 1) return "$base.$extension"
        val digits = maxOf(3, count.toString().length)
        return "${base}_${(index + 1).toString().padStart(digits, '0')}.$extension"
    }
}

/** CSP's webtoon page settings at creation. */
object WebtoonPages {
    /** [count] pages like [first] (its paper and width), each [height] px tall, titled Page 1, Page 2… */
    fun divided(first: InkPage, count: Int, height: Float): List<InkPage> {
        require(count in 1..200) { "1–200 pages" }
        require(height.isFinite() && height >= 1f) { "The page height must be positive" }
        return List(count) { index ->
            if (index == 0) first.copy(height = height, title = "Page 1")
            else first.copy(id = java.util.UUID.randomUUID().toString(), height = height, title = "Page ${index + 1}",
                layers = defaultInkLayers(), elements = emptyList())
        }
    }
}
