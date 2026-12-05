package app.inkloom.document

import java.util.UUID

/** One opening of the book as the page rail shows it: the page index on each side; a spread fills both. */
data class SpreadOpening(val left: Int?, val right: Int?) {
    val spread: Boolean get() = left != null && left == right
}

/** Why two pages cannot become a spread, or a page cannot be split. */
enum class SpreadProblem { NOT_ADJACENT, ALREADY_SPREAD, NOT_SPREAD, CROPPED, BACKGROUND, SIZE, NOT_FACING, COVER }

/**
 * Two-page spreads (CSP's Combine into spread): a spread page is both facing pages side by side,
 * counted as two page numbers. Pages pair into openings by binding, as in the 3D book preview.
 */
object PageSpreads {
    fun slots(page: InkPage): Int = if (page.spread) 2 else 1

    /** The page number position (from 0, a spread counting two) where `pages[index]` starts. */
    fun slotIndex(pages: List<InkPage>, index: Int): Int = pages.take(index).sumOf(::slots)

    /** The index of the page holding position [slot], or null past the end. */
    fun pageAtSlot(pages: List<InkPage>, slot: Int): Int? {
        var start = 0
        pages.forEachIndexed { index, page ->
            if (slot in start until start + slots(page)) return index
            start += slots(page)
        }
        return null
    }

    /** The page rail's label: the custom number, else the position, "3–4" for a spread. */
    fun label(pages: List<InkPage>, index: Int): String {
        val page = pages[index]
        page.customNumber?.let { return it }
        val first = slotIndex(pages, index) + 1
        return if (page.spread) "$first–${first + 1}" else "$first"
    }

    /** Binding and first-page side: the comic setup's, else a left-bound book opening on the right. */
    fun binding(document: InkDocument): Pair<ComicBinding, Boolean> =
        document.comic?.let { it.binding to it.firstPageLeft } ?: (ComicBinding.LEFT to false)

    fun openings(document: InkDocument): List<SpreadOpening> =
        binding(document).let { (binding, firstLeft) -> openings(document.pages, binding, firstLeft) }

    /**
     * The openings in reading order, paired by [BookLayout]. A spread always fills one opening: when
     * it would straddle two, the page before it stands alone.
     */
    fun openings(pages: List<InkPage>, binding: ComicBinding, firstPageLeft: Boolean): List<SpreadOpening> {
        // BookLayout lays a left-bound book out; a right-bound one is its mirror image.
        val firstFaceFirst = firstPageLeft != (binding == ComicBinding.RIGHT)
        val lead = if (firstFaceFirst) 1 else 0
        val faces = ArrayList<Int?>()
        pages.forEachIndexed { index, page ->
            // An opening shows faces 2k - 1 and 2k of BookLayout's list; a spread starts on an odd one.
            if (page.spread && (faces.size + lead) % 2 == 0) faces += null
            repeat(slots(page)) { faces += index }
        }
        val leaves = BookLayout.leaves(faces.size, cover = false, firstPageOnLeft = firstFaceFirst)
        return (0..leaves.size).mapNotNull { turned ->
            val (first, second) = BookLayout.opening(leaves, turned)
            fun page(face: BookFace?): Int? = (face as? BookFace.Page)?.let { faces[it.index] }
            val a = page(first); val b = page(second)
            when {
                a == null && b == null -> null
                binding == ComicBinding.LEFT -> SpreadOpening(a, b)
                else -> SpreadOpening(b, a)
            }
        }
    }

    /** Pixels the two halves of a comic spread share: both inner bleeds, which overlap at the fold. */
    fun overlap(document: InkDocument, page: InkPage): Float =
        document.comic?.let { 2f * ComicPageLayout.mmToPx(it.bleed, page.dpi) } ?: 0f

    /** The page after [pageId] in reading order, if the two could become a spread. */
    fun partner(document: InkDocument, pageId: String): String? {
        val index = document.pages.indexOfFirst { it.id == pageId }
        val next = document.pages.getOrNull(index + 1) ?: return null
        return next.id.takeIf { index >= 0 && combineProblem(document, pageId, next.id) == null }
    }

    fun combineProblem(document: InkDocument, firstId: String, secondId: String): SpreadProblem? {
        val i = document.pages.indexOfFirst { it.id == firstId }
        val j = document.pages.indexOfFirst { it.id == secondId }
        if (i < 0 || j < 0 || kotlin.math.abs(i - j) != 1) return SpreadProblem.NOT_ADJACENT
        val a = document.pages[i]; val b = document.pages[j]
        return when {
            a.spread || b.spread -> SpreadProblem.ALREADY_SPREAD
            // As in CSP: covers have their own spread layout, and only the two pages of one opening combine.
            a.cover != null || b.cover != null -> SpreadProblem.COVER
            openings(document).none { setOf(it.left, it.right) == setOf(i, j) } -> SpreadProblem.NOT_FACING
            a.crop != PageCrop() || b.crop != PageCrop() -> SpreadProblem.CROPPED
            a.background !is PageBackground.Paper || b.background !is PageBackground.Paper -> SpreadProblem.BACKGROUND
            kotlin.math.abs(a.height - b.height) > .5f || a.dpi != b.dpi || a.pixelArt || b.pixelArt -> SpreadProblem.SIZE
            else -> null
        }
    }

