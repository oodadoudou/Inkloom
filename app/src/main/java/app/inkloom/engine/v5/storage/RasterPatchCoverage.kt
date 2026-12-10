package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey

/** Which tiles of a surface a 1:1 patch at [region] replaces whole, edge tiles clipped to the surface. */
class RasterPatchCoverage(
    private val region: PixelRect,
    private val tileSize: Int,
    private val logicalWidth: Int,
    private val logicalHeight: Int,
) {
    fun coversWhole(key: PixelTileKey): Boolean {
        val left = key.column * tileSize
        val top = key.row * tileSize
        val right = minOf(left + tileSize, logicalWidth)
        val bottom = minOf(top + tileSize, logicalHeight)
        if (left >= right || top >= bottom) return false
        return left >= region.left && top >= region.top && right <= region.right && bottom <= region.bottom
    }
}
