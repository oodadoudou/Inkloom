package app.inkloom.document

/**
 * CSP's Window > Canvas > Next canvas / Previous canvas. Inkloom opens one canvas at a time, so
 * these step through the library's files (not in the trash) in the order they were made, wrapping.
 */
object CanvasCycle {
    fun adjacent(documents: List<InkDocument>, currentId: String?, step: Int): String? {
        val order = documents.filter { it.trashedAt == null }.sortedWith(compareBy(InkDocument::createdAt, InkDocument::id))
        if (order.size < 2) return null
        val index = order.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: return order.first().id
        return order[Math.floorMod(index + step, order.size)].id
    }
}
