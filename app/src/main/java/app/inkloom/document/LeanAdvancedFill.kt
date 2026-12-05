package app.inkloom.document

import app.inkloom.engine.v5.fill.BitPlane
import app.inkloom.engine.v5.fill.EncloseFill
import app.inkloom.engine.v5.fill.LeanEncloseFill
import app.inkloom.settings.FillExpansionShape

/**
 * [AdvancedFillMask] and Enclose and fill's target choice on bit planes, with the same result pixel
 * for pixel. The reference is read in bands and kept as a few bits a pixel (plus one byte while area
 * scaling runs), so Select All and Advanced fill on an A4 page at 600 dpi fits the working budget.
 */
object LeanAdvancedFill {
    const val BAND_ROWS = 256

    /** Rows [top] until [top] + [count] of the reference, unpremultiplied ARGB, [into] row-major. */
    fun interface Rows { fun read(top: Int, count: Int, into: IntArray) }

    /** Rows of the selection or enclosure, coverage 0..255. */
    fun interface Coverage { fun read(top: Int, count: Int, into: ByteArray) }

    /** Rows of the result, coverage 0..255. */
    fun interface Sink { fun write(top: Int, count: Int, coverage: ByteArray) }

    /** Working memory for a [width] × [height] fill: the planes, a byte while scaling, and the bands. */
    fun workingBytes(width: Int, height: Int): Long =
        10L * BitPlane.bytes(width + 2, height + 2) + width.toLong() * height + width.toLong() * BAND_ROWS * 6

    /** [AdvancedFillMask.compute] over a [width] × [height] crop. */
    fun compute(width: Int, height: Int, reference: Rows, selection: Coverage, options: AdvancedFillMask.Options, sink: Sink) {
        require(width > 0 && height > 0)
        val tolerance = (options.tolerance.coerceIn(0f, 1f) * 255f).toInt()
        val target = options.target.takeIf { if (options.closedArea) it.closedArea else it.open } ?: AdvancedFillTarget.ALL
        val darkest = options.areaScalingPixels > 0 && options.scalingMode == FillExpansionShape.DARKEST
        val alpha = if (darkest) ByteArray(width * height) else null
        val filled = if (!options.closedArea) openFill(width, height, reference, selection, target, tolerance, alpha)
            else closedFill(width, height, reference, selection, options, target, tolerance, alpha)
        val scaled = scale(filled, options.areaScalingPixels, options.scalingMode, alpha)
        write(width, height, scaled, options.antiAlias, alpha, reference, sink)
    }

    /** Enclose and fill's coverage inside [enclosure], as [app.inkloom.ui] EncloseTargetFill works it out. */
    fun enclose(width: Int, height: Int, reference: Rows, enclosure: Coverage, scanned: Boolean, closeGap: Int, underLine: Int,
                tolerance: Float, target: AdvancedFillTarget, sink: Sink) {
        if (target != AdvancedFillTarget.ALL && target.closedArea) {
            compute(width, height, reference, enclosure, AdvancedFillMask.Options(target = target, tolerance = tolerance, closedArea = true,
                closeGapPixels = closeGap, antiAlias = false, inkLines = scanned, underLinePixels = underLine), sink)
            return
        }
        val rule = if (scanned) EncloseFill.LineRule.INK else EncloseFill.LineRule.ALPHA
        val floor = if (rule == EncloseFill.LineRule.INK) INK_FLOOR else 1
        val line = BitPlane(width, height); val inside = BitPlane(width, height)
        val under = if (underLine > 0) BitPlane(width, height) else null
        bands(width, height, reference, enclosure) { index, colour, coverage ->
            val strength = EncloseFill.lineStrength(colour, rule)
            if (strength >= LINE_ALPHA) line.set(index)
            if (coverage >= 128) {
                inside.set(index)
                if (strength >= floor) under?.set(index)
            }
        }
        val fill = LeanEncloseFill.compute(line, inside, under, closeGap, underLine)
        write(width, height, fill, antiAlias = false, alpha = null, reference, sink)
    }

    private fun openFill(width: Int, height: Int, reference: Rows, selection: Coverage, target: AdvancedFillTarget, tolerance: Int,
                         alpha: ByteArray?): BitPlane {
        val filled = BitPlane(width, height)
        bands(width, height, reference, selection) { index, colour, coverage ->
            alpha?.set(index, (colour ushr 24).toByte())
            if (coverage >= 128 && when (target) {
                    AdvancedFillTarget.TRANSPARENT -> transparent(colour, tolerance)
                    AdvancedFillTarget.OTHER_THAN_TRANSPARENT -> !transparent(colour, tolerance)
                    AdvancedFillTarget.BLACK -> black(colour, tolerance)
                    AdvancedFillTarget.OTHER_THAN_BLACK -> !black(colour, tolerance)
                    AdvancedFillTarget.WHITE_AND_TRANSPARENT -> whiteOrTransparent(colour, tolerance)
                    AdvancedFillTarget.OTHER_THAN_WHITE_AND_TRANSPARENT -> !whiteOrTransparent(colour, tolerance)
                    else -> true
                }) filled.set(index)
        }
        return filled
    }

