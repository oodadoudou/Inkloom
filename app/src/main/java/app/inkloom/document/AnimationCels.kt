package app.inkloom.document

/**
 * CSP's cel names: numbers, the cel made after 1 is 2, one made between 1 and 2 is 1a; after a
 * single letter A comes B. A name with other words keeps them ("Cel 3" → "Cel 4").
 */
object AnimationCelNames {
    const val FIRST = "1"
    private val numbered = Regex("""^(.*?)(\d+)([a-z]*)$""")

    /** The name of a cel made after the cel named [after] (null: the first), not one of [existing]. */
    fun next(existing: Set<String>, after: String?): String {
        if (after == null) return generateSequence(1) { it + 1 }.map(Int::toString).first { it !in existing }
        candidate(after)?.takeIf { it !in existing }?.let { return it }
        // Between two cels: a lowercase letter after the previous name, as 1a, 1b.
        return generateSequence(after + "a") { bump(it) }.first { it !in existing }
    }

    private fun candidate(after: String): String? {
        after.singleOrNull()?.takeIf { it in 'A'..'Y' || it in 'a'..'y' }?.let { return (it + 1).toString() }
        val match = numbered.matchEntire(after) ?: return null
        val (prefix, number, suffix) = match.destructured
        return if (suffix.isEmpty()) prefix + (number.toBigInteger() + java.math.BigInteger.ONE) else prefix + number + bump(suffix)
    }

    /** The next lowercase suffix: a → b, z → za. */
    private fun bump(text: String): String = if (text.last() in 'a'..'y') text.dropLast(1) + (text.last() + 1) else text + "a"

    /** CSP's Rename in timeline order: cels numbered as they first show on the timeline, the rest after them in layer order. */
    fun renameInTimelineOrder(page: InkPage, folderId: String): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val children = page.layers.filter { it.parentId == folderId }
        val ids = children.mapTo(hashSetOf()) { it.id }
        val assigned = folder.cels.map { it.layerId }.filter { it in ids }.distinct()
        return renumber(page, folderId, assigned + children.map { it.id }.filterNot { it in assigned })
    }

    /** CSP's Rename in layer order: cels numbered from the bottom of the Layer palette up. */
    fun renameInLayerOrder(page: InkPage, folderId: String): InkPage {
        if (page.layers.none { it.id == folderId && it.animation != null }) return page
        return renumber(page, folderId, page.layers.filter { it.parentId == folderId }.map { it.id })
    }

    /** Names [order] 1, 2, 3… and puts them in that order in the Layer palette, 1 at the bottom. */
    private fun renumber(page: InkPage, folderId: String, order: List<String>): InkPage {
        val names = order.withIndex().associate { (index, id) -> id to (index + 1).toString() }
        val slots = page.layers.withIndex().filter { it.value.parentId == folderId }.map { it.index }
        val byId = page.layers.associateBy { it.id }
        val layers = page.layers.toMutableList()
        slots.zip(order).forEach { (slot, id) -> layers[slot] = byId.getValue(id).copy(name = names.getValue(id)) }
        return page.copy(layers = layers)
    }

    /**
     * CSP's Add cel to frame when adding layer: a layer made directly in an animation folder is
     * assigned at the current frame, or the next one when that frame has a cel, which then shows.
     * Null when [layerId] is not in an animation folder or is on its timeline already.
     */
    fun adopt(page: InkPage, layerId: String): InkPage? {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return null
        val folder = page.layers.firstOrNull { it.id == layer.parentId }?.takeIf { it.animation != null } ?: return null
        val animation = requireNotNull(folder.animation)
        if (animation.cels.any { it.layerId == layerId }) return null
        val frame = AnimationFrames.current(page)
        val occupied = AnimationFrames.entryAt(animation, frame)?.let { !animation.cels[it].isEmpty } == true
        val target = if (occupied) frame + 1 else frame
        return AnimationFrames.goTo(AnimationTrack.assign(page, folder.id, target, layerId), target)
    }
}

/**
 * The timeline part of adding a layer to an animation folder, undone exactly: each layer's
 * visibility and timeline that it changed, and the transport, as they were before and after.
 */
data class AnimationAdoption(
    val before: Map<String, State>,
    val after: Map<String, State>,
    val transportBefore: AnimationTransport,
    val transportAfter: AnimationTransport,
) {
    data class State(val visible: Boolean, val animation: AnimationFolder?)

    fun apply(page: InkPage, undo: Boolean): InkPage {
        val states = if (undo) before else after
        return page.copy(
            layers = page.layers.map { layer -> states[layer.id]?.let { layer.copy(visible = it.visible, animation = it.animation) } ?: layer },
            transport = if (undo) transportBefore else transportAfter,
        )
    }

    companion object {
        /** What adding [layerId] (already on [page]) does to its animation folder's timeline; null when nothing. */
        fun of(page: InkPage, layerId: String): AnimationAdoption? {
            val adopted = AnimationCelNames.adopt(page, layerId) ?: return null
            val old = page.layers.associateBy { it.id }
            val changed = adopted.layers.filter { layer -> old[layer.id]?.let { it.visible != layer.visible || it.animation != layer.animation } == true }
            return AnimationAdoption(
                changed.associate { layer -> old.getValue(layer.id).let { layer.id to State(it.visible, it.animation) } },
                changed.associate { it.id to State(it.visible, it.animation) },
                page.transport, adopted.transport)
        }
    }
}
