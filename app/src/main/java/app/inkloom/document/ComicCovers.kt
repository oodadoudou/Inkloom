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

    /** Whether going from [before] to [after] changes the size pages are made at: trim, bleed or spine, or a plain file made a comic. */
    fun resizes(before: ComicSetup?, after: ComicSetup?): Boolean = after != null && (before == null ||
        before.trimWidth != after.trimWidth || before.trimHeight != after.trimHeight || before.bleed != after.bleed || before.cover != after.cover)
}