    /** Fill closed area: the crop padded by a pixel that is a line where the image border counts as one, else open. */
    private fun closedFill(width: Int, height: Int, reference: Rows, selection: Coverage, options: AdvancedFillMask.Options,
                           target: AdvancedFillTarget, tolerance: Int, alpha: ByteArray?): BitPlane {
        val lineKind: ((Int) -> Boolean)? = when (target) {
            AdvancedFillTarget.SURROUNDED_BY_TRANSPARENT -> { c -> transparent(c, tolerance) }
            AdvancedFillTarget.SURROUNDED_BY_BLACK -> { c -> black(c, tolerance) }
            AdvancedFillTarget.SURROUNDED_BY_WHITE_AND_TRANSPARENT -> { c -> whiteOrTransparent(c, tolerance) }
            else -> null
        }
        val rule = if (options.inkLines && lineKind == null) EncloseFill.LineRule.INK else EncloseFill.LineRule.ALPHA
        val floor = if (rule == EncloseFill.LineRule.INK) INK_FLOOR else 1
        val underLine = if (lineKind == null) options.underLinePixels.coerceIn(0, EncloseFill.MAX_PIXELS) else 0
        val pw = width + 2; val ph = height + 2
        val line = BitPlane(pw, ph); val inside = BitPlane(pw, ph)
        val under = if (underLine > 0) BitPlane(pw, ph) else null
        val targetKind: ((Int) -> Boolean)? = when (target) {
            AdvancedFillTarget.TRANSPARENT -> { c -> transparent(c, tolerance) }
            AdvancedFillTarget.BLACK -> { c -> black(c, tolerance) }
            AdvancedFillTarget.WHITE_AND_TRANSPARENT -> { c -> whiteOrTransparent(c, tolerance) }
            else -> null
        }
        val targetOk = targetKind?.let { BitPlane(width, height) }
        bands(width, height, reference, selection) { index, colour, coverage ->
            alpha?.set(index, (colour ushr 24).toByte())
            val padded = (index / width + 1) * pw + index % width + 1
            val strength = if (lineKind != null) (if (lineKind(colour)) 255 else 0) else EncloseFill.lineStrength(colour, rule)
            if (strength >= LINE_ALPHA) line.set(padded)
            if (coverage >= 128) {
                inside.set(padded)
                if (strength >= floor) under?.set(padded)
            }
            if (targetKind != null && targetKind(colour)) targetOk?.set(index)
        }
        val edges = options.imageBorder
        if (edges.top) for (x in 0 until pw) line.set(x)
        if (edges.bottom) for (x in 0 until pw) line.set((ph - 1) * pw + x)
        if (edges.left) for (y in 0 until ph) line.set(y * pw)
        if (edges.right) for (y in 0 until ph) line.set(y * pw + pw - 1)
        val enclosed = LeanEncloseFill.compute(line, inside, under, options.closeGapPixels, underLine)
        val filled = BitPlane(width, height)
        for (index in 0 until width * height) {
            if (enclosed[(index / width + 1) * pw + index % width + 1] && (targetOk?.get(index) != false)) filled.set(index)
        }
        return filled
    }

    /** Reads the crop band by band, calling [each] with each pixel's index, colour and coverage. */
    private inline fun bands(width: Int, height: Int, reference: Rows, coverage: Coverage, each: (Int, Int, Int) -> Unit) {
        val rows = minOf(BAND_ROWS, height)
        val colours = IntArray(width * rows); val covered = ByteArray(width * rows)
        var top = 0
        while (top < height) {
            val count = minOf(rows, height - top)
            reference.read(top, count, colours)
            coverage.read(top, count, covered)
            val start = top * width
            for (at in 0 until count * width) each(start + at, colours[at], covered[at].toInt() and 255)
            top += count
        }
    }

