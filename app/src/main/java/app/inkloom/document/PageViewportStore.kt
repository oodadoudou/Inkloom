package app.inkloom.document

/** Keeps navigation independent for pages with different aspect ratios and crops. */
class PageViewportStore {
    private val states = mutableMapOf<String, ViewportState>()

    fun save(pageId: String, state: ViewportState) {
        if (pageId.isNotBlank()) states[pageId] = ViewportTransform.sanitize(state)
    }

    /** The page's last view, or [fallback] for a page not yet shown. */
    fun restore(pageId: String, fallback: ViewportState = DEFAULT): ViewportState =
        states[pageId]?.let(ViewportTransform::sanitize) ?: ViewportTransform.sanitize(fallback)

    fun retainPages(pageIds: Set<String>) {
        states.keys.retainAll(pageIds)
    }

    companion object { val DEFAULT = ViewportState(1f, 0f, 0f, 0f) }
}
