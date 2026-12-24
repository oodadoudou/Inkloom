package app.inkloom.engine.v5.composite

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.StrokeComposite
import app.inkloom.engine.v5.surface.WatercolorEdge

/**
 * Live-preview side of a stroke's blending mode and watercolor edge, matching what
 * [app.inkloom.engine.v5.surface.ActiveStrokeDeltaTileSurface.publish] lands. Owns reusable
 * scratch; one instance per cache, not thread-safe.
 */
internal class ActiveDeltaComposite {
    private val scratch = FloatArray(4)
    private var filter: WatercolorEdgeFilter? = null
    private var region = IntArray(0)
    private var tile = IntArray(0)

    /** [source] (a stroke pixel) resolved onto [destination] with the stroke's blend and mode. */
    fun resolve(destination: Int, source: Int, blend: PixelActiveDeltaBlend, composite: StrokeComposite): Int = when {
        source == 0 -> destination
        composite.mode == BrushBlendMode.NORMAL || blend == PixelActiveDeltaBlend.DESTINATION_OUT ->
            ActiveDeltaPixels.resolve(destination, source, blend)
        else -> StrokeBlend.composite(destination, source, composite.mode, blend == PixelActiveDeltaBlend.SOURCE_ATOP, scratch)
    }

    /** The delta's tile [key] with its watercolor edge, stride = tile size; valid until the next call. */
    fun edgedTile(delta: PixelTileSurfaceSnapshot, edge: WatercolorEdge, key: PixelTileKey): IntArray {
        val size = delta.tileSize
        val bounds = PixelRect(key.column * size, key.row * size,
            minOf((key.column + 1) * size, delta.logicalWidth), minOf((key.row + 1) * size, delta.logicalHeight))
        if (tile.size < size * size) tile = IntArray(size * size)
        tile.fill(0)
        if (bounds.isEmpty) return tile
        val output = edgedRegion(delta, edge, bounds)
        for (row in 0 until bounds.height) output.copyInto(tile, row * size, row * bounds.width, (row + 1) * bounds.width)
        return tile
    }

    /** The delta's [bounds] with its watercolor edge, row-major; valid until the next call. */
    fun edgedRegion(delta: PixelTileSurfaceSnapshot, edge: WatercolorEdge, bounds: PixelRect): IntArray {
        val active = filter?.takeIf { it.edge == edge } ?: WatercolorEdgeFilter(edge).also { filter = it }
        val needed = bounds.width * bounds.height
        if (region.size < needed) region = IntArray(needed)
        active.render(delta, bounds, region)
        return region
    }

    companion object {
        /** How many tiles away from a stroke's own its watercolor edge can change the picture. */
        fun reach(edge: WatercolorEdge, tileSize: Int): Int = 1 + (edge.rangePixels + edge.blurPixels).toInt() / tileSize

        /** Fingerprint of the delta tiles around [key] that a watercolor edge can read. */
        fun neighbourhood(delta: PixelTileSurfaceSnapshot?, edge: WatercolorEdge?, key: PixelTileKey): Long? {
            if (delta == null || edge == null) return null
            val reach = reach(edge, delta.tileSize)
            var fingerprint = 17L
            var near = false
            for (row in key.row - reach..key.row + reach) for (column in key.column - reach..key.column + reach) {
                val generation = delta.generationAt(PixelTileKey(column, row))
                if (generation != null) near = true
                fingerprint = fingerprint * 1_000_003L + (generation ?: 0L)
            }
            return fingerprint.takeIf { near }
        }
    }
}
