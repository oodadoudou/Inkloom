package app.inkloom.document

/** CSP's cover pages: added, kept or turned back into body pages as the page setup asks. */
object ComicCovers {
    /** The cover pages [layout] adds before the body pages, and after them. */
    fun roles(layout: CoverLayout): Pair<List<CoverPage>, List<CoverPage>> = when (layout) {
        CoverLayout.SPREAD -> listOf(CoverPage.SPREAD, CoverPage.INSIDE_FRONT) to listOf(CoverPage.INSIDE_BACK)
        CoverLayout.SEPARATE -> listOf(CoverPage.FRONT, CoverPage.INSIDE_FRONT) to listOf(CoverPage.INSIDE_BACK, CoverPage.BACK)
    }

    /**
     * [document]'s pages under [setup]: without a cover setting its cover pages become body pages (as
     * CSP's turning Cover page off does); with one, a book without covers gets them, made by
     * [blank] (a title and its cover role) at [dpi]. A book that has covers keeps them.
     */
    fun applied(document: InkDocument, setup: ComicSetup?, dpi: Float, blank: (String, CoverPage) -> InkPage): List<InkPage> {
        val cover = setup?.cover
        if (cover == null) return document.pages.map { if (it.cover == null) it else it.copy(cover = null) }
        if (document.pages.any { it.cover != null }) return document.pages
        val (before, after) = roles(cover.layout)
        val bodies = document.pages.count { it.cover == null }
        fun made(role: CoverPage): InkPage {
            val page = blank(title(role), role).copy(cover = role, spread = role == CoverPage.SPREAD)
            val (width, height) = if (role == CoverPage.SPREAD) ComicPageLayout.coverSpreadSize(setup, dpi, bodies) else ComicPageLayout.pageSize(setup, dpi)
            return page.copy(width = width.toFloat(), height = height.toFloat(), dpi = dpi, crop = PageCrop(), backgroundFrame = null)
        }
        return before.map(::made) + document.pages + after.map(::made)
    }

    private val leading = listOf(CoverPage.SPREAD, CoverPage.FRONT, CoverPage.INSIDE_FRONT)
    private val trailing = listOf(CoverPage.INSIDE_BACK, CoverPage.BACK)

    /**
     * [pages] with the covers in their places, as CSP's page manager keeps them: the front covers
     * first, the back covers last and every body page between, in its order. A second page with
     * a cover role already taken (a duplicated cover) is a body page.
     */
    fun ordered(pages: List<InkPage>): List<InkPage> {
        if (pages.none { it.cover != null }) return pages
        val taken = hashSetOf<CoverPage>()
        val roled = pages.map { page -> page.cover?.takeUnless(taken::add)?.let { page.copy(cover = null) } ?: page }
        val front = roled.filter { it.cover in leading }.sortedBy { leading.indexOf(it.cover) }
        val back = roled.filter { it.cover in trailing }.sortedBy { trailing.indexOf(it.cover) }
        val result = front + roled.filter { it.cover == null } + back
        return if (result == pages) pages else result
    }

    /** The cover pages for the 3D preview, by page index. */
    fun bookCovers(pages: List<InkPage>): BookCoverPages {
        fun index(role: CoverPage) = pages.indexOfFirst { it.cover == role }.takeIf { it >= 0 }
        return BookCoverPages(cover = index(CoverPage.SPREAD) ?: index(CoverPage.FRONT), insideFront = index(CoverPage.INSIDE_FRONT),
            insideBack = index(CoverPage.INSIDE_BACK), back = index(CoverPage.BACK))
    }

    private fun title(role: CoverPage) = when (role) {
        CoverPage.FRONT, CoverPage.SPREAD -> "Cover"
        CoverPage.INSIDE_FRONT -> "Inside cover"
        CoverPage.INSIDE_BACK -> "Inside back cover"
        CoverPage.BACK -> "Back cover"
    }

