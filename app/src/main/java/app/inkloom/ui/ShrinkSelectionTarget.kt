package app.inkloom.ui

import app.inkloom.document.AdvancedFillMask
import app.inkloom.document.AdvancedFillTarget
import app.inkloom.engine.v5.fill.EncloseFill
import app.inkloom.engine.v5.selection.ShrinkSelection
import app.inkloom.settings.AutoSelectExtras

/**
 * Shrink selection with the Closed area fill settings: Target color (all, or the transparent,
 * black or white areas, or the areas they surround) with its Tolerance, then Area scaling.
 */
internal object ShrinkSelectionTarget {
    fun coverage(pixels: IntArray, width: Int, height: Int, enclosure: ByteArray, scanned: Boolean, closeGap: Int, scalingPixels: Int,
                 extras: AutoSelectExtras = ActiveCanvasPreferences.value.autoSelect): ByteArray {
        val rule = if (scanned) EncloseFill.LineRule.INK else EncloseFill.LineRule.ALPHA
        val base = if (extras.shrinkTarget == AdvancedFillTarget.ALL || !extras.shrinkTarget.closedArea)
            ShrinkSelection.compute(pixels, width, height, enclosure, rule, closeGap)
        else AdvancedFillMask.compute(pixels, width, height, enclosure, AdvancedFillMask.Options(target = extras.shrinkTarget,
            tolerance = extras.shrinkTolerance, closedArea = true, closeGapPixels = closeGap, antiAlias = false, inkLines = scanned, underLinePixels = 0))
        if (scalingPixels == 0) return base
        val scaled = AdvancedFillMask.scale(BooleanArray(base.size) { base[it].toInt() != 0 }, width, height, scalingPixels,
            app.inkloom.settings.FillExpansionShape.ROUND, pixels)
        return ByteArray(scaled.size) { if (scaled[it]) 255.toByte() else 0 }
    }
}

/** Auto select's flood with the Close gap length, Fill narrow areas, Area scaling and Anti-aliasing. */
internal object AutoSelectFlood {
    /** [pageScale]: sample pixels per page pixel. The smart border keeps its own reading of edges. */
    fun fill(page: android.graphics.Bitmap, x: Int, y: Int, tolerance: Int, smartBorder: Boolean, gapLevel: Int, pageScale: Float,
             extras: AutoSelectExtras = ActiveCanvasPreferences.value.autoSelect,
             /** Transparent for the enclosed transparent area; null takes the touched colour. */
             targetColor: Int? = null, underLinePixels: Int = 0): app.inkloom.document.FloodFill.Result =
        if (smartBorder) app.inkloom.document.FloodFill.fill(page, x, y, tolerance)
        else app.inkloom.document.FloodFill.fill(page, x, y, tolerance,
            closeGapPixels = app.inkloom.document.FloodFill.samplePixels(extras.closeGap(gapLevel), pageScale),
            areaScalingPixels = app.inkloom.document.FloodFill.samplePixels(extras.areaScalingPixels, pageScale),
            targetColor = targetColor,
            expansionShape = extras.scalingMode, antiAlias = extras.antiAlias, narrowAreas = extras.narrowAreas, underLinePixels = underLinePixels)
}

/** Shrink selection's Area scaling, sample pixels for [pageScale] sample pixels per page pixel. */
internal fun shrinkSelectionGrow(pageScale: Float): Int =
    kotlin.math.round(ActiveCanvasPreferences.value.autoSelect.shrinkAreaScalingPixels * pageScale).toInt()
