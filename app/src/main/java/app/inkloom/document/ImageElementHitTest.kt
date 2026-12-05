package app.inkloom.document

import kotlin.math.cos
import kotlin.math.sin

object ImageElementHitTest {
    fun find(page: InkPage, x: Float, y: Float): PageElement.Image? {
        if (!x.isFinite() || !y.isFinite()) return null
        // The image drawn on top: folders draw their layers where the folder is, whatever the list order.
        val order = LayerCompositingTree.drawOrder(page.layers).withIndex().associate { (index, id) -> id to index }
        return page.elements.filterIsInstance<PageElement.Image>()
            .sortedBy { order[it.layerId] ?: -1 }.asReversed().firstOrNull { image ->
                val layer = page.layers.firstOrNull { it.id == image.layerId }
                if (layer == null || !LayerHierarchy.effectiveVisible(page.layers, layer) ||
                    LayerHierarchy.effectiveLocked(page.layers, layer) || image.opacity <= 0f) return@firstOrNull false
                val dx = x * page.width - (image.x * page.width + image.width * .5f)
                val dy = y * page.height - (image.y * page.height + image.height * .5f)
                val angle = Math.toRadians(image.rotationDegrees.toDouble())
                val localX = dx * cos(angle) + dy * sin(angle)
                val localY = -dx * sin(angle) + dy * cos(angle)
                kotlin.math.abs(localX) <= image.width * .5f && kotlin.math.abs(localY) <= image.height * .5f
            }
    }
}
