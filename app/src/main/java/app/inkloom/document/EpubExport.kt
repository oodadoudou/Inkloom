package app.inkloom.document

import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** EPUB export settings: metadata, the Kindle variant, page images and their output colour. */
data class EpubExportOptions(
    val title: String,
    val author: String = "",
    val kindle: Boolean = false,
    val format: RasterFileFormat = RasterFileFormat.JPEG,
    /** Page height in pixels; null keeps each page's own pixels. */
    val height: Int? = DEFAULT_HEIGHT,
    val quality: Int = 90,
    val colorMode: ExportColorMode = ExportColorMode.COLOR,
    val monochrome: MonochromeOptions = MonochromeOptions(),
    /** Each two-page spread becomes its two pages; otherwise one wide page. */
    val splitSpreads: Boolean = true,
    val language: String = "en",
) {
    init {
        require(format in FORMATS) { "EPUB pages are JPEG or PNG" }
        require(height == null || height in 256..8192) { "Page height must be 256–8192 px" }
        require(title.isNotBlank()) { "The book needs a title" }
    }

    companion object {
        val FORMATS = listOf(RasterFileFormat.JPEG, RasterFileFormat.PNG)
        const val DEFAULT_HEIGHT = 2048
        val HEIGHTS: List<Int?> = listOf(null, 1600, 2048, 2560)
        /** Bitmap JPEG encoding holds the whole image; bigger pages are scaled to fit. */
        const val JPEG_MAX_PIXELS = 16_777_216L
    }
}

/** One page of the book in reading order: a notebook page, or one half of a split spread, and its side. */
internal data class EpubSpineItem(val pageIndex: Int, val half: Int?, val side: EpubSide)

/** Reading order, sides, contents and image sizes of a book made from a notebook. */
internal object EpubLayout {
    private val DEFAULT_TITLE = Regex("Page( \\d+)?")

    fun rightToLeft(document: InkDocument): Boolean = PageSpreads.binding(document).first == ComicBinding.RIGHT

    /**
     * Pages paired into openings as the binding lays them out: each page gets the side it sits on,
     * a spread is centred or split into its two sides. Falls back to plain order if the openings
     * do not cover every page in order.
     */
    fun spine(document: InkDocument, split: Boolean): List<EpubSpineItem> {
        val rtl = rightToLeft(document)
        val first = if (rtl) EpubSide.RIGHT else EpubSide.LEFT
        val second = if (rtl) EpubSide.LEFT else EpubSide.RIGHT
        val items = mutableListOf<EpubSpineItem>(); val seen = HashSet<Int>()
        PageSpreads.openings(document).forEach { opening ->
            if (opening.spread) {
                val index = requireNotNull(opening.left)
                if (seen.add(index)) items += if (split) listOf(EpubSpineItem(index, 0, first), EpubSpineItem(index, 1, second))
                    else listOf(EpubSpineItem(index, null, EpubSide.CENTER))
            } else {
                val sides = if (rtl) listOf(opening.right to EpubSide.RIGHT, opening.left to EpubSide.LEFT)
                    else listOf(opening.left to EpubSide.LEFT, opening.right to EpubSide.RIGHT)
                sides.forEach { (index, side) -> if (index != null && seen.add(index)) items += EpubSpineItem(index, null, side) }
            }
        }
        val ordered = items.zipWithNext().all { (a, b) -> a.pageIndex <= b.pageIndex }
        if (seen.size == document.pages.size && ordered) return items
        return document.pages.flatMapIndexed { index, page ->
            if (split && page.spread) listOf(EpubSpineItem(index, 0, EpubSide.NONE), EpubSpineItem(index, 1, EpubSide.NONE))
            else listOf(EpubSpineItem(index, null, EpubSide.NONE))
        }
    }

