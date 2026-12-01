package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import app.inkloom.document.Affine2D
import app.inkloom.document.LayerMotionRaster
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * Keyed layers and light table layers on pages the pixel compositor draws: each keyed layer's pixels
 * where its keys put them, and each light table at its cel's place in the stack, as CSP shows them.
 */
internal class ProjectionMotion {
    private class Moved(val source: String, val revision: Long, val matrix: Affine2D, val pixels: PixelTileSurfaceSnapshot)
    private val moved = HashMap<String, Moved>()
    private var lightKey: List<Any>? = null
    private var light: Map<String, PixelTileSurfaceSnapshot> = emptyMap()

    /** [pixels] carried by [matrix] (surface pixels), kept until the pixels or the matrix change. */
    fun moved(layerId: String, pixels: PixelTileSurfaceSnapshot, matrix: Affine2D?): PixelTileSurfaceSnapshot {
        if (matrix == null) { moved.remove(layerId); return pixels }
        moved[layerId]?.takeIf { it.source == pixels.surfaceId && it.revision == pixels.revision && it.matrix == matrix }?.let { return it.pixels }
        val out = LayerMotionRaster.transform(pixels, matrix, nearest = false).snapshot()
        moved[layerId] = Moved(pixels.surfaceId, pixels.revision, matrix, out)
        return out
    }

    /** Forgets moved layers no longer keyed. */
    fun retain(ids: Set<String>) { moved.keys.retainAll(ids) }

    private class MovedMask(val source: String, val revision: Long, val matrix: Affine2D, val mask: MaskTileSurfaceSnapshot)
    private val movedMasks = HashMap<String, MovedMask>()

    /** [mask] carried by [matrix] (surface pixels), kept until the mask or the matrix change. */
    fun movedMask(layerId: String, mask: MaskTileSurfaceSnapshot, matrix: Affine2D): MaskTileSurfaceSnapshot {
        movedMasks[layerId]?.takeIf { it.source == mask.surfaceId && it.revision == mask.revision && it.matrix == matrix }?.let { return it.mask }
        val out = app.inkloom.document.MaskMotionRaster.transform(mask, matrix)
        movedMasks[layerId] = MovedMask(mask.surfaceId, mask.revision, matrix, out)
        return out
    }

    fun retainMasks(ids: Set<String>) { movedMasks.keys.retainAll(ids) }

    /**
     * Each anchor's light table layers as a surface of [width] × [height] pixels, drawn as the canvas would
     * on a page [viewWidth] × [viewHeight] on screen; null when the compositor works in another format.
     */
    fun lightTable(images: List<LightTableImage>, width: Int, height: Int, tileSize: Int, format: PixelTileFormat,
                   viewWidth: Int, viewHeight: Int, pageWidth: Float): Map<String, PixelTileSurfaceSnapshot>? {
        if (images.isEmpty()) { lightKey = null; light = emptyMap(); return light }
        val key = listOf(images.map { it.entry to System.identityHashCode(it.bitmap) }, width, height, tileSize, format, viewWidth, viewHeight, pageWidth)
        if (key == lightKey) return light
        light = images.groupBy { it.anchorId }.mapValues { (_, group) ->
            // A high-precision page takes the light table in its own format, so it can sit in the stack.
            val bitmap = Bitmap.createBitmap(width, height, if (format.isHighPrecision) Bitmap.Config.RGBA_F16 else Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).apply { scale(width / viewWidth.coerceAtLeast(1).toFloat(), height / viewHeight.coerceAtLeast(1).toFloat()) }
                    .let { LightTableOverlay.draw(it, group, viewWidth, viewHeight, pageWidth) }
                PixelTileBitmapAdapter.import(bitmap, tileSize).snapshot()
            } finally { bitmap.recycle() }
        }
        lightKey = key
        return light
    }

    companion object {
        /** [nodes] with each light table just below the node of its anchor (a cel layer or folder). */
        fun withLightTables(nodes: List<PixelProjectionNode>, light: Map<String, PixelTileSurfaceSnapshot>): List<PixelProjectionNode> =
            if (light.isEmpty()) nodes else nodes.flatMap { node ->
                val id = when (node) { is PixelProjectionNode.Paint -> node.input.layerId; is PixelProjectionNode.Group -> node.id; is PixelProjectionNode.Adjustment -> node.id }
                val inner = if (node is PixelProjectionNode.Group) node.copy(children = withLightTables(node.children, light)) else node
                light[id]?.let { listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("light-table-$id", it)), inner) } ?: listOf(inner)
            }
    }
}
