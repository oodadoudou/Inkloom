package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.roundToInt

/**
 * "Texture overlay": the texture's brightness is laid over the backdrop with the Overlay
 * formula. Mid grey leaves the backdrop alone, dark grain darkens and light grain lightens; the
 * backdrop keeps its alpha, so the texture never shows over transparent areas.
 */
object TextureOverlayMath {
    fun overlay(base: Float, texture: Float): Float =
        if (base <= .5f) 2f * base * texture else 1f - 2f * (1f - base) * (1f - texture)

    /** Display-encoded brightness of a premultiplied ARGB8888 texture pixel; transparent reads as mid grey. */
    fun brightness(texture: Int): Float {
        val alpha = texture ushr 24 and 255
        if (alpha == 0) return .5f
        val r = (texture ushr 16 and 255) / alpha.toFloat()
        val g = (texture ushr 8 and 255) / alpha.toFloat()
        val b = (texture and 255) / alpha.toFloat()
        return (.2126f * r + .7152f * g + .0722f * b).coerceIn(0f, 1f)
    }

    /** [backdrop] (premultiplied ARGB8888) modulated by [texture] at [weight] 0..1 times the texture's alpha. */
    fun blendRgba8(backdrop: Int, texture: Int, weight: Float): Int {
        val alpha = backdrop ushr 24 and 255
        val textureAlpha = (texture ushr 24 and 255) / 255f
        val amount = (weight * textureAlpha).coerceIn(0f, 1f)
        if (alpha == 0 || amount == 0f) return backdrop
        val t = brightness(texture)
        fun channel(shift: Int): Int {
            val straight = (backdrop ushr shift and 255) / alpha.toFloat()
            val mixed = straight + (overlay(straight, t) - straight) * amount
            return (mixed * alpha).roundToInt().coerceIn(0, alpha)
        }
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** The F16 form: linear premultiplied values, blended in display encoding like the 8-bit path. */
    fun blendF16(backdrop: Long, texture: Long, weight: Float): Long {
        val alpha = PackedRgbaF16.alpha(backdrop)
        val textureAlpha = PackedRgbaF16.alpha(texture).coerceIn(0f, 1f)
        val amount = (weight * textureAlpha).coerceIn(0f, 1f)
        if (alpha <= 0f || amount == 0f) return backdrop
        fun display(premultiplied: Float, a: Float) = ExtendedSrgb.encode(premultiplied / a)
        val t = (.2126f * display(PackedRgbaF16.premultipliedRed(texture), textureAlpha) +
            .7152f * display(PackedRgbaF16.premultipliedGreen(texture), textureAlpha) +
            .0722f * display(PackedRgbaF16.premultipliedBlue(texture), textureAlpha)).coerceIn(0f, 1f)
        fun channel(premultiplied: Float): Float {
            val straight = display(premultiplied, alpha)
            return ExtendedSrgb.decode(straight + (overlay(straight.coerceIn(0f, 1f), t) - straight) * amount) * alpha
        }
        return PackedRgbaF16.packPremultiplied(channel(PackedRgbaF16.premultipliedRed(backdrop)),
            channel(PackedRgbaF16.premultipliedGreen(backdrop)), channel(PackedRgbaF16.premultipliedBlue(backdrop)), alpha)
    }
}

/** The backdrop with a texture layer overlaid, recomputed only for tiles whose inputs changed. */
internal class PixelTextureOverlayCache(
    private val width: Int,
    private val height: Int,
    private val tileSize: Int,
    private val format: PixelTileFormat,
    surfaceId: String,
) {
    private val output = PixelTileSurface(width, height, tileSize, surfaceId, pixelFormat = format)
    private class Inputs(val backdrop: PixelTileSurfaceSnapshot, val texture: PixelTileSurfaceSnapshot, val amount: Float,
        val mask: MaskTileSurfaceSnapshot?, val coverage: PixelTileSurfaceSnapshot?)
    private var last: Inputs? = null
    private val signatures = TileSignatures<List<Any?>>()

    fun update(backdrop: PixelTileSurfaceSnapshot, texture: PixelTileSurfaceSnapshot, strength: Float,
        mask: MaskTileSurfaceSnapshot?, coverage: PixelTileSurfaceSnapshot? = null): PixelLayerProjectionUpdate {
        for (surface in listOfNotNull(backdrop, texture, coverage)) require(surface.logicalWidth == width &&
            surface.logicalHeight == height && surface.tileSize == tileSize && surface.pixelFormat == format) { "Texture overlay inputs are incompatible" }
        val amount = strength.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        if (amount == 0f) return PixelLayerProjectionUpdate(backdrop, 0, backdrop.tileCount)
        // The whole mask counts for every tile, so a changed one makes every tile again.
        val candidates = last?.takeIf { it.amount == amount && it.mask === mask }?.let { previous ->
            hashSetOf<PixelTileKey>().also { changed ->
                TileChanges.collect(previous.backdrop, backdrop, changed)
                TileChanges.collect(previous.texture, texture, changed)
                TileChanges.collect(previous.coverage, coverage, changed)
            }
        }
        val dirty = signatures.changes(candidates, backdrop::tileKeys) { key ->
            backdrop.generationAt(key)?.let { generation -> listOf(backdrop.surfaceId, generation, texture.surfaceId, texture.generationAt(key),
                amount.toBits(), mask?.surfaceId, mask?.revision, mask?.defaultAlpha, coverage?.surfaceId, coverage?.generationAt(key)) }
        }
        if (dirty.isNotEmpty()) output.beginWrite("texture overlay").use { write ->
            dirty.forEach { (key, signature) -> if (signature != null) writeTile(write, key, backdrop, texture, amount, mask, coverage) else clearTile(write, key) }
            write.commit().close()
        }
        signatures.apply(dirty)
        last = Inputs(backdrop, texture, amount, mask, coverage)
        return PixelLayerProjectionUpdate(output.snapshot(), dirty.size, signatures.size - dirty.values.count { it != null })
    }

    private fun writeTile(write: app.inkloom.engine.v5.surface.PixelTileWriteTransaction, key: PixelTileKey,
        backdrop: PixelTileSurfaceSnapshot, texture: PixelTileSurfaceSnapshot, amount: Float,
        mask: MaskTileSurfaceSnapshot?, coverage: PixelTileSurfaceSnapshot?) {
        val area = bounds(key); val local = PixelRect(0, 0, area.width, area.height)
        fun weight(x: Int, y: Int, clip: Float) = amount * clip * (mask?.let {
            val mx = ((area.left + x + .5f) * it.logicalWidth / width).toInt().coerceIn(0, it.logicalWidth - 1)
            val my = ((area.top + y + .5f) * it.logicalHeight / height).toInt().coerceIn(0, it.logicalHeight - 1)
            it.alphaAt(mx, my) / 255f
        } ?: 1f)
        when (format) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> write.editTile(key, local) { pixels, stride ->
                val textureTile = texture.readRgba8Tile(key) { it }
                val clip = coverage?.let { surface -> surface.readRgba8Tile(key) { it } ?: IntArray(0) }
                backdrop.readRgba8Tile(key) { source ->
                    for (y in 0 until area.height) for (x in 0 until area.width) {
                        val i = y * stride + x
                        val clipWeight = clip?.let { if (it.isEmpty()) 0f else (it[i] ushr 24 and 255) / 255f } ?: 1f
                        pixels[i] = if (textureTile == null) source[i]
                            else TextureOverlayMath.blendRgba8(source[i], textureTile[i], weight(x, y, clipWeight))
                    }
                }
            }
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> write.editTileF16(key, local) { pixels, stride ->
                val textureTile = texture.readF16Tile(key) { it }
                val clip = coverage?.let { surface -> surface.readF16Tile(key) { it } ?: LongArray(0) }
                backdrop.readF16Tile(key) { source ->
                    for (y in 0 until area.height) for (x in 0 until area.width) {
                        val i = y * stride + x
                        val clipWeight = clip?.let { if (it.isEmpty()) 0f else PackedRgbaF16.alpha(it[i]).coerceIn(0f, 1f) } ?: 1f
                        pixels[i] = if (textureTile == null) source[i]
                            else TextureOverlayMath.blendF16(source[i], textureTile[i], weight(x, y, clipWeight))
                    }
                }
            }
        }
    }

    private fun clearTile(write: app.inkloom.engine.v5.surface.PixelTileWriteTransaction, key: PixelTileKey) {
        val area = bounds(key); val local = PixelRect(0, 0, area.width, area.height)
        when (format) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> write.editTile(key, local) { pixels, _ -> pixels.fill(0) }
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> write.editTileF16(key, local) { pixels, _ -> pixels.fill(0L) }
        }
    }

    private fun bounds(key: PixelTileKey) = PixelRect(key.column * tileSize, key.row * tileSize,
        minOf(width, (key.column + 1) * tileSize), minOf(height, (key.row + 1) * tileSize))
}
