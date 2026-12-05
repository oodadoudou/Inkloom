package app.inkloom.document

/** CSP's cel commands, for shortcuts and the timeline. */
enum class CelCommand { PREVIOUS, NEXT, NEW }

object AnimationCelNavigation {
    /**
     * The drawing [by] steps from the shown one in timeline order, wrapping at the ends. A linked cel
     * (one drawing in several places) counts once, so stepping always reaches every drawing. A cel
     * pasted by name only has no layer yet and is passed over. With the cel locked as editing target,
     * steps from the locked cel, as CSP's Select previous/next cel move the fixed edited cel.
     */
    fun step(folder: AnimationFolder, by: Int): String? {
        val drawings = folder.cels.filterNot { it.isEmpty || AnimationClips.pendingName(it.layerId) != null }.map { it.layerId }.distinct()
        if (drawings.isEmpty()) return null
        val index = drawings.indexOf(AnimationLightTable.targetCel(folder))
        if (index < 0) return drawings.first()
        return drawings[(index + by).mod(drawings.size)]
    }

    /** The animation folder a command acts on: [layerId]'s, else [fallbackFolderId]'s, else the page's only one. */
    fun target(layers: List<InkLayer>, layerId: String?, fallbackFolderId: String?): InkLayer? =
        folderOf(layers, layerId) ?: folderOf(layers, fallbackFolderId) ?: layers.filter { it.animation != null }.singleOrNull()

    /** The animation folder [layerId] is, or lies in. */
    fun folderOf(layers: List<InkLayer>, layerId: String?): InkLayer? {
        var layer = layers.firstOrNull { it.id == layerId }
        while (layer != null) {
            if (layer.animation != null) return layer
            layer = layer.parentId?.let { id -> layers.firstOrNull { it.id == id } }
        }
        return null
    }

    /**
     * Runs [command] on the animation folder of [layerId], else [fallbackFolderId], else the page's only
     * animation folder. Returns the new page and the cel now shown, or null when there is no folder
     * or nothing changes.
     */
    fun run(page: InkPage, layerId: String?, command: CelCommand, names: AnimationNames, fallbackFolderId: String? = null): Pair<InkPage, String>? {
        val folder = target(page.layers, layerId, fallbackFolderId) ?: return null
        val animation = folder.animation ?: return null
        return when (command) {
            CelCommand.NEW -> AnimationEdits.addCel(page, folder.id, names)
            CelCommand.PREVIOUS, CelCommand.NEXT -> {
                val target = step(animation, if (command == CelCommand.NEXT) 1 else -1) ?: return null
                val shown = AnimationEdits.show(page, folder.id, target)
                // A locked editing target moves with the step and stays locked.
                val moved = if (animation.lightTable.lockedCel == null) shown
                    else AnimationEdits.update(shown, folder.id) { it.copy(lightTable = it.lightTable.copy(lockedCel = target)) }
                moved.takeIf { it != page }?.let { it to target }
            }
        }
    }
}
