package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerColorReplacement
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * The view of one layer with its property effects applied, kept as its own sparse surface. Only
 * tiles whose source tiles (or, for borders, neighbouring source tiles) changed are recomputed, so
 * a live stroke on an effected layer stays incremental. Source tiles are never edited.
 */
class PixelLayerEffectCache(
    private val width: Int,
    private val height: Int,
    private val tileSize: Int = PixelTileSurface.DEFAULT_TILE_SIZE,
    private val format: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888,
    surfaceId: String = "layer-effects-${java.util.UUID.randomUUID()}",
) {
    private val surface = PixelTileSurface(width, height, tileSize, surfaceId, format)
    private val signatures = TileSignatures<TileSignature>()
    private var lastInput: PixelLayerProjectionInput? = null
    private val activeComposite = ActiveDeltaComposite()

    /** Returns [input]'s pixels, active stroke and layer colour, with [effects] applied. */
    fun update(input: PixelLayerProjectionInput, effects: PixelLayerEffects): PixelTileSurfaceSnapshot {
        val halo = effects.haloPx
        val reach = effects.reach(tileSize)
        val columns = (width + tileSize - 1) / tileSize
        val rows = (height + tileSize - 1) / tileSize
        fun hasSource(key: PixelTileKey) = input.pixels.generationAt(key) != null || input.activeDelta?.generationAt(key) != null
        // An outline paints into tiles the layer has nothing in; every other effect stays in the layer's own.
        fun shows(key: PixelTileKey): Boolean {
            if (!effects.grows) return hasSource(key)
            for (row in key.row - reach..key.row + reach) for (column in key.column - reach..key.column + reach)
                if (hasSource(PixelTileKey(column, row))) return true
            return false
        }
        val current = input.copy(effects = effects)
        val candidates = lastInput?.let { TileChanges.between(listOf(it), listOf(current)) }
        val dirty = signatures.changes(candidates, {
            val sourceKeys = input.pixels.tileKeys + input.activeDelta?.tileKeys.orEmpty()
            if (effects.grows) buildSet { TileChanges.spread(sourceKeys, reach, input.pixels, this) } else sourceKeys
        }) { key -> if (shows(key)) signature(input, effects, key, reach) else null }
        lastInput = current
        if (dirty.isEmpty()) return surface.snapshot()
        val write = surface.beginWrite("layer property effects")
        try {
            dirty.forEach { (key, signature) ->
                val bounds = tileBounds(key)
                val result = if (signature != null) effectTile(input, effects, bounds, halo) else null
                writeTile(write, key, bounds, result)
            }
            write.commit().close()
        } catch (failure: Throwable) {
            write.cancel()
            lastInput = null
            throw failure
        }
        signatures.apply(dirty)
        return surface.snapshot()
    }

    private fun signature(input: PixelLayerProjectionInput, effects: PixelLayerEffects, key: PixelTileKey, reach: Int): TileSignature {
        val generations = ArrayList<Long?>((2 * reach + 1) * (2 * reach + 1) * 2)
        for (row in key.row - reach..key.row + reach) for (column in key.column - reach..key.column + reach) {
            val neighbour = PixelTileKey(column, row)
            generations += input.pixels.generationAt(neighbour)
            generations += input.activeDelta?.generationAt(neighbour)
        }
        return TileSignature(effects, input.colorReplacement, input.pixels.surfaceId, input.activeDelta?.surfaceId,
            input.activeDeltaBlend, input.activeDeltaComposite, generations)
    }

    private fun effectTile(input: PixelLayerProjectionInput, effects: PixelLayerEffects, bounds: PixelRect, halo: Int): IntArray {
        val region = PixelRect(bounds.left - halo, bounds.top - halo, bounds.right + halo, bounds.bottom + halo)
            .intersect(PixelRect(0, 0, width, height))
        val source = readResolved(input, region)
        val effected = LayerEffectPixels.apply(source, region.width, region.height, region.left, region.top, effects)
        return IntArray(bounds.width * bounds.height) { index ->
            val x = bounds.left + index % bounds.width - region.left
            val y = bounds.top + index / bounds.width - region.top
            effected[y * region.width + x]
        }
    }

    private fun readResolved(input: PixelLayerProjectionInput, region: PixelRect): IntArray =
        LayerEffectSource.read(input, region, activeComposite)

    private fun writeTile(write: app.inkloom.engine.v5.surface.PixelTileWriteTransaction, key: PixelTileKey, bounds: PixelRect, pixels: IntArray?) {
        val local = PixelRect(0, 0, bounds.width, bounds.height)
        when (format) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> write.editTile(key, local) { output, stride ->
                output.fill(0)
                if (pixels != null) for (y in 0 until bounds.height) pixels.copyInto(output, y * stride, y * bounds.width, (y + 1) * bounds.width)
            }
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> write.editTileF16(key, local) { output, stride ->
                output.fill(0L)
                if (pixels != null) for (y in 0 until bounds.height) for (x in 0 until bounds.width) {
                    val argb = pixels[y * bounds.width + x]
                    output[y * stride + x] = if (argb == 0) 0L else PackedRgbaF16.fromPremultipliedArgb8888(argb)
                }
            }
        }
    }

    private fun tileBounds(key: PixelTileKey): PixelRect {
        val left = key.column * tileSize
        val top = key.row * tileSize
        return PixelRect(left, top, minOf(left + tileSize, width), minOf(top + tileSize, height))
    }

    private data class TileSignature(
        val effects: PixelLayerEffects,
        val colorReplacement: LayerColorReplacement?,
        val surfaceId: String,
        val activeDeltaSurfaceId: String?,
        val activeDeltaBlend: PixelActiveDeltaBlend,
        val activeDeltaComposite: app.inkloom.engine.v5.surface.StrokeComposite,
        val generations: List<Long?>,
    )
}

