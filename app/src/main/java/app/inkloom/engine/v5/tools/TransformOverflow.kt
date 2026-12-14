package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface

/**
 * A transform's pixels past the page's edges, on [surface], which reaches over them: the page's own
 * [pageWidth] x [pageHeight] pixels sit at ([left], [top]) in it. An infinite page grows to take them.
 */
class TransformOverflow(
    val surface: PixelTileSurface,
    val left: Int,
    val top: Int,
    val pageWidth: Int,
    val pageHeight: Int,
) {
    /** Where the pixels reach, in page pixels; it starts above or left of the page when they spill there. */
    val bounds: PixelRect get() = PixelRect(-left, -top, surface.logicalWidth - left, surface.logicalHeight - top)

    /** Whether any drawn pixel lies past the page. */
    fun reachesPastPage(): Boolean {
        val source = surface.snapshot()
        val page = PixelRect(left, top, left + pageWidth, top + pageHeight)
        val size = source.tileSize
        return source.tileInfo.any { info ->
            if (info.nonTransparentPixelCount == 0) return@any false
            val tile = PixelRect(info.key.column * size, info.key.row * size,
                minOf((info.key.column + 1) * size, source.logicalWidth), minOf((info.key.row + 1) * size, source.logicalHeight))
            if (tile.intersect(page) == tile) return@any false
            val pixels = source.copyPremultipliedPixels(tile)
            (0 until tile.height).any { y -> (0 until tile.width).any { x ->
                val px = tile.left + x; val py = tile.top + y
                (px < page.left || px >= page.right || py < page.top || py >= page.bottom) && pixels[y * tile.width + x] ushr 24 != 0
            } }
        }
    }

    /**
     * Writes the pixels past the old page into [target], a page grown from it whose old page starts at
     * ([offsetX], [offsetY]). Pixels on the old page are left alone: the grown page already has them.
     */
    fun pasteInto(target: PixelTileSurface, offsetX: Int, offsetY: Int) {
        require(target.pixelFormat == surface.pixelFormat) { "The grown page keeps the layer's pixel format" }
        val source = surface.snapshot()
        val page = PixelRect(left, top, left + pageWidth, top + pageHeight)
        val shiftX = offsetX - left; val shiftY = offsetY - top
        val size = source.tileSize
        val highPrecision = surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        target.beginWrite("transform overflow").use { write ->
            source.tileInfo.filter { it.nonTransparentPixelCount > 0 }.forEach { info ->
                val tile = PixelRect(info.key.column * size, info.key.row * size,
                    minOf((info.key.column + 1) * size, source.logicalWidth), minOf((info.key.row + 1) * size, source.logicalHeight))
                // A tile wholly on the old page has nothing to add.
                if (tile.intersect(page) == tile) return@forEach
                val destination = PixelRect(tile.left + shiftX, tile.top + shiftY, tile.right + shiftX, tile.bottom + shiftY)
                    .intersect(PixelRect(0, 0, target.logicalWidth, target.logicalHeight))
                if (destination.isEmpty) return@forEach
                val argb = if (highPrecision) null else source.copyPremultipliedPixels(tile)
                val f16 = if (highPrecision) source.copyPremultipliedF16(tile) else null
                val ts = target.tileSize
                for (row in destination.top / ts..(destination.bottom - 1) / ts) for (column in destination.left / ts..(destination.right - 1) / ts) {
                    val tileLeft = column * ts; val tileTop = row * ts
                    val local = PixelRect(maxOf(destination.left, tileLeft) - tileLeft, maxOf(destination.top, tileTop) - tileTop,
                        minOf(destination.right, tileLeft + ts) - tileLeft, minOf(destination.bottom, tileTop + ts) - tileTop)
                    fun each(block: (index: Int, from: Int) -> Unit, stride: Int) {
                        for (y in local.top until local.bottom) for (x in local.left until local.right) {
                            val sx = tileLeft + x - shiftX; val sy = tileTop + y - shiftY
                            if (sx >= page.left && sx < page.right && sy >= page.top && sy < page.bottom) continue
                            block(y * stride + x, (sy - tile.top) * tile.width + sx - tile.left)
                        }
                    }
                    val key = PixelTileKey(column, row)
                    if (f16 != null) write.editTileF16(key, local) { pixels, stride -> each({ i, from -> pixels[i] = f16[from] }, stride) }
                    else write.editTile(key, local) { pixels, stride -> each({ i, from -> pixels[i] = requireNotNull(argb)[from] }, stride) }
                }
            }
            write.commit().close()
        }
    }
}
