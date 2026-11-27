package app.inkloom.document

import app.inkloom.engine.v5.composite.ExtendedSrgb
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A decoded image material: premultiplied ARGB8888, possibly smaller than the original file. */
class PatternImage(val width: Int, val height: Int, val premultiplied: IntArray) {
    init { require(width > 0 && height > 0 && premultiplied.size >= width * height) { "Pattern image is empty" } }
}

/**
 * Where each page pixel of an image material layer reads its image: the inverse of the
 * material's placement, scale and rotation, with the decoded size standing in for the file size.
 */
class ImagePatternMapping(private val material: LayerGenerator.ImageMaterial, private val imageWidth: Int,
    private val imageHeight: Int, pageWidth: Int, pageHeight: Int) {
    private val pixelScale = material.scale.coerceIn(LayerGenerator.ImageMaterial.MIN_SCALE, LayerGenerator.ImageMaterial.MAX_SCALE) *
        material.imageWidth.coerceAtLeast(1) / imageWidth
    private val centerX = material.centerX * pageWidth
    private val centerY = material.centerY * pageHeight
    private val cos = cos(material.angleDegrees * PI.toFloat() / 180f)
    private val sin = sin(material.angleDegrees * PI.toFloat() / 180f)
    private val originX = imageWidth / 2f + material.offsetX * imageWidth
    private val originY = imageHeight / 2f + material.offsetY * imageHeight

    /** Image coordinates of page point ([x], [y]). */
    fun imageX(x: Float, y: Float): Float = ((x - centerX) * cos + (y - centerY) * sin) / pixelScale + originX
    fun imageY(x: Float, y: Float): Float = (-(x - centerX) * sin + (y - centerY) * cos) / pixelScale + originY

    /** Page bounds of one untiled copy, grown by a pixel for the filtered edge. */
    fun pageBounds(): PixelRect {
        val corners = listOf(0f to 0f, imageWidth.toFloat() to 0f, 0f to imageHeight.toFloat(), imageWidth.toFloat() to imageHeight.toFloat())
            .map { (u, v) ->
                val dx = (u - originX) * pixelScale; val dy = (v - originY) * pixelScale
                (centerX + dx * cos - dy * sin) to (centerY + dx * sin + dy * cos)
            }
        return PixelRect(floor(corners.minOf { it.first }).toInt() - 1, floor(corners.minOf { it.second }).toInt() - 1,
            floor(corners.maxOf { it.first }).toInt() + 2, floor(corners.maxOf { it.second }).toInt() + 2)
    }
}

/** Pure sampling maths for image materials. */
object ImagePattern {
    /** The image column or row for index [i] of a repeating pattern [n] wide; [mirror] reflects every other copy. */
    fun wrap(i: Int, n: Int, mirror: Boolean): Int {
        if (!mirror) return Math.floorMod(i, n)
        val m = Math.floorMod(i, 2 * n)
        return if (m < n) m else 2 * n - 1 - m
    }

    /** Bilinear premultiplied sample at image point ([u], [v]); outside an untiled direction is transparent. */
    fun sample(image: PatternImage, u: Float, v: Float, tiling: ImageTiling, mirror: Boolean): Int {
        val fx = u - .5f; val fy = v - .5f
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
        val tx = fx - x0; val ty = fy - y0
        fun fetch(x: Int, y: Int): Int {
            val ix = if (tiling.horizontal) wrap(x, image.width, mirror) else x.takeIf { it in 0 until image.width } ?: return 0
            val iy = if (tiling.vertical) wrap(y, image.height, mirror) else y.takeIf { it in 0 until image.height } ?: return 0
            return image.premultiplied[iy * image.width + ix]
        }
        val a = fetch(x0, y0); val b = fetch(x0 + 1, y0); val c = fetch(x0, y0 + 1); val d = fetch(x0 + 1, y0 + 1)
        if (a == b && a == c && a == d) return a
        fun channel(shift: Int): Int {
            fun of(p: Int) = (p ushr shift and 255).toFloat()
            val top = of(a) + (of(b) - of(a)) * tx; val bottom = of(c) + (of(d) - of(c)) * tx
            return (top + (bottom - top) * ty + .5f).toInt().coerceIn(0, 255)
        }
        val alpha = channel(24)
        return (alpha shl 24) or (channel(16).coerceAtMost(alpha) shl 16) or (channel(8).coerceAtMost(alpha) shl 8) or channel(0).coerceAtMost(alpha)
    }
}

/**
 * Renders an image material layer into a page-sized tile surface one tile at a time. Tiles the
 * material does not reach are never written, so a small placed image stays a few tiles.
 */
internal object ImageMaterialRenderer {
    fun render(material: LayerGenerator.ImageMaterial, image: PatternImage, width: Int, height: Int,
        format: PixelTileFormat): PixelTileSurface {
        require(width in 1..8192 && height in 1..8192) { "Image material layers support up to 8192 pixels per side" }
        val mapping = ImagePatternMapping(material, image.width, image.height, width, height)
        val reach = if (material.tiling == ImageTiling.NONE) mapping.pageBounds() else PixelRect(0, 0, width, height)
        val surface = PixelTileSurface(width, height, pixelFormat = format)
        val tile = surface.tileSize
        val pixels = IntArray(tile * tile)
        surface.beginWrite("image material").use { write ->
            for (row in 0 until (height + tile - 1) / tile) for (column in 0 until (width + tile - 1) / tile) {
                val left = column * tile; val top = row * tile
                val w = minOf(tile, width - left); val h = minOf(tile, height - top)
                if (left >= reach.right || top >= reach.bottom || left + w <= reach.left || top + h <= reach.top) continue
                var any = false
                for (y in 0 until h) for (x in 0 until w) {
                    val px = left + x + .5f; val py = top + y + .5f
                    val value = ImagePattern.sample(image, mapping.imageX(px, py), mapping.imageY(px, py), material.tiling, material.mirror)
                    pixels[y * w + x] = value
                    if (value != 0) any = true
                }
                if (!any) continue
                val key = PixelTileKey(column, row)
                if (format.isHighPrecision) write.editTileF16(key, PixelRect(0, 0, w, h)) { out, stride ->
                    for (y in 0 until h) for (x in 0 until w) out[y * stride + x] = toLinear(pixels[y * w + x])
                } else write.editTile(key, PixelRect(0, 0, w, h)) { out, stride ->
                    for (y in 0 until h) pixels.copyInto(out, y * stride, y * w, y * w + w)
                }
            }
            write.commit().close()
        }
        return surface
    }

    private fun toLinear(premultiplied: Int): Long {
        val alpha = (premultiplied ushr 24 and 255) / 255f
        if (alpha == 0f) return 0L
        fun linear(shift: Int) = ExtendedSrgb.decode((premultiplied ushr shift and 255) / 255f / alpha) * alpha
        return PackedRgbaF16.packPremultiplied(linear(16), linear(8), linear(0), alpha)
    }
}