    /** The cover, then every titled or bookmarked page, nested by its outline level. */
    fun toc(document: InkDocument, spine: List<EpubSpineItem>, coverTitle: String): List<EpubTocEntry> {
        val entries = mutableListOf(EpubTocEntry(coverTitle, 0))
        document.pages.forEachIndexed { index, page ->
            val titled = page.title.isNotBlank() && !DEFAULT_TITLE.matches(page.title.trim())
            if (index == 0 || !(titled || page.bookmarked)) return@forEachIndexed
            val position = spine.indexOfFirst { it.pageIndex == index }.takeIf { it >= 0 } ?: return@forEachIndexed
            entries += EpubTocEntry(if (titled) page.title.trim() else PageSpreads.label(document.pages, index), position, page.outlineLevel.coerceIn(0, 3))
        }
        return entries
    }

    /** The printed label of one spine item: the page's number, or one half's. */
    fun label(document: InkDocument, item: EpubSpineItem): String {
        val page = document.pages[item.pageIndex]
        if (item.half == null || page.customNumber != null) return PageSpreads.label(document.pages, item.pageIndex)
        return "${PageSpreads.slotIndex(document.pages, item.pageIndex) + item.half + 1}"
    }

    /** Pixel size of a page image: [height] tall with the page's aspect, or its own pixels; JPEG within its budget. */
    fun size(page: InkPage, height: Int?, format: RasterFileFormat): Pair<Int, Int> {
        val visibleWidth = PageCropTransform.visibleWidth(page); val visibleHeight = PageCropTransform.visibleHeight(page)
        require(visibleWidth > 0f && visibleHeight > 0f) { "The visible page has invalid dimensions" }
        var h = height?.toFloat() ?: PagePngExportSize.from(page).height.toFloat()
        var w = h * visibleWidth / visibleHeight
        val side = maxOf(w, h)
        if (side > 8192f) { w *= 8192f / side; h *= 8192f / side }
        if (format == RasterFileFormat.JPEG && w * h > EpubExportOptions.JPEG_MAX_PIXELS) {
            val fit = sqrt(EpubExportOptions.JPEG_MAX_PIXELS / (w.toDouble() * h)).toFloat(); w *= fit; h *= fit
        }
        return w.roundToInt().coerceIn(1, 8192) to h.roundToInt().coerceIn(1, 8192)
    }
}

/**
 * A notebook as a fixed-layout EPUB 3: one page image per page (or per spread), rendered one at a
 * time through the per-page export into a temporary file and streamed into the book.
 */
internal class EpubExport(private val directory: File, private val exportPage: (InkPage, File, PageRasterExportOptions) -> Unit) {
    fun write(document: InkDocument, output: OutputStream, options: EpubExportOptions, coverTitle: String = "Cover") {
        require(document.pages.isNotEmpty()) { "Nothing to export" }
        val spine = EpubLayout.spine(document, options.splitSpreads)
        val book = EpubBook("urn:uuid:${document.id}", options.title.trim(), options.author.trim(), options.language,
            document.updatedAt, EpubLayout.rightToLeft(document), options.kindle)
        EpubWriter(output, book).use { epub ->
            spine.forEachIndexed { position, item ->
                val stamped = ComicPageNumbers.stamped(document, document.pages[item.pageIndex])
                val page = item.half?.let { PageSpreads.exportPages(document, stamped)[it] } ?: stamped
                val (width, height) = EpubLayout.size(page, options.height, options.format)
                val file = File.createTempFile("epub-page-", ".${options.format.extension}", directory)
                try {
                    try {
                        exportPage(page, file, PageRasterExportOptions(width, height, includeBackground = true, format = options.format,
                            quality = options.quality, colorMode = options.colorMode, monochrome = options.monochrome))
                    } catch (error: Exception) {
                        throw IllegalStateException("Page ${position + 1}: ${error.message ?: error.javaClass.simpleName}", error)
                    }
                    epub.addPage(options.format.extension, options.format.mime, width, height, item.side, EpubLayout.label(document, item)) { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                } finally { file.delete() }
            }
            epub.finish(EpubLayout.toc(document, spine, coverTitle))
        }
    }
}
