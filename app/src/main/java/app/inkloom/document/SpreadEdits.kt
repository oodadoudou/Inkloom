package app.inkloom.document

import java.util.UUID
import kotlin.math.roundToInt

/** A spread problem the page rail names; [problem] is null when the canvas could not be resized. */
class SpreadException(val problem: SpreadProblem?, cause: Throwable? = null) :
    IllegalArgumentException(problem?.name ?: cause?.message ?: "Spread failed", cause)

/**
 * Combining two pages into a spread and splitting a spread back, through the canvas resize so
 * pixels, masks, lines, rulers, objects and frames all move together. The result is the whole
 * notebook; its new assets stay reserved until [Prepared] is closed after it is saved.
 */
internal object SpreadEdits {
    class Prepared(val document: InkDocument, val pageIds: List<String>, private val release: () -> Unit) : AutoCloseable {
        override fun close() = release()
    }

    fun combine(assets: DocumentAssetService, document: InkDocument, firstId: String, secondId: String): Prepared {
        PageSpreads.combineProblem(document, firstId, secondId)?.let { throw SpreadException(it) }
        val earlier = document.pages.first { it.id == firstId || it.id == secondId }
        val later = document.pages.first { (it.id == firstId || it.id == secondId) && it.id != earlier.id }
        val (left, right) = PageSpreads.sides(document, firstId, secondId)
        val width = (left.width + right.width - PageSpreads.overlap(document, left)).roundToInt().toFloat()
        val releases = mutableListOf<AutoCloseable>()
        try {
            val spread = join(assets, left, right, width, earlier, releases)
            val pages = document.pages.mapNotNull { page -> when (page.id) { earlier.id -> spread; later.id -> null; else -> page } }
            return Prepared(document.copy(pages = pages), listOf(spread.id)) { releases.forEach(AutoCloseable::close) }
        } catch (failure: Throwable) { releases.forEach(AutoCloseable::close); throw failure as? SpreadException ?: SpreadException(null, failure) }
    }

    fun split(assets: DocumentAssetService, document: InkDocument, pageId: String): Prepared {
        val spread = document.pages.firstOrNull { it.id == pageId } ?: throw SpreadException(SpreadProblem.NOT_SPREAD)
        if (!spread.spread) throw SpreadException(SpreadProblem.NOT_SPREAD)
        if (spread.cover != null) throw SpreadException(SpreadProblem.COVER)
        if (spread.crop != PageCrop()) throw SpreadException(SpreadProblem.CROPPED)
        val (leftCrop, rightCrop) = PageSpreads.halfCrops(spread.width, PageSpreads.overlap(document, spread))
        val leftFirst = PageSpreads.binding(document).first == ComicBinding.LEFT
        val secondId = UUID.randomUUID().toString()
        val releases = mutableListOf<AutoCloseable>()
        try {
            val left = cut(assets, spread, leftCrop, if (leftFirst) spread.id else secondId, releases)
            val right = cut(assets, spread, rightCrop, if (leftFirst) secondId else spread.id, releases)
            val (first, second) = if (leftFirst) left to right else right to left
            val pages = document.pages.flatMap { page ->
                if (page.id != spread.id) listOf(page) else listOf(first, second.copy(customNumber = null))
            }
            return Prepared(document.copy(pages = pages), listOf(first.id, second.id)) { releases.forEach(AutoCloseable::close) }
        } catch (failure: Throwable) { releases.forEach(AutoCloseable::close); throw failure as? SpreadException ?: SpreadException(null, failure) }
    }

