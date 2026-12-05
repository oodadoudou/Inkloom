package app.inkloom.document

/** CSP's Batch export Page range: every page, only the cover pages, or only the body pages. */
enum class PageRange { ALL, COVERS, BODY }

/**
 * What a batch export or PDF writes: the [range] of pages, the file name [prefix], and CSP's Output
 * image items (drafts are the export's own option; crop marks, inner border and safety margin its
 * comic marks).
 */
data class PageOutputOptions(
    val range: PageRange = PageRange.ALL,
    val prefix: String = "",
    val text: Boolean = true,
    val storyInformation: Boolean = false,
    val folio: Boolean = true,
    /** CSP's Export range: the entire page, or cropped to the crop marks or the bleed. */
    val crop: ExportRange = ExportRange.PAGE,
)

object PageOutput {
    /** The pages [options] picks from [document], each with the folio, story information and [marks] it asks for, and without text when it is off. */
    fun pages(document: InkDocument, options: PageOutputOptions, marks: ComicMarks = ComicMarks.NONE): List<InkPage> =
        // A range kept from a file with covers means every page in a file without them, where the row is hidden.
        document.pages.filter { page -> document.pages.none { it.cover != null } || when (options.range) {
            PageRange.ALL -> true
            PageRange.COVERS -> page.cover != null
            PageRange.BODY -> page.cover == null
        } }.map { source ->
            var page = source
            if (!options.text) page = page.copy(elements = page.elements.filterNot { it is PageElement.Text })
            if (options.folio) page = ComicPageNumbers.stamped(document, page)
            if (options.storyInformation) page = ComicPageNumbers.stampedStory(document, page)
            ExportRanges.cropped(document, ComicPageMarks.stamped(document, page, marks), options.crop)
        }

    /** `prefix001.png` for the first of up to 999 files; wider numbers for more. */
    fun fileName(prefix: String, index: Int, count: Int, extension: String): String {
        require(index in 0 until count)
        val digits = maxOf(3, count.toString().length)
        return ShareFileName.of(prefix, extension).removeSuffix(".$extension").takeIf { prefix.isNotBlank() }.orEmpty() +
            (index + 1).toString().padStart(digits, '0') + ".$extension"
    }
}

/** CSP's Story editor Find and Replace over the story's text objects (id to text). */
object StoryFind {
    /** Every text with each [find] replaced by [replacement], case ignored when [ignoreCase]; texts without one are left out. */
    fun replaceAll(texts: Map<String, String>, find: String, replacement: String, ignoreCase: Boolean): Map<String, String> {
        if (find.isEmpty()) return emptyMap()
        return texts.mapNotNull { (id, text) -> text.replace(find, replacement, ignoreCase).takeIf { it != text }?.let { id to it } }.toMap()
    }

    /** The ids of the texts, in story order, that hold [find]. */
    fun matches(order: List<Pair<String, String>>, find: String, ignoreCase: Boolean): List<String> =
        if (find.isEmpty()) emptyList() else order.filter { (_, text) -> text.contains(find, ignoreCase) }.map { it.first }

    /** [text] with its first [find] replaced. */
    fun replaceFirst(text: String, find: String, replacement: String, ignoreCase: Boolean): String {
        val at = text.indexOf(find, ignoreCase = ignoreCase)
        return if (find.isEmpty() || at < 0) text else text.substring(0, at) + replacement + text.substring(at + find.length)
    }
}
