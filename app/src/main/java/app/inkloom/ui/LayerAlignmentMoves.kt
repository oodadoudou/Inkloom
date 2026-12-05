package app.inkloom.ui

import android.graphics.RectF
import kotlin.math.roundToInt

/** A layer's drawn pixels as fractions of the page, or null when it has none. */
internal fun InkCanvasView.layerContentPageBounds(layerId: String): RectF? {
    val snapshot = rasterTileSurfaceFor(layerId)?.snapshot() ?: return null
    val box = app.inkloom.engine.v5.tools.selectionContentBounds(snapshot) ?: return null
    val w = snapshot.logicalWidth.coerceAtLeast(1).toFloat(); val h = snapshot.logicalHeight.coerceAtLeast(1).toFloat()
    return RectF(box.left / w, box.top / h, box.right / w, box.bottom / h)
}

/** Moves each layer's content by its offset (fractions of the page), each one undo step, as the Align/Distribute palette does. */
internal fun InkCanvasView.moveLayersBy(moves: List<Pair<String, Pair<Float, Float>>>) {
    val editing = activeLayerId
    // A layer move takes every selected layer along; here each layer moves by its own offset only.
    val linked = selectionTransformLayerIds
    selectionTransformLayerIds = emptySet()
    try { moveEach(moves) } finally { selectionTransformLayerIds = linked; activeLayerId = editing }
}

private fun InkCanvasView.moveEach(moves: List<Pair<String, Pair<Float, Float>>>) {
    moves.forEach { (layerId, offset) ->
        val surface = rasterTileSurfaceFor(layerId) ?: return@forEach
        val dx = (offset.first * surface.logicalWidth).roundToInt(); val dy = (offset.second * surface.logicalHeight).roundToInt()
        if (dx == 0 && dy == 0) return@forEach
        activeLayerId = layerId
        nudgeLayer(dx, dy)
    }
}
