package app.inkloom.document

/** The page numbers the 3D book preview shows and goes to: a comic's pages counted without its covers, as its page numbers run. */
object BookPageNumbers {
    /** Page [index]'s number ("3–4" for a spread), or null for a cover page. */
    fun label(document: InkDocument, index: Int): String? {
        val page = document.pages.getOrNull(index)?.takeIf { it.cover == null } ?: return null
        val setup = document.comic ?: return PageSpreads.label(document.pages, index)
        val slot = ComicPageLayout.bodySlot(document, index) ?: return null
        val first = ComicPageLayout.numberText(setup, slot, page.customNumber)
        return if (page.spread && page.customNumber == null) "$first–${ComicPageLayout.numberText(setup, slot + 1, null)}" else first
    }

    /** How many numbered pages there are; a spread counts as two. */
    fun count(document: InkDocument): Int = document.pages.filter { it.cover == null }.sumOf { PageSpreads.slots(it) }

    /** The page numbered [input]: one labelled so, else the one at that position among the numbered pages. */
    fun find(document: InkDocument, input: String): Int? {
        val query = input.trim()
        if (query.isEmpty()) return null
        document.pages.indices.firstOrNull { index ->
            label(document, index)?.split("–")?.any { it.trim().equals(query, ignoreCase = true) } == true
        }?.let { return it }
        val position = query.toIntOrNull()?.takeIf { it > 0 } ?: return null
        var seen = 0
        document.pages.forEachIndexed { index, page ->
            if (page.cover != null) return@forEachIndexed
            seen += PageSpreads.slots(page)
            if (position <= seen) return index
        }
        return null
    }
}
