package app.inkloom.engine.v5.selection

import app.inkloom.engine.v5.fill.EncloseFill

/**
 * CSP's Shrink selection: a loose lasso closes onto the drawn content inside it. The result is
 * the drawn pixels inside the lasso plus every region they close off there (the regions
 * Enclose and fill would fill), so empty space reaching the lasso's edge drops out.
 */
internal object ShrinkSelection {
    /**
     * [reference] holds unpremultiplied ARGB pixels read by [lineRule]; [enclosure] is the lasso,
     * inside where it is at least 128. It needs a margin of empty pixels outside the lasso. Returns
     * 255 where selected and 0 elsewhere.
     */
    fun compute(reference: IntArray, width: Int, height: Int, enclosure: ByteArray,
                lineRule: EncloseFill.LineRule = EncloseFill.LineRule.ALPHA, closeGapPixels: Int = 0): ByteArray {
        val enclosed = EncloseFill.compute(reference, width, height, enclosure,
            EncloseFill.Options(lineRule = lineRule, closeGapPixels = closeGapPixels, underLinePixels = 0))
        val floor = if (lineRule == EncloseFill.LineRule.INK) INK_FLOOR else 1
        return ByteArray(width * height) { at ->
            val inside = (enclosure[at].toInt() and 0xff) >= 128
            val drawn = inside && EncloseFill.lineStrength(reference[at], lineRule) >= floor
            if (enclosed[at].toInt() != 0 || drawn) 255.toByte() else 0
        }
    }

    /** Paper grain in a scan is not drawn content. */
    private const val INK_FLOOR = 24
}
