package app.inkloom.document

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A layer mask carried by a keyframe map, as CSP moves a mask with its layer (linked) or by the mask's
 * own keys (unlinked). Outside the mask's own pixels it keeps its default (hide all or show all).
 */
object MaskMotionRaster {
    fun transform(source: MaskTileSurfaceSnapshot, matrix: Affine2D): MaskTileSurfaceSnapshot {
        val width = source.logicalWidth; val height = source.logicalHeight; val tile = source.tileSize
        val output = MaskTileSurface(width, height, tile, initialDefaultAlpha = source.defaultAlpha)
        val back = matrix.inverted() ?: return output.snapshot()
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
        // The mask's own default lies beyond its edge, so a show-all mask stays show-all where it moves away.
        fun alpha(x: Int, y: Int) = if (x in 0 until width && y in 0 until height) source.alphaAt(x, y) else source.defaultAlpha
        output.beginWrite("mask keyframe motion").use { write ->
            candidates.forEach { key ->
                val tw = minOf(tile, width - key.column * tile); val th = minOf(tile, height - key.row * tile)
                write.editTile(key, PixelRect(0, 0, tw, th)) { bytes, stride ->
                    for (y in 0 until th) for (x in 0 until tw) {
                        val px = key.column * tile + x + .5f; val py = key.row * tile + y + .5f
                        val sx = back.mapX(px, py) - .5f; val sy = back.mapY(px, py) - .5f
                        val ix = floor(sx).toInt(); val iy = floor(sy).toInt(); val tx = sx - ix; val ty = sy - iy
                        val value = alpha(ix, iy) * (1 - tx) * (1 - ty) + alpha(ix + 1, iy) * tx * (1 - ty) +
                            alpha(ix, iy + 1) * (1 - tx) * ty + alpha(ix + 1, iy + 1) * tx * ty
                        bytes[y * stride + x] = value.roundToInt().coerceIn(0, 255).toByte()
                    }
                }
            }
            write.commit()
        }
        return output.snapshot()
    }
}