    /** The earlier and the later page, and which of them goes on the left, by binding. */
    fun sides(document: InkDocument, firstId: String, secondId: String): Pair<InkPage, InkPage> {
        val pair = document.pages.filter { it.id == firstId || it.id == secondId }
        require(pair.size == 2) { "Choose two pages" }
        val (earlier, later) = pair
        return if (binding(document).first == ComicBinding.LEFT) earlier to later else later to earlier
    }

    /** The visible parts of a spread [width] wide that make its left and right pages. */
    fun halfCrops(width: Float, overlap: Float): Pair<PageCrop, PageCrop> {
        val half = (width + overlap) / 2f
        return PageCrop(right = (half / width).coerceIn(0f, 1f)) to PageCrop(left = ((width - half) / width).coerceIn(0f, 1f))
    }

    /** A spread's two pages for export, in reading order, as crops of the spread; other pages as they are. */
    fun exportPages(document: InkDocument, page: InkPage): List<InkPage> {
        if (!page.spread) return listOf(page)
        val (left, right) = halfCrops(page.width, overlap(document, page))
        // Each half keeps the export range's crop (crop marks or bleed) on its side.
        fun within(half: PageCrop) = PageCrop(maxOf(page.crop.left, half.left), page.crop.top, minOf(page.crop.right, half.right), page.crop.bottom)
        val halves = listOf(page.copy(crop = within(left), spread = false), page.copy(crop = within(right), spread = false))
        return if (binding(document).first == ComicBinding.LEFT) halves else halves.asReversed()
    }

    /**
     * One spread from [left] and [right], already the spread's size: the right page's layers go on
     * top with new IDs (its background layer is dropped), and its objects follow them.
     */
    fun merged(left: InkPage, right: InkPage, id: String, title: String, customNumber: String?,
               nextId: () -> String = { UUID.randomUUID().toString() }): InkPage {
        val ids = right.layers.filter { it.role != LayerRole.BACKGROUND }.associate { it.id to nextId() }
        val layers = right.layers.filter { it.id in ids }.map { layer ->
            layer.copy(id = ids.getValue(layer.id), parentId = layer.parentId?.let { ids[it] ?: it },
                frameBorderOf = layer.frameBorderOf?.let { ids[it] ?: it })
        }
        val elements = right.elements.map { element -> ids[element.layerId]?.let { onLayer(element, it) } ?: element }
        return left.copy(id = id, title = title, customNumber = customNumber, spread = true,
            layers = left.layers + layers, elements = left.elements + elements,
            tags = (left.tags + right.tags).distinct(), bookmarked = left.bookmarked || right.bookmarked,
            savedSelections = left.savedSelections + right.savedSelections.map { it.copy(id = nextId()) },
            backgroundFrame = null, backgroundSourceCrop = null, soloLayerId = null, soloKeptLayerIds = emptySet(), soloVisibilityBefore = emptyMap())
    }

    /**
     * [page] after its content moved along x as `x' = x × [scale] + [offset]` (page fractions):
     * frames and generator positions, which the canvas resize does not move.
     */
    fun shiftedX(page: InkPage, scale: Float, offset: Float): InkPage {
        fun x(value: Float) = value * scale + offset
        return page.copy(layers = page.layers.map { layer ->
            layer.copy(
                frame = layer.frame?.let { border -> border.copy(frames = border.frames.map { frame ->
                    frame.copy(points = frame.points.mapIndexed { i, v -> if (i % 2 == 0) x(v) else v })
                }) },
                generator = when (val generator = layer.generator) {
                    is LayerGenerator.Gradient -> generator.copy(startX = x(generator.startX), endX = x(generator.endX))
                    is LayerGenerator.EffectLines -> generator.copy(centerX = x(generator.centerX), innerWidth = generator.innerWidth * scale)
                    is LayerGenerator.ImageMaterial -> generator.copy(centerX = x(generator.centerX))
                    else -> generator
                },
            )
        })
    }

    /**
     * A half of a split spread: frames left entirely outside the page are dropped, and a frame
     * folder left with none becomes an ordinary folder (its mask stays). Objects centred outside go.
     */
    fun trimmed(page: InkPage): InkPage {
        val emptied = mutableSetOf<String>()
        val layers = page.layers.map { layer ->
            val border = layer.frame ?: return@map layer
            val kept = border.frames.filter { frame -> (0 until frame.count).any { frame.x(it) > 0f } && (0 until frame.count).any { frame.x(it) < 1f } }
            if (kept.isEmpty()) { emptied += layer.id; layer.copy(frame = null) } else layer.copy(frame = border.copy(frames = kept))
        }.filterNot { it.frameBorderOf in emptied }
        val elements = page.elements.filter { element ->
            val centre = element.x + element.width / 2f / page.width.coerceAtLeast(1f)
            centre in 0f..1f
        }
        return page.copy(layers = layers, elements = elements)
    }

    /** The same object (its ID kept, so balloon links hold) on the layer [layerId]. */
    private fun onLayer(element: PageElement, layerId: String): PageElement = when (element) {
        is PageElement.Text -> element.copy(layerId = layerId); is PageElement.Sticky -> element.copy(layerId = layerId)
        is PageElement.Shape -> element.copy(layerId = layerId); is PageElement.Image -> element.copy(layerId = layerId)
        is PageElement.Fill -> element.copy(layerId = layerId); is PageElement.Link -> element.copy(layerId = layerId)
        is PageElement.Balloon -> element.copy(layerId = layerId)
    }
}
