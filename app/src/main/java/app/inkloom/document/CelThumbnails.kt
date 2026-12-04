package app.inkloom.document

/** What a timeline cel's thumbnail shows. */
object CelThumbnails {
    /** The cel [celId] and every layer inside it, the cel made a shown top-level layer, in stacking order. */
    fun layersOf(layers: List<InkLayer>, celId: String): List<InkLayer> {
        val ids = hashSetOf(celId)
        var grew = true
        while (grew) { grew = layers.any { it.parentId in ids && ids.add(it.id) } }
        return layers.filter { it.id in ids }.map { if (it.id == celId) it.copy(parentId = null, visible = true) else it }
    }
}