    /**
     * Whether going from [before] to [after] switches the covers of [document] between one spread
     * cover and separate front and back covers, which CSP rebuilds from the covers already drawn.
     */
    fun relayouts(document: InkDocument, before: ComicSetup?, after: ComicSetup?): Boolean {
        val from = before?.cover?.layout ?: return false
        val to = after?.cover?.layout ?: return false
        val shown = document.pages.mapNotNullTo(hashSetOf()) { it.cover }
        return from != to && (if (to == CoverLayout.SEPARATE) CoverPage.SPREAD in shown else CoverPage.FRONT in shown)
    }

    /** The front cover lies on the right of a spread cover in a left-bound book, on the left in a right-bound one. */
    fun frontOnRight(document: InkDocument): Boolean = PageSpreads.binding(document).first == ComicBinding.LEFT

    /**
     * The left and right halves of a spread cover [width] px wide made under [setup]: each a whole cover
     * with its bleed, measured from its outer edge, so the spine between them is left out.
     */
    fun coverHalves(setup: ComicSetup, dpi: Float, width: Float): Pair<PageCrop, PageCrop> {
        val half = (ComicPageLayout.pageSize(setup, dpi).first / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return PageCrop(right = half) to PageCrop(left = 1f - half)
    }

    /** The spread cover's width when [front] and [back] join, made under [before], with [after]'s spine for [bodies] pages. */
    fun joinedWidth(front: InkPage, back: InkPage?, before: ComicSetup, after: ComicSetup, bodies: Int): Float {
        val bleed = ComicPageLayout.mmToPx(before.bleed, front.dpi)
        val spine = ComicPageLayout.mmToPx(after.cover?.spine(bodies) ?: 0f, front.dpi)
        return kotlin.math.round(front.width + (back?.width ?: front.width) - 2 * bleed + spine)
    }

    /** [pages] with the spread cover [spreadId] replaced by [front] in its place and [back] after the inside back cover. */
    fun separated(pages: List<InkPage>, spreadId: String, front: InkPage, back: InkPage): List<InkPage> {
        val rest = pages.map { if (it.id == spreadId) front.copy(cover = CoverPage.FRONT, spread = false, title = title(CoverPage.FRONT)) else it }
        val at = rest.indexOfLast { it.cover == CoverPage.INSIDE_BACK }.let { if (it < 0) rest.size else it + 1 }
        return rest.toMutableList().apply { add(at, back.copy(cover = CoverPage.BACK, spread = false, title = title(CoverPage.BACK))) }
    }

    /** [pages] with the front cover [frontId] replaced by [spread] and the back cover [backId] gone. */
    fun joined(pages: List<InkPage>, frontId: String, backId: String?, spread: InkPage): List<InkPage> = pages.mapNotNull { page ->
        when (page.id) {
            frontId -> spread.copy(cover = CoverPage.SPREAD, spread = true, title = title(CoverPage.SPREAD))
            backId -> null
            else -> page
        }
    }

    /**
     * Whether the spread cover of [after] must widen or narrow because body pages were added or removed
     * since [before]: its spine is estimated from the number of body pages rather than set.
     */
    fun spineMoves(before: InkDocument, after: InkDocument): Boolean {
        val setup = after.comic ?: return false
        if (setup.cover?.let { it.layout == CoverLayout.SPREAD && !it.specifySpine } != true) return false
        val spread = after.pages.firstOrNull { it.cover == CoverPage.SPREAD } ?: return false
        if (before.pages.count { it.cover == null } == after.pages.count { it.cover == null }) return false
        return ComicPageLayout.targetSize(after, setup, spread).first.toFloat() != spread.width
    }

    /** Whether going from [before] to [after] changes the size pages are made at: trim, bleed or spine, or a plain file made a comic. */
    fun resizes(before: ComicSetup?, after: ComicSetup?): Boolean = after != null && (before == null ||
        before.trimWidth != after.trimWidth || before.trimHeight != after.trimHeight || before.bleed != after.bleed || before.cover != after.cover)
}
