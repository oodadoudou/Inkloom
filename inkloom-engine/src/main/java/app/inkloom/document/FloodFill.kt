package app.inkloom.document

import android.graphics.Bitmap
import app.inkloom.engine.v5.fill.BucketRegion
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.settings.FillExpansionShape

/** Native scanline flood fill used by the paint-bucket, ColorDrop and automatic-selection tools.
 * [tolerance] is the maximum per-channel difference (0..255) from the touched source pixel. */
object FloodFill {
    data class Result(val mask: Bitmap, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left + 1
        val height: Int get() = bottom - top + 1
        val isEmpty: Boolean get() = width <= 0 || height <= 0
    }

    /**
     * [pagePixels] (close gap, area scaling) in sample pixels at [scale] sample pixels per page pixel,
     * rounded, and never rounded away: a large page samples at a fifth of its size, where a few
     * pixels' setting truncated to 0 and switched the option off.
     */
    fun samplePixels(pagePixels: Float, scale: Float): Int {
        if (!pagePixels.isFinite() || pagePixels == 0f || !(scale > 0f)) return 0
        val magnitude = kotlin.math.round(kotlin.math.abs(pagePixels) * scale).toInt().coerceAtLeast(1)
        return if (pagePixels < 0f) -magnitude else magnitude
    }

    fun fill(
        source: Bitmap,
        startX: Int,
        startY: Int,
        tolerance: Int,
        closeGapPixels: Int = 0,
        areaScalingPixels: Int = 0,
        targetColor: Int? = null,
        expansionShape: FillExpansionShape = FillExpansionShape.ROUND,
        antiAlias: Boolean = true,
        /** "Apply to connected pixels only"; off fills every pixel of that colour. */
        connectedOnly: Boolean = true,
        /** "Fill narrow areas", with Close gap: tips thinner than the gap are filled too. */
        narrowAreas: Boolean = false,
        /** The reference app's enclosed transparent area: how far the area runs under its lines (see [BucketRegion.Options.underLinePixels]). */
        underLinePixels: Int = 0,
        /** Fewer tiny misses at the tips between lines (see [BucketRegion.Options.tipPixels]). */
        tipPixels: Int = 0,
    ): Result {
        if (source.isRecycled || startX !in 0 until source.width || startY !in 0 until source.height) {
            return empty()
        }
        // Close gap goes through BucketRegion, which grows each closed area back to its lines and
        // still fills a tap inside an area narrower than the gap; the native fill stopped the gap's
        // width short of every line and filled nothing in a narrow area. A shrinking area scale goes
        // there too: the native one also peeled the fill away from the page edge.
        if (!connectedOnly || closeGapPixels > 0 || areaScalingPixels < 0 || underLinePixels > 0 || tipPixels > 0 ||
            (expansionShape == FillExpansionShape.DARKEST && areaScalingPixels > 0)) {
            return region(source, startX, startY, BucketRegion.Options(tolerance, closeGapPixels.coerceIn(0, MAX_CLOSE_GAP),
                areaScalingPixels.coerceIn(-MAX_EFFECT_RADIUS, MAX_EFFECT_RADIUS), targetColor, expansionShape, connectedOnly, narrowAreas,
                underLinePixels.coerceIn(0, MAX_CLOSE_GAP), tipPixels.coerceIn(0, MAX_CLOSE_GAP)))
        }
        val fullMask = scratchMask(source.width, source.height)
        val bounds = NativeRasterOps.floodFill(
            source = source,
            destination = fullMask,
            startX = startX,
            startY = startY,
            tolerance = tolerance.coerceIn(0, 255),
            closeGapPixels = closeGapPixels.coerceIn(0, MAX_CLOSE_GAP),
            areaScalingPixels = areaScalingPixels.coerceIn(-MAX_EFFECT_RADIUS, MAX_EFFECT_RADIUS),
            targetColor = targetColor,
            expansionShape = when (expansionShape) {
                FillExpansionShape.ROUND -> 0
                FillExpansionShape.RECTANGLE -> 1
                FillExpansionShape.DARKEST -> 0
            },
            antiAlias = antiAlias,
        )
        if (bounds == null || bounds.isEmpty) {
            return empty()
        }
        // Threshold dragging recomputes this mask many times per second. Retain the full-size JNI
        // destination per worker thread and copy only the bounded result owned by the caller.
        // Bitmap's native subset copy avoids routing a pure pixel transfer through Canvas.
        val subset = Bitmap.createBitmap(fullMask, bounds.left, bounds.top, bounds.width(), bounds.height())
        val cropped = if (subset === fullMask) fullMask.copy(Bitmap.Config.ARGB_8888, true) else subset
        return Result(cropped, bounds.left, bounds.top, bounds.right - 1, bounds.bottom - 1)
    }

    /** The options the native fill lacks, through [BucketRegion]; a hard-edged mask in the native's layout. */
    private fun region(source: Bitmap, startX: Int, startY: Int, options: BucketRegion.Options): Result {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val mask = BucketRegion.mask(pixels, width, height, startX, startY, options) ?: return empty()
        var left = width; var top = height; var right = -1; var bottom = -1
        for (index in mask.indices) {
            if (!mask[index]) continue
            val x = index % width
            val y = index / width
            if (x < left) left = x; if (x > right) right = x
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < left) return empty()
        val cropWidth = right - left + 1
        val cropHeight = bottom - top + 1
        val cropped = IntArray(cropWidth * cropHeight)
        for (y in 0 until cropHeight) {
            val row = (top + y) * width + left
            for (x in 0 until cropWidth) if (mask[row + x]) cropped[y * cropWidth + x] = -1
        }
        val bitmap = Bitmap.createBitmap(cropped, cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
        return Result(bitmap, left, top, right, bottom)
    }

    private fun scratchMask(width: Int, height: Int): Bitmap {
        val current = scratchMasks.get()
        if (current != null && !current.isRecycled && current.width == width && current.height == height) return current
        current?.takeUnless(Bitmap::isRecycled)?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also(scratchMasks::set)
    }

    private fun empty() = Result(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), 0, 0, -1, -1)

    private val scratchMasks = ThreadLocal<Bitmap>()
    private const val MAX_EFFECT_RADIUS = 64
    /** Leak prevention reaches 100 px, as in the reference app. */
    private const val MAX_CLOSE_GAP = app.inkloom.engine.v5.fill.EncloseFill.MAX_PIXELS
}
