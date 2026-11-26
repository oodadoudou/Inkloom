package app.inkloom.document

/** Keeps a balloon and the text inside it together. */
object BalloonLinks {
    /** [text] placed in [balloon]'s text area and turned with it; positions are page fractions as stored. */
    fun fit(text: PageElement.Text, balloon: PageElement.Balloon, pageWidth: Float, pageHeight: Float): PageElement.Text {
        val area = BalloonGeometry.textArea(balloon.shape)
        val width = balloon.width * area[2]
        val height = balloon.height * area[3]
        val centerX = balloon.x * pageWidth + balloon.width / 2f
        val centerY = balloon.y * pageHeight + balloon.height / 2f
        return text.copy(x = (centerX - width / 2f) / pageWidth, y = (centerY - height / 2f) / pageHeight,
            width = width, height = height, rotationDegrees = balloon.rotationDegrees, deformation = null,
            autoFit = false, centered = true)
    }

    /**
     * What to store when [element] is saved on [page]: a balloon brings its text along; dragging the
     * text drags its balloon; any other text is fitted by [fitText].
     */
    fun upserts(page: InkPage, element: PageElement, fitText: (PageElement.Text) -> PageElement.Text): List<PageElement> = when (element) {
        is PageElement.Balloon -> {
            val text = element.textId?.let { id -> page.elements.firstOrNull { it.id == id } } as? PageElement.Text
            listOfNotNull(element, text?.let { fit(it, element, page.width, page.height) })
        }
        is PageElement.Text -> {
            val balloon = page.elements.firstOrNull { it is PageElement.Balloon && it.textId == element.id } as? PageElement.Balloon
            if (balloon == null) listOf(fitText(element)) else {
                val old = page.elements.firstOrNull { it.id == element.id }
                val moved = if (old == null) balloon else balloon.copy(x = balloon.x + element.x - old.x, y = balloon.y + element.y - old.y)
                listOfNotNull(moved.takeIf { it != balloon }, fit(element, moved, page.width, page.height))
            }
        }
        else -> listOf(element)
    }

    /** A new balloon with one tail and, when [text] is not blank, a centred text linked inside it. */
    fun create(shape: BalloonShape, text: String, x: Float, y: Float, pageWidth: Float, pageHeight: Float): List<PageElement> {
        val content = text.trim()
        val inside = content.takeIf(String::isNotEmpty)?.let {
            PageElement.Text(x = x, y = y, text = it, alignment = InkTextAlignment.CENTER, wrap = true, centered = true)
        }
        val balloon = PageElement.Balloon(x = x, y = y, shape = shape, tails = listOf(BalloonTail(.28f, 1.35f)), textId = inside?.id)
        return listOfNotNull(balloon, inside?.let { fit(it, balloon, pageWidth, pageHeight) })
    }

    /** [copies] (index-aligned with [originals], with new IDs) with balloon links pointing at the copied texts. */
    fun relinked(originals: List<PageElement>, copies: List<PageElement>): List<PageElement> {
        val ids = originals.zip(copies).associate { (original, copy) -> original.id to copy.id }
        return copies.map { element ->
            if (element is PageElement.Balloon && element.textId != null) element.copy(textId = ids[element.textId]) else element
        }
    }
}
