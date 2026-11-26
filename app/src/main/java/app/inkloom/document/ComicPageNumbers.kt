package app.inkloom.document

/**
 * Page numbers (nombre) for export: the page gets a text object on a layer of its own on top,
 * so every export format draws it like any other text. The saved file never holds it.
 */
object ComicPageNumbers {
    const val LAYER_ID = "comic-page-number"

    /** Text box size, in ems: wide enough for long custom numbers, tall enough for one line. */
    private const val BOX_WIDTH_EMS = 12f
    private const val BOX_HEIGHT_EMS = 1.3f
    /** Baseline below the middle of the digits, in ems (digits are about 0.7 em tall). */
    private const val BASELINE_BELOW_MIDDLE_EMS = .35f

    /** [page] of [document] with its page number added, or unchanged when it has none. */
    fun stamped(document: InkDocument, page: InkPage): InkPage {
        val setup = document.comic ?: return page
        if (document.kind == DocumentKind.PIXEL || !setup.numbers.show) return page
        val index = document.pages.indexOfFirst { it.id == page.id }.takeIf { it >= 0 } ?: return page
        // A spread counts as two pages and carries both numbers.
        val marks = ComicPageLayout.pageNumbers(setup, page, PageSpreads.slotIndex(document.pages, index))
        if (marks.isEmpty()) return page
        return page.copy(
            layers = page.layers.filter { it.id != LAYER_ID } + InkLayer(id = LAYER_ID, name = "Page number", role = LayerRole.INK, locked = true),
            elements = page.elements.filter { it.layerId != LAYER_ID } + marks.mapIndexed { i, mark -> element(mark, page, i) },
        )
    }

    /** The text object for [mark]: a box anchored at the mark's x, its baseline set so the digits centre on the mark. */
    fun element(mark: PageNumberMark, page: InkPage, ordinal: Int = 0): PageElement.Text {
        val width = mark.size * BOX_WIDTH_EMS
        val height = mark.size * BOX_HEIGHT_EMS
        val left = when (mark.align) {
            PageNumberAlign.LEFT -> mark.x
            PageNumberAlign.CENTER -> mark.x - width / 2f
            PageNumberAlign.RIGHT -> mark.x - width
        }
        // Text draws its first baseline one text size below the box top.
        val top = mark.centerY + mark.size * BASELINE_BELOW_MIDDLE_EMS - mark.size
        return PageElement.Text(
            id = if (ordinal == 0) "$LAYER_ID-${page.id}" else "$LAYER_ID-${page.id}-${ordinal + 1}",
            x = left / page.width.coerceAtLeast(1f),
            y = top / page.height.coerceAtLeast(1f),
            width = width,
            height = height,
            layerId = LAYER_ID,
            text = mark.text,
            colorArgb = 0xFF000000,
            textSize = mark.size,
            alignment = when (mark.align) {
                PageNumberAlign.LEFT -> InkTextAlignment.START
                PageNumberAlign.CENTER -> InkTextAlignment.CENTER
                PageNumberAlign.RIGHT -> InkTextAlignment.END
            },
            lineSpacing = 1f,
        )
    }
}
