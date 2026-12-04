package app.inkloom.ui

import app.inkloom.document.AdvancedFillMask
import app.inkloom.document.AdvancedFillTarget
import app.inkloom.engine.v5.fill.EncloseFill

/**
 * Enclose and fill's coverage inside the drawn [enclosure], narrowed to CSP's Target color: all
 * closed areas, or only the transparent, black or white-and-transparent ones, or the areas those
 * colours surround (the same choice as Edit > Advanced fill with Fill closed area).
 */
internal object EncloseTargetFill {
    fun coverage(pixels: IntArray, width: Int, height: Int, enclosure: ByteArray, scanned: Boolean, closeGap: Int, underLine: Int,
                 tolerance: Float, target: AdvancedFillTarget = ActiveCanvasPreferences.value.fill.encloseTarget): ByteArray =
        if (target == AdvancedFillTarget.ALL || !target.closedArea) EncloseFill.compute(pixels, width, height, enclosure, EncloseFill.Options(
            lineRule = if (scanned) EncloseFill.LineRule.INK else EncloseFill.LineRule.ALPHA, closeGapPixels = closeGap, underLinePixels = underLine))
        else AdvancedFillMask.compute(pixels, width, height, enclosure, AdvancedFillMask.Options(target = target, tolerance = tolerance,
            closedArea = true, closeGapPixels = closeGap, antiAlias = false, inkLines = scanned, underLinePixels = underLine))
}
