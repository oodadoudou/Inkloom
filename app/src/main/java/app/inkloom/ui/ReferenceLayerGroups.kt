package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerHierarchy
import app.inkloom.settings.ReferenceTarget

/**
 * CSP's Refer multiple targets beyond all layers and the editing layer: Reference layer, Selected
 * layer (the layers selected in the Layer palette) and Layer in folder (the layers inside the
 * editing layer's folder; only the editing layer when it is in none).
 */
internal object ReferenceLayerGroups {
    /** The Layer palette's other selected layers, kept current by the editor. */
    @Volatile var selected: Set<String> = emptySet()

    fun ids(target: ReferenceTarget, reference: Set<String>, active: String, layers: List<InkLayer>?): Set<String> = when (target) {
        ReferenceTarget.REFERENCE_LAYERS -> reference
        ReferenceTarget.SELECTED_LAYERS -> selected + active
        ReferenceTarget.FOLDER_LAYERS -> inFolder(active, layers.orEmpty())
        ReferenceTarget.ACTIVE_LAYER, ReferenceTarget.ALL_VISIBLE -> setOf(active)
    }

    fun inFolder(active: String, layers: List<InkLayer>): Set<String> {
        val folder = layers.firstOrNull { it.id == active }?.parentId ?: return setOf(active)
        return layers.filter { layer -> LayerHierarchy.ancestors(layers, layer).any { it.id == folder } }.mapTo(hashSetOf(), InkLayer::id) + active
    }
}
