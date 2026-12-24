package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.tools.NativeRasterOps

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect

/** Read-only selection alpha sampled directly into a tool's dirty raster region. */
internal class RasterSelectionMask(
    private val sparse: MaskTileSurfaceSnapshot?,
    private val surfaceWidth: Int,
    private val surfaceHeight: Int,
) {
    /** Nothing is selected, so a tool works everywhere. */
    val selectsAll: Boolean get() = sparse?.takeUnless(MaskTileSurfaceSnapshot::isEmpty) == null

    /** The selection's share of each pixel of [bounds], 0..1; null when nothing is selected. */
    fun shares(bounds: PixelRect): FloatArray? {
        val source = sparse?.takeUnless(MaskTileSurfaceSnapshot::isEmpty) ?: return null
        val out = FloatArray(bounds.width * bounds.height)
        eachAlpha(source, bounds.left, bounds.top, bounds.width, bounds.height) { index, alpha -> out[index] = alpha / 255f }
        return out
    }

    private inline fun eachAlpha(source: MaskTileSurfaceSnapshot, left: Int, top: Int, width: Int, height: Int, use: (Int, Int) -> Unit) {
        for (y in 0 until height) {
            val sourceY = ((top + y + .5f) * source.logicalHeight / surfaceHeight)
                .toInt().coerceIn(0, source.logicalHeight - 1)
            for (x in 0 until width) {
                val sourceX = ((left + x + .5f) * source.logicalWidth / surfaceWidth)
                    .toInt().coerceIn(0, source.logicalWidth - 1)
                use(y * width + x, source.alphaAt(sourceX, sourceY))
            }
        }
    }

    fun apply(target: Bitmap, globalBounds: Rect): Boolean {
        if (target.isRecycled || globalBounds.isEmpty) return false
        val sparseMask = sparse?.takeUnless(MaskTileSurfaceSnapshot::isEmpty)
        if (sparseMask != null) return applySparse(target, globalBounds, sparseMask)
        return true
    }

    /** Builds only the tool's dirty ROI; the document selection remains sparse and immutable. */
    private fun applySparse(target: Bitmap, globalBounds: Rect, source: MaskTileSurfaceSnapshot): Boolean {
        val width = globalBounds.width().coerceAtMost(target.width)
        val height = globalBounds.height().coerceAtMost(target.height)
        if (width <= 0 || height <= 0) return false
        val pixels = IntArray(width * height)
        eachAlpha(source, globalBounds.left, globalBounds.top, width, height) { index, alpha ->
            pixels[index] = (alpha shl 24) or (Color.WHITE and 0x00ffffff)
        }
        val localMask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            localMask.setPixels(pixels, 0, width, 0, 0, width, height)
            NativeRasterOps.applySelectionAlpha(target, localMask, 0, 0, width, height, width, height)
        } finally {
            localMask.recycle()
        }
    }
}
