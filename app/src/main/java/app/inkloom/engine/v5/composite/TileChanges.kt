package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The tiles that may look different from one frame to the next, found from what changed instead
 * of from every tile of the page: while a pen is down that is a handful out of thousands. The sets
 * may hold too much, never too little; `null` stands for "any tile".
 */
internal object TileChanges {
    /** Between two lists of layers, or null when more than their pixels, strokes and masks changed. */
    fun between(before: List<PixelLayerProjectionInput>, after: List<PixelLayerProjectionInput>): Set<PixelTileKey>? {
        if (before.size != after.size) return null
        val changed = hashSetOf<PixelTileKey>()
        for (index in after.indices) if (!collect(before[index], after[index], changed)) return null
        return changed
    }

    /** Between two views of one surface; everything in either when they are of different ones. */
    fun collect(before: PixelTileSurfaceSnapshot?, after: PixelTileSurfaceSnapshot?, into: MutableSet<PixelTileKey>) {
        if (before != null && after != null && before.surfaceId == after.surfaceId) return after.collectChangesSince(before, into)
        before?.let { into += it.tileKeys }
        after?.let { into += it.tileKeys }
    }

    /** Between two masks over a [width] by [height] projection of [tileSize] tiles; false when any tile may differ. */
    fun collect(before: MaskTileSurfaceSnapshot?, after: MaskTileSurfaceSnapshot?, width: Int, height: Int, tileSize: Int,
        into: MutableSet<PixelTileKey>): Boolean {
        if (before === after) return true
        if (before == null || after == null || before.surfaceId != after.surfaceId || before.defaultAlpha != after.defaultAlpha ||
            before.tileSize != after.tileSize || before.logicalWidth != after.logicalWidth || before.logicalHeight != after.logicalHeight) return false
        val tiles = hashSetOf<PixelTileKey>()
        after.collectChangesSince(before, tiles)
        // A mask may be smaller than the page; a pixel either side covers the rounding between the two.
        fun span(tile: Int, mask: Int, size: Int): IntRange {
            val scale = size.toDouble() / mask
            val first = floor((tile * after.tileSize - 1) * scale).toInt() - 1
            val last = ceil(((tile + 1) * after.tileSize + 1) * scale).toInt() + 1
            return first.coerceIn(0, size - 1) / tileSize..last.coerceIn(0, size - 1) / tileSize
        }
        tiles.forEach { tile ->
            for (row in span(tile.row, after.logicalHeight, height)) for (column in span(tile.column, after.logicalWidth, width))
                into += PixelTileKey(column, row)
        }
        return true
    }

    private fun collect(before: PixelLayerProjectionInput, after: PixelLayerProjectionInput, into: MutableSet<PixelTileKey>): Boolean {
        if (before === after) return true
        if (before.layerId != after.layerId || before.visible != after.visible || before.opacity.toRawBits() != after.opacity.toRawBits() ||
            before.blendMode != after.blendMode || before.clipToBaseBelow != after.clipToBaseBelow ||
            before.isClippingBase != after.isClippingBase || before.clippingBaseOnly != after.clippingBaseOnly ||
            before.colorReplacement != after.colorReplacement || before.effects != after.effects ||
            before.textureOverlay != after.textureOverlay || before.paper != after.paper) return false
        val pixels = after.pixels
        if (!collect(before.mask, after.mask, pixels.logicalWidth, pixels.logicalHeight, pixels.tileSize, into)) return false
        val own = hashSetOf<PixelTileKey>()
        collect(before.pixels, pixels, own)
        val stroke = hashSetOf<PixelTileKey>()
        if (before.activeDelta != null && after.activeDelta != null &&
            (before.activeDeltaBlend != after.activeDeltaBlend || before.activeDeltaComposite != after.activeDeltaComposite)) {
            stroke += before.activeDelta.tileKeys
            stroke += after.activeDelta.tileKeys
        } else collect(before.activeDelta, after.activeDelta, stroke)
        // An edge or an effect reads the tiles around its own.
        val edge = listOfNotNull(before.activeDeltaComposite.liveEdge, after.activeDeltaComposite.liveEdge)
            .maxOfOrNull { ActiveDeltaComposite.reach(it, pixels.tileSize) } ?: 0
        spread(stroke, edge, pixels, own)
        spread(own, after.effects?.reach(pixels.tileSize) ?: 0, pixels, into)
        return true
    }

    /** Adds [keys] and every tile up to [reach] away from one of them. */
    fun spread(keys: Set<PixelTileKey>, reach: Int, pixels: PixelTileSurfaceSnapshot, into: MutableSet<PixelTileKey>) {
        if (reach <= 0) { into += keys; return }
        val columns = (pixels.logicalWidth + pixels.tileSize - 1) / pixels.tileSize
        val rows = (pixels.logicalHeight + pixels.tileSize - 1) / pixels.tileSize
        keys.forEach { key ->
            for (row in maxOf(0, key.row - reach)..minOf(rows - 1, key.row + reach))
                for (column in maxOf(0, key.column - reach)..minOf(columns - 1, key.column + reach)) into += PixelTileKey(column, row)
        }
    }
}

/** What each tile of a result was made from, so only the tiles whose sources changed are made again. */
internal class TileSignatures<S : Any> {
    private val current = LinkedHashMap<PixelTileKey, S>()
    val size: Int get() = current.size

    /**
     * The tiles to make again, with what they are made from now, or null for one with nothing left.
     * Only [candidates] are looked at; null looks at all there are, [present] being those now in use.
     */
    fun changes(candidates: Set<PixelTileKey>?, present: () -> Set<PixelTileKey>, signature: (PixelTileKey) -> S?): Map<PixelTileKey, S?> {
        val changed = linkedMapOf<PixelTileKey, S?>()
        (candidates ?: (current.keys + present())).forEach { key ->
            val next = signature(key)
            if (current[key] != next) changed[key] = next
        }
        return changed
    }

    fun apply(changes: Map<PixelTileKey, S?>) = changes.forEach { (key, signature) ->
        if (signature == null) current.remove(key) else current[key] = signature
    }
}