/** Resolves a live stroke tile over committed layer pixels, as the projection does. */
internal object ActiveDeltaPixels {
    fun resolve(destination: Int, source: Int, blend: PixelActiveDeltaBlend): Int = when {
        source == 0 -> destination
        blend == PixelActiveDeltaBlend.SOURCE_OVER -> over(destination, source)
        blend == PixelActiveDeltaBlend.DESTINATION_OUT -> scale(destination, 255 - (source ushr 24 and 255))
        else -> atop(destination, source)
    }

    private fun over(destination: Int, source: Int): Int {
        val inverse = 255 - (source ushr 24 and 255)
        fun channel(shift: Int) = ((source ushr shift and 255) + (destination ushr shift and 255) * inverse / 255).coerceAtMost(255)
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun scale(pixel: Int, keep: Int): Int {
        fun channel(shift: Int) = (pixel ushr shift and 255) * keep / 255
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun atop(destination: Int, source: Int): Int {
        val destinationAlpha = destination ushr 24 and 255
        if (destinationAlpha == 0) return destination
        val inverse = 255 - (source ushr 24 and 255)
        fun channel(shift: Int) = (((source ushr shift and 255) * destinationAlpha + (destination ushr shift and 255) * inverse) / 255)
            .coerceAtMost(destinationAlpha)
        return (destinationAlpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}

/** What layer effects start from: a layer's pixels with its live stroke and layer colour, shared by both effect caches. */
internal object LayerEffectSource {
    /** [input]'s pixels in [region] with the live stroke and layer colour resolved, as premultiplied ARGB8888. */
    fun read(input: PixelLayerProjectionInput, region: PixelRect, activeComposite: ActiveDeltaComposite): IntArray {
        var pixels = when (input.pixels.pixelFormat) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> input.pixels.copyPremultipliedPixels(region)
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 ->
                input.pixels.copyPremultipliedF16(region).let { f16 -> IntArray(f16.size) { PackedRgbaF16.toPremultipliedArgb8888(f16[it]) } }
        }
        input.activeDelta?.takeIf { it.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888 }?.let { delta ->
            val composite = input.activeDeltaComposite
            val stroke = composite.liveEdge?.let { activeComposite.edgedRegion(delta, it, region) } ?: delta.copyPremultipliedPixels(region)
            val base = pixels
            pixels = IntArray(base.size) { activeComposite.resolve(base[it], stroke[it], input.activeDeltaBlend, composite) }
        }
        input.colorReplacement?.let { color: LayerColorReplacement ->
            val base = pixels
            pixels = IntArray(base.size) { PixelLayerColor.replaceRgba8(base[it], color) }
        }
        return pixels
    }
}
