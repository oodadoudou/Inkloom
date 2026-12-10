package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerColorReplacement
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.StrokeComposite

/**
 * Layer effects worked out one tile at a time, as the compositor reads the tile: the tile reads its
 * layer's pixels plus a ring of neighbours as wide as the effect reaches ([PixelLayerEffects.haloPx]),
 * so the result is the same as for the whole layer at once. Results are kept least recently used
 * first out, within [budgetBytes], so a layer with effects never keeps a second full copy of itself.
 *
 * Only effects that stay inside the layer's own pixels work this way ([handles]); an outline edge,
 * which paints into tiles the layer does not have, still uses [PixelLayerEffectCache].
 */
class LayerEffectTiles(private val budgetBytes: Long = DEFAULT_BUDGET_BYTES) {
    private data class Key(val layerId: String, val tile: PixelTileKey)

    private data class Signature(
        val effects: PixelLayerEffects,
        val colorReplacement: LayerColorReplacement?,
        val surfaceId: String,
        val activeDeltaSurfaceId: String?,
        val activeDeltaBlend: PixelActiveDeltaBlend,
        val activeDeltaComposite: StrokeComposite,
        val neighbourhood: Long,
    )

    private class Entry(val signature: Signature, val pixels: IntArray)

    private val entries = LinkedHashMap<Key, Entry>(64, .75f, true)
    private var bytes = 0L
    private val activeComposite = ActiveDeltaComposite()
    private var lastInput: PixelLayerProjectionInput? = null
    private var lastKey: PixelTileKey? = null
    private var lastPixels: IntArray? = null

    /** Bytes held now; never more than the budget, except for a single tile larger than it. */
    val heldBytes: Long get() = bytes

    /**
     * [input]'s tile [key] with [effects] applied, as premultiplied ARGB8888 laid out like a stored
     * tile (tile size squared, row stride the tile size). The array is shared and must not be changed.
     */
    fun rgba8(input: PixelLayerProjectionInput, effects: PixelLayerEffects, key: PixelTileKey): IntArray {
        if (lastInput === input && lastKey == key) lastPixels?.let { return it }
        val signature = signature(input, effects, key)
        val cacheKey = Key(input.layerId, key)
        val pixels = entries[cacheKey]?.takeIf { it.signature == signature }?.pixels ?: compute(input, effects, key).also { computed ->
            entries.remove(cacheKey)?.let { bytes -= it.pixels.size * 4L }
            entries[cacheKey] = Entry(signature, computed)
            bytes += computed.size * 4L
            val oldest = entries.entries.iterator()
            while (bytes > budgetBytes && entries.size > 1 && oldest.hasNext()) {
                val eldest = oldest.next()
                if (eldest.key == cacheKey) continue
                bytes -= eldest.value.pixels.size * 4L
                oldest.remove()
            }
        }
        lastInput = input; lastKey = key; lastPixels = pixels
        return pixels
    }

    /** Changes whenever anything the tile [key] reads, its ring of neighbours included, changes. */
    fun neighbourhood(input: PixelLayerProjectionInput, effects: PixelLayerEffects, key: PixelTileKey): Long {
        val tileSize = input.pixels.tileSize
        val reach = (effects.haloPx + tileSize - 1) / tileSize
        val delta = input.activeDelta
        var fingerprint = 17L
        for (row in key.row - reach..key.row + reach) for (column in key.column - reach..key.column + reach) {
            val neighbour = PixelTileKey(column, row)
            fingerprint = fingerprint * 1_000_003L + (input.pixels.generationAt(neighbour) ?: 0L)
            fingerprint = fingerprint * 1_000_003L + (delta?.generationAt(neighbour) ?: 0L)
        }
        ActiveDeltaComposite.neighbourhood(delta, input.activeDeltaComposite.liveEdge, key)?.let { fingerprint = fingerprint * 31L + it }
        return fingerprint
    }

    private fun signature(input: PixelLayerProjectionInput, effects: PixelLayerEffects, key: PixelTileKey) = Signature(
        effects, input.colorReplacement, input.pixels.surfaceId, input.activeDelta?.surfaceId,
        input.activeDeltaBlend, input.activeDeltaComposite, neighbourhood(input, effects, key))

    private fun compute(input: PixelLayerProjectionInput, effects: PixelLayerEffects, key: PixelTileKey): IntArray {
        val tileSize = input.pixels.tileSize
        val width = input.pixels.logicalWidth
        val height = input.pixels.logicalHeight
        val left = key.column * tileSize
        val top = key.row * tileSize
        val bounds = PixelRect(left, top, minOf(left + tileSize, width), minOf(top + tileSize, height))
        val halo = effects.haloPx
        val region = PixelRect(bounds.left - halo, bounds.top - halo, bounds.right + halo, bounds.bottom + halo)
            .intersect(PixelRect(0, 0, width, height))
        val source = LayerEffectSource.read(input, region, activeComposite)
        val effected = LayerEffectPixels.apply(source, region.width, region.height, region.left, region.top, effects)
        val tile = IntArray(tileSize * tileSize)
        for (y in 0 until bounds.height) {
            val from = (bounds.top - region.top + y) * region.width + (bounds.left - region.left)
            effected.copyInto(tile, y * tileSize, from, from + bounds.width)
        }
        return tile
    }

    companion object {
        /**
         * 64 tiles of 128 px. A tile is only reused when the layers around it change and it does not,
         * as while drawing on another layer; each update recomposes far fewer tiles than this.
         */
        const val DEFAULT_BUDGET_BYTES = 4L shl 20

        /** True when [effects] stay inside the layer's own pixels, so they can be worked out a tile at a time. */
        fun handles(effects: PixelLayerEffects): Boolean = !effects.grows
    }
}
