package app.inkloom.document

import kotlin.math.roundToInt

/** A rectangle in page pixels, or in fractions of the visible page for guides. */
data class ComicRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Where one page's bleed edge, trim line, safe area (safety margin) and inner border fall, in page
 * pixels. A spread has a safe area and inner border on each half ([safe], [inner] left; [secondSafe],
 * [secondInner] right) and a [fold] down the middle. [shown] says which marks the canvas draws.
 */
data class ComicPageFrames(val bleed: ComicRect, val trim: ComicRect, val safe: ComicRect, val leftPage: Boolean,
                           val secondSafe: ComicRect? = null, val fold: Float? = null,
                           val inner: ComicRect? = null, val secondInner: ComicRect? = null, val shown: ComicMarks = ComicMarks())

/** How a page number's text is anchored at its x. */
enum class PageNumberAlign { LEFT, CENTER, RIGHT }

/** A page number to print: [x] is the anchor for [align], [centerY] the text's middle, [size] its em size in page pixels. */
data class PageNumberMark(val text: String, val x: Float, val centerY: Float, val align: PageNumberAlign, val size: Float)

/** Comic page geometry: millimetres at a page's dpi, the trim centred on the page, sides by binding. */
object ComicPageLayout {
    private const val MM_PER_INCH = 25.4f
    private const val POINTS_PER_INCH = 72f

    fun mmToPx(mm: Float, dpi: Float): Float = mm * dpi / MM_PER_INCH

    fun ptToPx(points: Float, dpi: Float): Float = points * dpi / POINTS_PER_INCH

    /** Page size for [setup] at [dpi]: the finish size plus bleed on every side, in whole pixels. */
    fun pageSize(setup: ComicSetup, dpi: Float): Pair<Int, Int> =
        mmToPx(setup.trimWidth + 2 * setup.bleed, dpi).roundToInt() to mmToPx(setup.trimHeight + 2 * setup.bleed, dpi).roundToInt()

    /** True when the page at [index] (0-based) is a left-hand page of its spread. */
    fun isLeftPage(setup: ComicSetup, index: Int): Boolean = (index % 2 == 0) == setup.firstPageLeft

    /** Frames on a page of [width] × [height] pixels at [dpi]. The safe area's inner margin is on the spine side. */
    fun frames(setup: ComicSetup, width: Float, height: Float, dpi: Float, index: Int): ComicPageFrames =
        frames(setup, width, height, dpi, isLeftPage(setup, index))

    /** Frames of a single page of [width] × [height] pixels, mirrored for a left-hand page. */
    fun frames(setup: ComicSetup, width: Float, height: Float, dpi: Float, leftPage: Boolean): ComicPageFrames {
        val trimWidth = mmToPx(setup.trimWidth, dpi)
        val trimHeight = mmToPx(setup.trimHeight, dpi)
        val left = (width - trimWidth) / 2f
        val top = (height - trimHeight) / 2f
        val trim = ComicRect(left, top, left + trimWidth, top + trimHeight)
        val bleed = mmToPx(setup.bleed, dpi)
        val inner = mmToPx(setup.safe.inner, dpi)
        val outer = mmToPx(setup.safe.outer, dpi)
        val safe = ComicRect(
            trim.left + if (leftPage) outer else inner,
            trim.top + mmToPx(setup.safe.top, dpi),
            trim.right - if (leftPage) inner else outer,
            trim.bottom - mmToPx(setup.safe.bottom, dpi),
        )
        val border = setup.innerBorderOrDefault
        val innerWidth = mmToPx(border.width, dpi); val innerHeight = mmToPx(border.height, dpi)
        val innerLeft = (width - innerWidth) / 2f + mmToPx(border.offsetX, dpi)
        val innerTop = (height - innerHeight) / 2f + mmToPx(border.offsetY, dpi)
        return ComicPageFrames(ComicRect(trim.left - bleed, trim.top - bleed, trim.right + bleed, trim.bottom + bleed), trim, safe, leftPage,
            inner = ComicRect(innerLeft, innerTop, innerLeft + innerWidth, innerTop + innerHeight))
    }

    fun frames(setup: ComicSetup, page: InkPage, index: Int): ComicPageFrames =
        if (!page.spread) frames(setup, page.width, page.height, page.dpi, index) else spreadFrames(setup, page).let { (left, right) ->
            ComicPageFrames(union(left.bleed, right.bleed), union(left.trim, right.trim), left.safe, leftPage = true,
                secondSafe = right.safe, fold = (left.trim.right + right.trim.left) / 2f, inner = left.inner, secondInner = right.inner)
        }

    /** A spread's left and right halves, each a page with the trim and safe area of one page. */
    fun spreadFrames(setup: ComicSetup, page: InkPage): Pair<ComicPageFrames, ComicPageFrames> {
        val half = (page.width + 2f * mmToPx(setup.bleed, page.dpi)) / 2f
        val left = frames(setup, half, page.height, page.dpi, leftPage = true)
        val right = frames(setup, half, page.height, page.dpi, leftPage = false)
        val shift = page.width - half
        fun ComicRect.shifted() = ComicRect(this.left + shift, this.top, this.right + shift, this.bottom)
        return left to ComicPageFrames(right.bleed.shifted(), right.trim.shifted(), right.safe.shifted(), leftPage = false,
            inner = right.inner?.shifted())
    }

    /**
     * The page numbers of a page whose first number is at [slot] (from 0): one, or two on a spread,
     * where the half read first takes the page's custom number.
     */
    fun pageNumbers(setup: ComicSetup, page: InkPage, slot: Int): List<PageNumberMark> {
        if (!page.spread) return listOfNotNull(pageNumber(setup, frames(setup, page, slot), page.dpi, slot, page.customNumber))
        val (left, right) = spreadFrames(setup, page)
        val (first, second) = if (setup.binding == ComicBinding.LEFT) left to right else right to left
        return listOfNotNull(pageNumber(setup, first, page.dpi, slot, page.customNumber), pageNumber(setup, second, page.dpi, slot + 1, null))
    }

