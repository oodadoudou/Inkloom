package app.inkloom.document

/** One page in the story editor: its number and its text objects in reading order. */
data class StoryPage(val index: Int, val page: InkPage, val number: String, val lines: List<PageElement.Text>)

/** Story editor changes: new text by text object id, and lines added under pages by page index. */
data class StoryEdits(val texts: Map<String, String> = emptyMap(), val added: Map<Int, List<String>> = emptyMap(),
    /** CSP's Apply Tool Settings to text: the text objects that take the Text tool's settings. */
    val styled: Set<String> = emptySet())

/**
 * CSP's Story editor: every page's text objects listed in reading order. Text is read in rows from
 * the top; within a row left to right, or right to left when the book is bound on the right.
 */
object StoryText {
    private const val NEW_LINE_GAP = 1.5f

    fun rightToLeft(document: InkDocument): Boolean = document.comic?.binding == ComicBinding.RIGHT

    fun pages(document: InkDocument): List<StoryPage> {
        val rtl = rightToLeft(document)
        return document.pages.mapIndexed { index, page ->
            // Covers are not numbered: a comic's numbers count its body pages, as the page marks do.
            val number = ComicPageLayout.bodySlot(document, index)?.let { slot -> document.comic?.let { ComicPageLayout.numberText(it, slot, page.customNumber) } }
                ?: page.customNumber?.trim()?.takeIf(String::isNotEmpty) ?: (index + 1).toString()
            StoryPage(index, page, number, readingOrder(page.elements.filterIsInstance<PageElement.Text>(), page.width, page.height, rtl))
        }
    }

    fun readingOrder(texts: List<PageElement.Text>, pageWidth: Float, pageHeight: Float, rightToLeft: Boolean): List<PageElement.Text> {
        val boxes = texts.map { Box(it, it.x * pageWidth, it.y * pageHeight) }.sortedWith(compareBy(Box::top, Box::left))
        val rows = mutableListOf<MutableList<Box>>()
        boxes.forEach { box ->
            val row = rows.lastOrNull()
            // A box whose middle lies within the row's first box shares its line of reading.
            if (row != null && box.middle in row.first().top..row.first().bottom) row += box else rows += mutableListOf(box)
        }
        return rows.flatMap { row ->
            (if (rightToLeft) row.sortedByDescending(Box::right) else row.sortedBy(Box::left)).map(Box::text)
        }
    }

    /** The layer new text on [page] goes to: where its text already is, else the ink layer, else the top drawable layer. */
    fun textLayerId(page: InkPage): String? {
        // A layer in a hidden or locked folder takes no text either.
        fun open(layer: InkLayer) = LayerHierarchy.effectiveVisible(page.layers, layer) && !LayerHierarchy.effectiveLocked(page.layers, layer) && layer.isPaintSurfaceLayer()
        fun usable(id: String?) = page.layers.firstOrNull { it.id == id && open(it) }?.id
        return page.elements.filterIsInstance<PageElement.Text>().firstNotNullOfOrNull { usable(it.layerId) }
            ?: usable(LayerIds.INK)
            ?: page.layers.lastOrNull(::open)?.id
    }

    /**
     * A new text object on page [index]: at the top of the safe area on the reading side for a comic
     * page, else centred; each of the [placed] lines added before it moves it one line down.
     */
    fun newText(document: InkDocument, index: Int, text: String, placed: Int): PageElement.Text? {
        val page = document.pages.getOrNull(index) ?: return null
        val layerId = textLayerId(page) ?: return null
        val base = PageElement.Text(x = 0f, y = 0f, text = text, layerId = layerId)
        val width = minOf(base.width, page.width * .8f)
        val step = base.textSize * base.lineSpacing * NEW_LINE_GAP * placed
        val area = document.comic?.let { ComicPageLayout.frames(it, page, ComicPageLayout.bodySlot(document, index) ?: 0).safe }
        val left = when {
            area == null -> (page.width - width) / 2f
            rightToLeft(document) -> area.right - width
            else -> area.left
        }
        val top = (area?.top ?: ((page.height - base.height) / 2f)) + step
        return base.copy(
            x = (left / page.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
            y = (top.coerceAtMost(page.height - base.height) / page.height.coerceAtLeast(1f)).coerceIn(0f, 1f),
            width = width,
        )
    }

    /** The text objects to write for [edits], each with its page id; unchanged and blank new lines are skipped. */
    fun upserts(document: InkDocument, edits: StoryEdits, style: ((PageElement.Text) -> PageElement.Text)? = null): List<Pair<String, PageElement.Text>> {
        val changed = document.pages.flatMap { page ->
            page.elements.filterIsInstance<PageElement.Text>().mapNotNull { text ->
                val next = edits.texts[text.id]?.takeIf { it != text.text }
                val restyle = style != null && text.id in edits.styled
                if (next == null && !restyle) return@mapNotNull null
                val written = if (next == null) text else text.copy(text = next, ruby = RubySpans.reconcile(text.text, next, text.ruby),
                    styles = TextStyleSpans.reconcile(text.text, next, text.styles))
                page.id to if (restyle) requireNotNull(style)(written) else written
            }
        }
        val added = edits.added.toSortedMap().flatMap { (index, lines) ->
            val page = document.pages.getOrNull(index) ?: return@flatMap emptyList()
            lines.map(String::trim).filter(String::isNotEmpty).mapIndexedNotNull { placed, line ->
                newText(document, index, line, placed)?.let { page.id to it }
            }
        }
        return changed + added
    }

    private class Box(val text: PageElement.Text, val left: Float, val top: Float) {
        val right: Float get() = left + text.width
        val bottom: Float get() = top + text.height
        val middle: Float get() = top + text.height / 2f
    }
}
