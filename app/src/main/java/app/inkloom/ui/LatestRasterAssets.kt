package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.RasterTileSurfaceRef

/**
 * What each layer's pixels were last saved as, with their rotation: the next save changes only the tiles it
 * covers in that. The composed page lags behind quick saves, so a page composed for an earlier one ([composed])
 * must not take the place of a later one: the tiles saved in between would be lost from the file while the
 * canvas still shows them. Main thread only.
 */
internal class LatestRasterAssets(
    layers: List<InkLayer>,
    private val latest: MutableMap<String, Pair<RasterTileSurfaceRef?, Int>> = mutableMapOf(),
) : MutableMap<String, Pair<RasterTileSurfaceRef?, Int>> by latest {
    private val shown = mutableMapOf<String, Pair<RasterTileSurfaceRef?, Int>>()
    /** Saves put in the document and not composed yet, oldest first. */
    private val ahead = mutableMapOf<String, ArrayDeque<Pair<RasterTileSurfaceRef?, Int>>>()

    init { composed(layers) }

    /** A stroke of [layerId] was saved as [value] and put in the document. */
    fun saved(layerId: String, value: Pair<RasterTileSurfaceRef?, Int>) {
        latest[layerId] = value
        ahead.getOrPut(layerId, ::ArrayDeque).addLast(value)
    }

    /** A page edit gave [layerId] other pixels. */
    fun replaced(layerId: String, value: Pair<RasterTileSurfaceRef?, Int>) {
        latest[layerId] = value
        ahead[layerId] = ArrayDeque(listOf(value))
    }

    /** The canvas is composed for a page with [layers]. */
    fun composed(layers: List<InkLayer>) {
        layers.forEach { layer ->
            val value = layer.rasterTileSurface to layer.rasterRotationQuarterTurns
            if (layer.id in shown && shown[layer.id] == value) return@forEach
            shown[layer.id] = value
            val waiting = ahead[layer.id]
            if (waiting != null && value in waiting) {
                while (waiting.removeFirst() != value) Unit
                if (waiting.isNotEmpty()) return@forEach
            }
            ahead.remove(layer.id)
            latest[layer.id] = value
        }
    }
}
