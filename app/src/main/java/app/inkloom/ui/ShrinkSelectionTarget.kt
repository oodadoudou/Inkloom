package app.inkloom.ui

import app.inkloom.document.AdvancedFillMask
import app.inkloom.document.AdvancedFillTarget
import app.inkloom.engine.v5.fill.EncloseFill
import app.inkloom.engine.v5.selection.ShrinkSelection
import app.inkloom.settings.AutoSelectExtras
import app.inkloom.settings.RegionSampling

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

/**
 * How the magic wand reads the page for its sampling mode: what it floods, how tolerant it is, and
 * how far the area runs under the lines and into the tips between them. [extras] is the settings
 * with what a mode cannot use taken out.
 */
internal class WandReading(val sampling: RegionSampling, settings: AutoSelectExtras) {
    /** The touched drawing has a hard edge at its last pixel and no gaps to close. */
    val extras: AutoSelectExtras = if (sampling == RegionSampling.DRAWN) settings.copy(antiAlias = false, closeGapPixels = 0f) else settings
    val connected: Boolean get() = sampling != RegionSampling.ALL_COLORS
    /** Transparency is judged on the drawing alone, without the paper. */
    val includePaper: Boolean get() = !sampling.byTransparency
    /** Null takes the touched colour. The drawn area is flooded in the page's transparency turned round. */
    val target: Int? get() = if (sampling.byTransparency) android.graphics.Color.TRANSPARENT else null

    fun tolerance(transparency: Int, colorDifference: Int): Int = when {
        sampling == RegionSampling.DRAWN -> 254
        sampling.byTransparency -> transparency
        else -> colorDifference
    }

    /** Page pixels the area runs under the lines round it. */
    val underLinePixels: Float get() = when (sampling) {
        RegionSampling.ENCLOSED_TRANSPARENT -> ENCLOSED_UNDER_LINE_PIXELS
        RegionSampling.SOFT_TRANSPARENT -> SOFT_UNDER_LINE_PIXELS
        else -> 0f
    }

    /** Page pixels the area runs into the partly covered tips between lines. */
    val tipPixels: Float get() = if (extras.fewerMisses && (sampling == RegionSampling.ENCLOSED_TRANSPARENT || sampling == RegionSampling.COLOR_RANGE)) TIP_PIXELS else 0f

    companion object {
        /** The enclosed transparent area runs this many page pixels under the lines around it. */
        const val ENCLOSED_UNDER_LINE_PIXELS = 4f
        const val SOFT_UNDER_LINE_PIXELS = 12f
        const val TIP_PIXELS = 24f
    }
}

/** Auto select's flood with the Close gap length, Fill narrow areas, Area scaling and Anti-aliasing. */
internal object AutoSelectFlood {
    /** [pageScale]: sample pixels per page pixel. The smart border keeps its own reading of edges. */
    fun fill(page: android.graphics.Bitmap, x: Int, y: Int, tolerance: Int, smartBorder: Boolean, gapLevel: Int, pageScale: Float,
             extras: AutoSelectExtras = ActiveCanvasPreferences.value.autoSelect,
             /** Transparent for the enclosed transparent area; null takes the touched colour. */
             targetColor: Int? = null, underLinePixels: Int = 0, tipPixels: Int = 0): app.inkloom.document.FloodFill.Result =
        if (smartBorder) app.inkloom.document.FloodFill.fill(page, x, y, tolerance)
        else app.inkloom.document.FloodFill.fill(page, x, y, tolerance,
            closeGapPixels = app.inkloom.document.FloodFill.samplePixels(extras.closeGap(gapLevel), pageScale),
            areaScalingPixels = app.inkloom.document.FloodFill.samplePixels(extras.areaScalingPixels, pageScale),
            targetColor = targetColor,
            expansionShape = extras.scalingMode, antiAlias = extras.antiAlias, narrowAreas = extras.narrowAreas, underLinePixels = underLinePixels, tipPixels = tipPixels)
}

/** Shrink selection's Area scaling, sample pixels for [pageScale] sample pixels per page pixel. */
internal fun shrinkSelectionGrow(pageScale: Float): Int =
    kotlin.math.round(ActiveCanvasPreferences.value.autoSelect.shrinkAreaScalingPixels * pageScale).toInt()