    /**
     * CSP's switch of cover layout in Change page settings: a spread cover is cut into the front and back
     * covers it shows, or the front and back covers join into one spread cover with [after]'s spine.
     * The pages keep [before]'s size; the page setup's resize brings them to [after]'s.
     */
    fun relayoutCovers(assets: DocumentAssetService, document: InkDocument, before: ComicSetup, after: ComicSetup): Prepared {
        val releases = mutableListOf<AutoCloseable>()
        val frontOnRight = ComicCovers.frontOnRight(document)
        try {
            val pages = if (after.cover?.layout == CoverLayout.SEPARATE) {
                val spread = document.pages.first { it.cover == CoverPage.SPREAD }
                val (leftCrop, rightCrop) = ComicCovers.coverHalves(before, spread.dpi, spread.width)
                val front = cut(assets, spread, if (frontOnRight) rightCrop else leftCrop, spread.id, releases)
                val back = cut(assets, spread, if (frontOnRight) leftCrop else rightCrop, UUID.randomUUID().toString(), releases)
                ComicCovers.separated(document.pages, spread.id, front, back.copy(customNumber = null))
            } else {
                val front = document.pages.first { it.cover == CoverPage.FRONT }
                val back = document.pages.firstOrNull { it.cover == CoverPage.BACK }
                val width = ComicCovers.joinedWidth(front, back, before, after, document.pages.count { it.cover == null })
                val spread = if (back == null) {
                    val anchor = if (frontOnRight) CanvasAnchor.RIGHT else CanvasAnchor.LEFT
                    resized(assets, front, width, front.height, anchor).also(releases::add).edit.after
                        .let { PageSpreads.shiftedX(it, front.width / width, if (frontOnRight) (width - front.width) / width else 0f) }
                } else {
                    val (left, right) = if (frontOnRight) back to front else front to back
                    join(assets, left, right, width, front, releases)
                }
                ComicCovers.joined(document.pages, front.id, back?.id, spread)
            }
            val ids = pages.filter { it.cover == CoverPage.SPREAD || it.cover == CoverPage.FRONT || it.cover == CoverPage.BACK }.map { it.id }
            return Prepared(document.copy(pages = pages), ids) { releases.forEach(AutoCloseable::close) }
        } catch (failure: Throwable) { releases.forEach(AutoCloseable::close); throw failure as? SpreadException ?: SpreadException(null, failure) }
    }

    /** [left] and [right] side by side on one page [width] wide, named after [named]. */
    private fun join(assets: DocumentAssetService, left: InkPage, right: InkPage, width: Float, named: InkPage, releases: MutableList<AutoCloseable>): InkPage {
        val leftWide = resized(assets, left, width, left.height, CanvasAnchor.LEFT).also(releases::add).edit.after
        val rightWide = resized(assets, right, width, left.height, CanvasAnchor.RIGHT).also(releases::add).edit.after
        return PageSpreads.merged(
            PageSpreads.shiftedX(leftWide, left.width / width, 0f),
            PageSpreads.shiftedX(rightWide, right.width / width, (width - right.width) / width),
            id = named.id, title = named.title, customNumber = named.customNumber)
    }

    /** The part [crop] of [spread] as a page of its own with the ID [id]. */
    private fun cut(assets: DocumentAssetService, spread: InkPage, crop: PageCrop, id: String, releases: MutableList<AutoCloseable>): InkPage {
        val source = spread.copy(id = id, crop = crop, spread = false)
        val width = (spread.width * (crop.right - crop.left)).roundToInt().toFloat()
        val after = resized(assets, source, width, spread.height, CanvasAnchor.CENTER).also(releases::add).edit.after
        val scale = 1f / (crop.right - crop.left)
        return PageSpreads.trimmed(PageSpreads.shiftedX(after.copy(backgroundFrame = null, backgroundSourceCrop = null), scale, -crop.left * scale))
    }

    private fun resized(assets: DocumentAssetService, page: InkPage, width: Float, height: Float, anchor: CanvasAnchor): PreparedPageGeometry {
        val prepared = assets.prepareCanvasSize(page, CanvasSizeRequest(width, height, page.dpi, anchor = anchor))
        // A paper background fills the whole new page.
        val after = prepared.edit.after.let { if (it.background is PageBackground.Paper) it.copy(backgroundFrame = null, backgroundSourceCrop = null) else it }
        return PreparedPageGeometry(PageGeometryEdit(prepared.edit.before, after), prepared::close)
    }
}