    private fun union(a: ComicRect, b: ComicRect) = ComicRect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))

    /** The page's number text: its own custom number, else its place counted from the start number. */
    fun numberText(setup: ComicSetup, index: Int, customNumber: String?): String =
        customNumber?.trim()?.takeIf { it.isNotEmpty() } ?: (setup.numbers.startAt + index).toString()

    /**
     * Where the page number goes: in the margin between trim and safe area (inside) or in the bleed
     * (outside), lined up with the safe area's outer or inner edge, mirrored on left and right pages.
     */
    fun pageNumber(setup: ComicSetup, frames: ComicPageFrames, dpi: Float, index: Int, customNumber: String?): PageNumberMark? {
        val numbers = setup.numbers
        if (!numbers.show) return null
        val (trim, safe, bleed) = Triple(frames.trim, frames.safe, frames.bleed)
        val centerY = when (numbers.place) {
            PageNumberPlace.INSIDE -> if (numbers.edge == PageNumberEdge.TOP) (trim.top + safe.top) / 2f else (safe.bottom + trim.bottom) / 2f
            PageNumberPlace.OUTSIDE -> if (numbers.edge == PageNumberEdge.TOP) (bleed.top + trim.top) / 2f else (trim.bottom + bleed.bottom) / 2f
        }
        val outerOnLeft = frames.leftPage
        val (x, align) = when (numbers.side) {
            PageNumberSide.CENTER -> (trim.left + trim.right) / 2f to PageNumberAlign.CENTER
            PageNumberSide.OUTER -> if (outerOnLeft) safe.left to PageNumberAlign.LEFT else safe.right to PageNumberAlign.RIGHT
            PageNumberSide.INNER -> if (outerOnLeft) safe.right to PageNumberAlign.RIGHT else safe.left to PageNumberAlign.LEFT
        }
        return PageNumberMark(numberText(setup, index, customNumber), x, centerY, align, ptToPx(numbers.fontSize, dpi))
    }

    /** Guides for the canvas, in fractions of the page's visible (cropped) area, showing [marks]; null when hidden. */
    fun guides(document: InkDocument, page: InkPage, marks: ComicMarks = ComicMarks()): ComicPageFrames? {
        if (!marks.any) return null
        val setup = document.comic?.takeIf { it.showGuides && document.kind != DocumentKind.PIXEL } ?: return null
        val index = document.pages.indexOfFirst { it.id == page.id }.takeIf { it >= 0 } ?: return null
        val frames = frames(setup, page, PageSpreads.slotIndex(document.pages, index))
        val crop = PageCropTransform.normalized(page.crop)
        val left = crop.left * page.width
        val top = crop.top * page.height
        val width = PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
        val height = PageCropTransform.visibleHeight(page).coerceAtLeast(1f)
        fun visible(rect: ComicRect) = ComicRect((rect.left - left) / width, (rect.top - top) / height, (rect.right - left) / width, (rect.bottom - top) / height)
        return ComicPageFrames(visible(frames.bleed), visible(frames.trim), visible(frames.safe), frames.leftPage,
            frames.secondSafe?.let(::visible), frames.fold?.let { (it - left) / width },
            frames.inner?.let(::visible), frames.secondInner?.let(::visible), marks)
    }

    /**
     * Crop marks (CSP's trim marks) as line segments x1, y1, x2, y2 in the same units as [frames]:
     * at each trim corner, a line along the trim edge out through the bleed to the bleed edge.
     */
    fun cropMarks(frames: ComicPageFrames): List<FloatArray> {
        val trim = frames.trim; val bleed = frames.bleed
        return listOf(trim.left to trim.top, trim.right to trim.top, trim.left to trim.bottom, trim.right to trim.bottom).flatMap { (x, y) ->
            val outX = if (x == trim.left) bleed.left else bleed.right
            val outY = if (y == trim.top) bleed.top else bleed.bottom
            listOf(floatArrayOf(outX, y, x, y), floatArrayOf(x, outY, x, y))
        }
    }

    /** [page] resized to the comic page size of [setup] at [dpi]; meant for new, empty pages. */
    fun sized(page: InkPage, setup: ComicSetup, dpi: Float): InkPage {
        val (width, height) = pageSize(setup, dpi)
        return page.copy(width = width.toFloat(), height = height.toFloat(), dpi = dpi, crop = PageCrop(), backgroundFrame = null)
    }

    /** [document] as a comic: [setup] stored and every page sized for it at [dpi]. Used on new, empty files. */
    fun started(document: InkDocument, setup: ComicSetup, dpi: Float): InkDocument {
        require(setup.problem() == null) { "Invalid page setup" }
        require(document.kind != DocumentKind.PIXEL) { "Pixel files have no page setup" }
        val (width, height) = pageSize(setup, dpi)
        require(width in DocumentKinds.canvasSides && height in DocumentKinds.canvasSides) { "Page is too large at this resolution" }
        return document.copy(comic = setup, pages = document.pages.map { sized(it, setup, dpi) })
    }

    /** A page added to a comic notebook takes the comic page size at the last page's dpi. */
    fun newPage(document: InkDocument, page: InkPage): InkPage {
        val setup = document.comic ?: return page
        if (document.kind != DocumentKind.NOTEBOOK) return page
        return sized(page, setup, document.pages.lastOrNull()?.dpi ?: page.dpi)
    }
}
