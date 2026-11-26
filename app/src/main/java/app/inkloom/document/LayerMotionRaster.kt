package app.inkloom.document

import app.inkloom.engine.v5.surface.LinearRgba
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

/** Moves a layer's pixels by a keyframe map for playback and export; only tiles the content can reach are written. */
object LayerMotionRaster {
    /**
     * [source] carried by [matrix] (source pixel to output pixel) onto a surface of the same size:
     * hard pixels when [nearest] (pixel art), smooth bilinear otherwise.
     */
    fun transform(source: PixelTileSurfaceSnapshot, matrix: Affine2D, nearest: Boolean): PixelTileSurface {
        val width = source.logicalWidth; val height = source.logicalHeight
        val output = PixelTileSurface(width, height, source.tileSize, pixelFormat = source.pixelFormat)
        val back = matrix.inverted() ?: return output
        val tile = output.tileSize
        val candidates = linkedSetOf<PixelTileKey>()
        source.tileInfo.forEach { info ->
            val x0 = info.key.column * tile.toFloat(); val y0 = info.key.row * tile.toFloat()
            val x1 = minOf(width, (info.key.column + 1) * tile).toFloat(); val y1 = minOf(height, (info.key.row + 1) * tile).toFloat()
            val xs = floatArrayOf(matrix.mapX(x0, y0), matrix.mapX(x1, y0), matrix.mapX(x1, y1), matrix.mapX(x0, y1))
            val ys = floatArrayOf(matrix.mapY(x0, y0), matrix.mapY(x1, y0), matrix.mapY(x1, y1), matrix.mapY(x0, y1))
            val left = floor(xs.min() - 1).toInt().coerceIn(0, width); val right = ceil(xs.max() + 1).toInt().coerceIn(0, width)
            val top = floor(ys.min() - 1).toInt().coerceIn(0, height); val bottom = ceil(ys.max() + 1).toInt().coerceIn(0, height)
            if (right > left && bottom > top) for (y in top / tile..(bottom - 1) / tile) for (x in left / tile..(right - 1) / tile) candidates += PixelTileKey(x, y)
        }
        fun pixel(x: Int, y: Int) = if (x in 0 until width && y in 0 until height) source.pixelAt(x, y) else 0
        fun linear(x: Int, y: Int) = if (x in 0 until width && y in 0 until height) source.linearPixelAt(x, y) else TRANSPARENT
        output.beginWrite("keyframe motion").use { write ->
            candidates.forEach { key ->
                val tw = minOf(tile, width - key.column * tile); val th = minOf(tile, height - key.row * tile)
                fun sourceX(x: Int, y: Int) = back.mapX(key.column * tile + x + .5f, key.row * tile + y + .5f)
                fun sourceY(x: Int, y: Int) = back.mapY(key.column * tile + x + .5f, key.row * tile + y + .5f)
                if (source.pixelFormat.isHighPrecision) write.editTileF16(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val sx = sourceX(x, y); val sy = sourceY(x, y)
                        val color = if (nearest) linear(floor(sx).toInt(), floor(sy).toInt()) else {
                            val ix = floor(sx - .5f).toInt(); val iy = floor(sy - .5f).toInt(); val tx = sx - .5f - ix; val ty = sy - .5f - iy
                            val a = linear(ix, iy); val b = linear(ix + 1, iy); val c = linear(ix, iy + 1); val d = linear(ix + 1, iy + 1)
                            fun channel(f: (LinearRgba) -> Float) = f(a) * (1 - tx) * (1 - ty) + f(b) * tx * (1 - ty) + f(c) * (1 - tx) * ty + f(d) * tx * ty
                            LinearRgba(channel { it.red }, channel { it.green }, channel { it.blue }, channel { it.alpha })
                        }
                        pixels[y * stride + x] = PackedRgbaF16.packPremultiplied(color.red, color.green, color.blue, color.alpha)
                    }
                } else write.editTile(key, PixelRect(0, 0, tw, th)) { pixels, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val sx = sourceX(x, y); val sy = sourceY(x, y)
                        pixels[y * stride + x] = if (nearest) pixel(floor(sx).toInt(), floor(sy).toInt()) else {
                            val ix = floor(sx - .5f).toInt(); val iy = floor(sy - .5f).toInt(); val tx = sx - .5f - ix; val ty = sy - .5f - iy
                            val a = pixel(ix, iy); val b = pixel(ix + 1, iy); val c = pixel(ix, iy + 1); val d = pixel(ix + 1, iy + 1)
                            fun channel(shift: Int): Int = round((a ushr shift and 255) * (1 - tx) * (1 - ty) + (b ushr shift and 255) * tx * (1 - ty) +
                                (c ushr shift and 255) * (1 - tx) * ty + (d ushr shift and 255) * tx * ty).toInt().coerceIn(0, 255)
                            (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
                        }
                    }
                }
            }
            write.commit().close()
        }
        return output
    }

    private val TRANSPARENT = LinearRgba(0f, 0f, 0f, 0f)
}
