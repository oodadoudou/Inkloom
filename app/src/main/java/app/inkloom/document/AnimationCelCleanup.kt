package app.inkloom.document

/**
 * CSP's Preferences > Animation > Remove cel when deleting/moving layer: a cel layer deleted, or moved
 * out of its animation folder, leaves its frames empty on that folder's track.
 */
object AnimationCelCleanup {
    /** [after] with the cels of layers that left their animation folder (by [before]) taken off the tracks. */
    fun removeLeft(before: List<InkLayer>, after: List<InkLayer>): List<InkLayer> {
        val parents = after.associate { it.id to it.parentId }
        val folders = after.filter { it.animation != null }.mapTo(hashSetOf()) { it.id }
        val left = before.filter { layer -> layer.parentId in folders && parents.getOrElse(layer.id) { null } != layer.parentId }
            .groupBy({ it.parentId!! }, { it.id }).mapValues { (_, ids) -> ids.toSet() }
        if (left.isEmpty()) return after
        return after.map { layer ->
            val gone = left[layer.id] ?: return@map layer
            val animation = layer.animation ?: return@map layer
            layer.copy(animation = animation.copy(
                cels = animation.cels.map { if (it.layerId in gone) AnimationCel(AnimationCel.EMPTY, it.frames) else it },
                current = animation.current?.takeIf { it !in gone }))
        }
    }

    /** The folders whose tracks differ between [a] and [b], with their track in [b]. */
    fun changedTracks(a: List<InkLayer>, b: List<InkLayer>): Map<String, AnimationFolder> {
        val before = a.associate { it.id to it.animation }
        return b.filter { it.animation != null && before[it.id] != it.animation }.associate { it.id to it.animation!! }
    }
}
