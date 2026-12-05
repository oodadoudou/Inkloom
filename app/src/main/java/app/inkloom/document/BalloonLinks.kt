package app.inkloom.document

/** Keeps a balloon and the text inside it together. */
object BalloonLinks {
    /** [text] placed in [balloon]'s text area and turned with it; positions are page fractions as stored. */
    fun fit(text: PageElement.Text, balloon: PageElement.Balloon, pageWidth: Float, pageHeight: Float): PageElement.Text {
        // A flash's text goes in the inner ellipse its lines leave open.
        val area = balloon.flash?.let { flash -> val share = (1.0 / kotlin.math.sqrt(2.0)).toFloat()
            floatArrayOf(0f, 0f, flash.innerWidth * share, flash.innerHeight * share) } ?: BalloonGeometry.textArea(balloon.shape)
        val width = balloon.width * area[2]
        val height = balloon.height * area[3]
        val centerX = balloon.x * pageWidth + balloon.width / 2f
        val centerY = balloon.y * pageHeight + balloon.height / 2f
        return text.copy(x = (centerX - width / 2f) / pageWidth, y = (centerY - height / 2f) / pageHeight,
            width = width, height = height, rotationDegrees = balloon.rotationDegrees, deformation = null,
            autoFit = false, centered = true)
    }

    /** [elements] without the texts whose balloon is among them: the balloon carries its text, so moving both moves it twice. */
    fun withoutCarriedTexts(elements: List<PageElement>): List<PageElement> {
        val carried = elements.mapNotNullTo(hashSetOf()) { (it as? PageElement.Balloon)?.textId }
        return elements.filterNot { it is PageElement.Text && it.id in carried }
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

    /**
     * CSP: a text typed with the Text tool at a point inside a balloon goes into it. [text] is new on
     * [page] and stored at the tap; the result is the balloon linked to it and the text fitted inside,
     * or the text alone when no balloon without text, on a layer open for editing, is under the tap.
     */
    fun typedInto(page: InkPage, text: PageElement.Text): List<PageElement> {
        if (page.elements.any { it.id == text.id }) return listOf(text)
        val balloon = BalloonToolEdits.balloonAt(page, text.x * page.width, text.y * page.height)
            ?.takeIf { balloon -> balloon.textId == null && page.layers.any { it.id == balloon.layerId &&
                LayerHierarchy.effectiveVisible(page.layers, it) && !LayerHierarchy.effectiveLocked(page.layers, it) } }
            ?: return listOf(text)
        val inside = text.copy(layerId = balloon.layerId)
        return listOf(balloon.copy(textId = inside.id), fit(inside, balloon, page.width, page.height))
    }

    /**
     * A new balloon on [layerId] with one tail and, when [text] is not blank, a centred text linked inside it,
     * set in [style] (the Text tool's settings).
     */
    fun create(shape: BalloonShape, text: String, x: Float, y: Float, pageWidth: Float, pageHeight: Float,
               layerId: String = LayerIds.INK, style: (PageElement.Text) -> PageElement.Text = { it }): List<PageElement> {
        val content = text.trim()
        val inside = content.takeIf(String::isNotEmpty)?.let {
            val plain = PageElement.Text(x = x, y = y, text = it, layerId = layerId)
            style(plain).copy(id = plain.id, text = it, layerId = layerId, alignment = InkTextAlignment.CENTER, wrap = true, centered = true, circle = null)
        }
        val balloon = PageElement.Balloon(x = x, y = y, shape = shape, tails = listOf(BalloonTail(.28f, 1.35f)), textId = inside?.id, layerId = layerId)
        return listOfNotNull(balloon, inside?.let { fit(it, balloon, pageWidth, pageHeight) })
    }

    /** [copies] (index-aligned with [originals], with new IDs) with balloon links pointing at the copied texts. */
    /** [elements] copied one by one with [copy] (which may drop a balloon's link), each balloon then linked to its own text's copy. */
    fun copied(elements: List<PageElement>, copy: (PageElement) -> PageElement): List<PageElement> {
        val copies = elements.map(copy)
        val ids = elements.zip(copies).associate { (original, made) -> original.id to made.id }
        return elements.zip(copies).map { (original, made) ->
            if (original is PageElement.Balloon && made is PageElement.Balloon) made.copy(textId = original.textId?.let(ids::get)) else made
        }
    }

    fun relinked(originals: List<PageElement>, copies: List<PageElement>): List<PageElement> {
        val ids = originals.zip(copies).associate { (original, copy) -> original.id to copy.id }
        return copies.map { element ->
            if (element is PageElement.Balloon && element.textId != null) element.copy(textId = ids[element.textId]) else element
        }
    }
}