    /** Area scaling, as [AdvancedFillMask.scale]; the chamfer distance kept in a byte, enough for its 64 px reach. */
    private fun scale(mask: BitPlane, pixels: Int, mode: FillExpansionShape, alpha: ByteArray?): BitPlane {
        if (pixels == 0) return mask
        val width = mask.width; val height = mask.height
        val radius = kotlin.math.abs(pixels).coerceAtMost(64)
        if (pixels > 0 && mode == FillExpansionShape.DARKEST) return growToDarkest(mask, radius, checkNotNull(alpha))
        val grow = pixels > 0
        val (straight, diagonal) = if (mode == FillExpansionShape.RECTANGLE) 1 to 1 else 3 to 4
        val distance = ByteArray(width * height) { if (mask[it] == grow) 0 else FAR.toByte() }
        fun d(i: Int) = distance[i].toInt() and 255
        fun set(i: Int, v: Int) { distance[i] = minOf(v, FAR).toByte() }
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            var v = d(i)
            if (x > 0) v = minOf(v, d(i - 1) + straight)
            if (y > 0) {
                v = minOf(v, d(i - width) + straight)
                if (x > 0) v = minOf(v, d(i - width - 1) + diagonal)
                if (x < width - 1) v = minOf(v, d(i - width + 1) + diagonal)
            }
            set(i, v)
        }
        for (y in height - 1 downTo 0) for (x in width - 1 downTo 0) {
            val i = y * width + x
            var v = d(i)
            if (x < width - 1) v = minOf(v, d(i + 1) + straight)
            if (y < height - 1) {
                v = minOf(v, d(i + width) + straight)
                if (x < width - 1) v = minOf(v, d(i + width + 1) + diagonal)
                if (x > 0) v = minOf(v, d(i + width - 1) + diagonal)
            }
            set(i, v)
        }
        val limit = radius * (if (mode == FillExpansionShape.RECTANGLE) 1 else 3)
        val result = BitPlane(width, height)
        for (i in 0 until width * height) if (if (grow) d(i) <= limit else mask[i] && d(i) > limit) result.set(i)
        return result
    }

    private fun growToDarkest(mask: BitPlane, radius: Int, alpha: ByteArray): BitPlane {
        val width = mask.width; val height = mask.height
        fun a(i: Int) = alpha[i].toInt() and 255
        var current = mask.copy()
        // Growth only reaches a pixel beside the fill, so each step looks one pixel past the last one's box.
        var left = width; var top = height; var right = -1; var bottom = -1
        for (i in 0 until width * height) if (current[i]) {
            val x = i % width; val y = i / width
            if (x < left) left = x; if (x > right) right = x; if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < 0) return current
        repeat(radius) {
            left = (left - 1).coerceAtLeast(0); top = (top - 1).coerceAtLeast(0)
            right = (right + 1).coerceAtMost(width - 1); bottom = (bottom + 1).coerceAtMost(height - 1)
            val next = current.copy()
            var changed = false
            for (y in top..bottom) for (x in left..right) {
                val i = y * width + x
                if (current[i]) continue
                val here = a(i)
                val climbs = (x > 0 && current[i - 1] && here >= a(i - 1)) || (x < width - 1 && current[i + 1] && here >= a(i + 1)) ||
                    (y > 0 && current[i - width] && here >= a(i - width)) || (y < height - 1 && current[i + width] && here >= a(i + width))
                if (climbs) { next.set(i); changed = true }
            }
            current = next
            if (!changed) return current
        }
        return current
    }

    /**
     * The result band by band: 255 where [filled]; with [antiAlias], an unfilled pixel beside the fill
     * takes the part of it its line leaves uncovered, its opacity from [alpha] or the reference read again.
     */
    private fun write(width: Int, height: Int, filled: BitPlane, antiAlias: Boolean, alpha: ByteArray?, reference: Rows, sink: Sink) {
        val rows = minOf(BAND_ROWS, height)
        val out = ByteArray(width * rows)
        val colours = if (antiAlias && alpha == null) IntArray(width * rows) else null
        var top = 0
        while (top < height) {
            val count = minOf(rows, height - top)
            colours?.let { reference.read(top, count, it) }
            for (at in 0 until count * width) {
                val i = top * width + at
                var value = 0
                if (filled[i]) value = 255
                else if (antiAlias) {
                    val a = if (colours != null) colours[at] ushr 24 else checkNotNull(alpha)[i].toInt() and 255
                    val x = i % width; val y = i / width
                    if (a != 0 && a != 255 && ((x > 0 && filled[i - 1]) || (x < width - 1 && filled[i + 1]) ||
                            (y > 0 && filled[i - width]) || (y < height - 1 && filled[i + width]))) value = 255 - a
                }
                out[at] = value.toByte()
            }
            sink.write(top, count, if (count == rows) out else out.copyOf(count * width))
            top += count
        }
    }

    private const val FAR = 255
    private const val LINE_ALPHA = 128
    private const val INK_FLOOR = 24

    private fun alpha(c: Int) = c ushr 24 and 255
    private fun transparent(c: Int, tolerance: Int) = alpha(c) <= tolerance
    private fun black(c: Int, tolerance: Int): Boolean {
        val brightest = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255)
        return alpha(c) >= 255 - tolerance && brightest <= tolerance
    }
    private fun whiteOrTransparent(c: Int, tolerance: Int): Boolean {
        if (transparent(c, tolerance)) return true
        val darkest = minOf(c shr 16 and 255, c shr 8 and 255, c and 255)
        return darkest >= 255 - tolerance
    }
}
