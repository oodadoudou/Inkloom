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
            val leftWide = resized(assets, left, width, left.height, CanvasAnchor.LEFT).also(releases::add).edit.after
            val rightWide = resized(assets, right, width, left.height, CanvasAnchor.RIGHT).also(releases::add).edit.after
            val spread = PageSpreads.merged(
                PageSpreads.shiftedX(leftWide, left.width / width, 0f),
                PageSpreads.shiftedX(rightWide, right.width / width, (width - right.width) / width),
                id = earlier.id, title = earlier.title, customNumber = earlier.customNumber)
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
            fun half(crop: PageCrop, id: String): InkPage {
                val source = spread.copy(id = id, crop = crop, spread = false)
                val width = (spread.width * (crop.right - crop.left)).roundToInt().toFloat()
                val after = resized(assets, source, width, spread.height, CanvasAnchor.CENTER).also(releases::add).edit.after
                val scale = 1f / (crop.right - crop.left)
                return PageSpreads.trimmed(PageSpreads.shiftedX(after.copy(backgroundFrame = null, backgroundSourceCrop = null), scale, -crop.left * scale))
            }
            val left = half(leftCrop, if (leftFirst) spread.id else secondId)
            val right = half(rightCrop, if (leftFirst) secondId else spread.id)
            val (first, second) = if (leftFirst) left to right else right to left
            val pages = document.pages.flatMap { page ->
                if (page.id != spread.id) listOf(page) else listOf(first, second.copy(customNumber = null))
            }
            return Prepared(document.copy(pages = pages), listOf(first.id, second.id)) { releases.forEach(AutoCloseable::close) }
        } catch (failure: Throwable) { releases.forEach(AutoCloseable::close); throw failure as? SpreadException ?: SpreadException(null, failure) }
    }

    private fun resized(assets: DocumentAssetService, page: InkPage, width: Float, height: Float, anchor: CanvasAnchor): PreparedPageGeometry {
        val prepared = assets.prepareCanvasSize(page, CanvasSizeRequest(width, height, page.dpi, anchor = anchor))
        // A paper background fills the whole new page.
        val after = prepared.edit.after.let { if (it.background is PageBackground.Paper) it.copy(backgroundFrame = null, backgroundSourceCrop = null) else it }
        return PreparedPageGeometry(PageGeometryEdit(prepared.edit.before, after), prepared::close)
    }
}
