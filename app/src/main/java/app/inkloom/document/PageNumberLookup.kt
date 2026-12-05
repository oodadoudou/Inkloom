package app.inkloom.document

import java.util.Locale

/** Resolves a typed page number the way the pages panel labels pages. */
object PageNumberLookup {
    /** The label of a plain notebook's page at [index]: its custom number, else its position ("3–4" for a spread). */
    fun label(pages: List<InkPage>, index: Int): String = PageSpreads.label(pages, index)

    /**
     * The label the page lists show for the page at [index]: a cover's name from [coverName]; in a
     * comic its page number as the comic numbers its body pages; else its custom number or position ("3–4" for a spread).
     */
    fun label(document: InkDocument, index: Int, coverName: (CoverPage) -> String): String {
        val page = document.pages.getOrNull(index) ?: return ""
        page.cover?.let { return coverName(it) }
        return BookPageNumbers.label(document, index) ?: PageSpreads.label(document.pages, index)
    }

    /**
     * An exact custom page number (ignoring case and surrounding spaces) wins, so a notebook that
     * numbers its pages "i, ii, 1, 2" jumps to the page labelled "2". Otherwise a whole number
     * selects that position, counting from 1; in a comic, its page numbers, the covers not counted.
     */
    fun resolve(document: InkDocument, input: String): String? =
        if (document.comic != null) BookPageNumbers.find(document, input)?.let { document.pages[it].id } else resolve(document.pages, input)

    /** The page labelled [input] among plain [pages]: a custom number, else a position counting from 1. */
    fun resolve(pages: List<InkPage>, input: String): String? {
        val query = input.trim()
        if (query.isEmpty()) return null
        val key = query.lowercase(Locale.ROOT)
        pages.firstOrNull { it.customNumber?.trim()?.lowercase(Locale.ROOT) == key }?.let { return it.id }
        val position = query.toIntOrNull() ?: return null
        // A spread counts as two pages.
        return PageSpreads.pageAtSlot(pages, position - 1)?.let { pages[it].id }
    }
}
