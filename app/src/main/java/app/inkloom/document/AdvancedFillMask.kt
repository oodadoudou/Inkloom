package app.inkloom.document

import app.inkloom.engine.v5.fill.EncloseFill
import app.inkloom.settings.FillExpansionShape

/** CSP's Target color in Edit > Advanced fill. */
@kotlinx.serialization.Serializable
enum class AdvancedFillTarget(val closedArea: Boolean, val open: Boolean) {
    ALL(true, true),
    TRANSPARENT(true, true),
    OTHER_THAN_TRANSPARENT(false, true),
    SURROUNDED_BY_TRANSPARENT(true, false),
    BLACK(true, true),
    OTHER_THAN_BLACK(false, true),
    SURROUNDED_BY_BLACK(true, false),
    WHITE_AND_TRANSPARENT(true, true),
    OTHER_THAN_WHITE_AND_TRANSPARENT(false, true),
    SURROUNDED_BY_WHITE_AND_TRANSPARENT(true, false);

    companion object {
        /** The targets CSP offers with Fill closed area on or off. */
        fun offered(closedArea: Boolean): List<AdvancedFillTarget> = entries.filter { if (closedArea) it.closedArea else it.open }
    }
}

/**
 * The area Edit > Advanced fill paints, as CSP works it out: the selection (or, with Fill closed area,
 * the areas closed off inside it), narrowed to the target colour, grown or shrunk by area scaling, with
 * the anti-aliased edge of neighbouring lines filled in part. Pure pixel code over a crop of the page.
 */
object AdvancedFillMask {
    data class Options(
        val target: AdvancedFillTarget = AdvancedFillTarget.ALL,
        /** CSP's Tolerance, 0..1. */
        val tolerance: Float = 0f,
        val closedArea: Boolean = false,
        val closeGapPixels: Int = 0,
        /** Positive grows the fill, negative shrinks it. */
        val areaScalingPixels: Int = 0,
        val scalingMode: FillExpansionShape = FillExpansionShape.ROUND,
        val antiAlias: Boolean = true,
        /** Refer to image border: the crop edges that are the canvas edges count as lines. */
        val imageBorder: Edges = Edges.NONE,
        /** Lines are read as darkness (a scan on paper) rather than alpha. */
        val inkLines: Boolean = false,
        val underLinePixels: Int = 2,
    )

    data class Edges(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
        companion object { val NONE = Edges(false, false, false, false) }
    }

    /**
     * [reference]: unpremultiplied ARGB of the referred layers over the crop; [selection]: coverage
     * 0..255 of the selection. Returns the fill's coverage, 0..255, the same size.
     */
    fun compute(reference: IntArray, width: Int, height: Int, selection: ByteArray, options: Options): ByteArray {
        require(width > 0 && height > 0 && reference.size == width * height && selection.size == reference.size)
        val tolerance = (options.tolerance.coerceIn(0f, 1f) * 255f).toInt()
        val target = options.target.takeIf { if (options.closedArea) it.closedArea else it.open } ?: AdvancedFillTarget.ALL
        val inside = BooleanArray(selection.size) { (selection[it].toInt() and 255) >= 128 }
        val filled: BooleanArray = if (!options.closedArea) {
            BooleanArray(inside.size) { i -> inside[i] && when (target) {
                AdvancedFillTarget.ALL -> true
                AdvancedFillTarget.TRANSPARENT -> transparent(reference[i], tolerance)
                AdvancedFillTarget.OTHER_THAN_TRANSPARENT -> !transparent(reference[i], tolerance)
                AdvancedFillTarget.BLACK -> black(reference[i], tolerance)
                AdvancedFillTarget.OTHER_THAN_BLACK -> !black(reference[i], tolerance)
                AdvancedFillTarget.WHITE_AND_TRANSPARENT -> whiteOrTransparent(reference[i], tolerance)
                AdvancedFillTarget.OTHER_THAN_WHITE_AND_TRANSPARENT -> !whiteOrTransparent(reference[i], tolerance)
                else -> true
            } }
        } else {
            // "Surrounded by" targets: the pixels of that kind are the lines; otherwise the drawing's own lines.
            val lineKind: ((Int) -> Boolean)? = when (target) {
                AdvancedFillTarget.SURROUNDED_BY_TRANSPARENT -> { c -> transparent(c, tolerance) }
                AdvancedFillTarget.SURROUNDED_BY_BLACK -> { c -> black(c, tolerance) }
                AdvancedFillTarget.SURROUNDED_BY_WHITE_AND_TRANSPARENT -> { c -> whiteOrTransparent(c, tolerance) }
                else -> null
            }
            val lines = if (lineKind == null) reference else IntArray(reference.size) { if (lineKind(reference[it])) OPAQUE_BLACK else 0 }
            // One pixel round the crop: a line where the image border counts as one, else open, so an
            // area that runs off that edge is not closed.
            val pw = width + 2
            val paddedLines = IntArray(pw * (height + 2))
            val paddedInside = ByteArray(paddedLines.size)
            for (y in 0 until height) {
                System.arraycopy(lines, y * width, paddedLines, (y + 1) * pw + 1, width)
                System.arraycopy(selection, y * width, paddedInside, (y + 1) * pw + 1, width)
            }
            border(paddedLines, pw, height + 2, options.imageBorder)
            val padded = EncloseFill.compute(paddedLines, pw, height + 2, paddedInside, EncloseFill.Options(
                lineRule = if (options.inkLines && lineKind == null) EncloseFill.LineRule.INK else EncloseFill.LineRule.ALPHA,
                closeGapPixels = options.closeGapPixels.coerceIn(0, EncloseFill.MAX_PIXELS),
                underLinePixels = if (lineKind == null) options.underLinePixels.coerceIn(0, EncloseFill.MAX_PIXELS) else 0))
            val enclosed = ByteArray(width * height) { padded[(it / width + 1) * pw + it % width + 1] }
            BooleanArray(enclosed.size) { i -> (enclosed[i].toInt() and 255) >= 128 && when (target) {
                AdvancedFillTarget.TRANSPARENT -> transparent(reference[i], tolerance)
                AdvancedFillTarget.BLACK -> black(reference[i], tolerance)
                AdvancedFillTarget.WHITE_AND_TRANSPARENT -> whiteOrTransparent(reference[i], tolerance)
                else -> true
            } }
        }
        val scaled = scale(filled, width, height, options.areaScalingPixels, options.scalingMode, reference)
        val out = ByteArray(scaled.size) { if (scaled[it]) 255.toByte() else 0 }
        if (options.antiAlias) antiAliasedEdge(out, scaled, reference, width, height)
        return out
    }

    private const val OPAQUE_BLACK = 0xFF000000.toInt()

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

    private fun border(lines: IntArray, width: Int, height: Int, edges: Edges) {
        if (edges.top) for (x in 0 until width) lines[x] = OPAQUE_BLACK
        if (edges.bottom) for (x in 0 until width) lines[(height - 1) * width + x] = OPAQUE_BLACK
        if (edges.left) for (y in 0 until height) lines[y * width] = OPAQUE_BLACK
        if (edges.right) for (y in 0 until height) lines[y * width + width - 1] = OPAQUE_BLACK
    }

    /**
     * Area scaling: grown or shrunk [pixels] with square (Rectangle) or disc (Round) corners; To darkest
     * pixel grows only up the lines' opacity, never past their most opaque pixel.
     */
    internal fun scale(mask: BooleanArray, width: Int, height: Int, pixels: Int, mode: FillExpansionShape, reference: IntArray): BooleanArray {
        if (pixels == 0) return mask
        val radius = kotlin.math.abs(pixels).coerceAtMost(64)
        if (pixels > 0 && mode == FillExpansionShape.DARKEST) return growToDarkest(mask, width, height, radius, reference)
        val grow = pixels > 0
        // Distance from the nearest pixel on the other side: chessboard for Rectangle, chamfer 3-4 (near Euclidean) for Round.
        val distance = distanceTo(BooleanArray(mask.size) { if (grow) mask[it] else !mask[it] }, width, height,
            if (mode == FillExpansionShape.RECTANGLE) 1 to 1 else 3 to 4)
        val limit = radius * (if (mode == FillExpansionShape.RECTANGLE) 1 else 3)
        return BooleanArray(mask.size) { if (grow) distance[it] <= limit else mask[it] && distance[it] > limit }
    }

    /** Two-pass chamfer distance from every pixel to the nearest [from] pixel; off the crop counts as not [from] for growing. */
    private fun distanceTo(from: BooleanArray, width: Int, height: Int, weights: Pair<Int, Int>): IntArray {
        val (straight, diagonal) = weights
        val far = Int.MAX_VALUE / 4
        val d = IntArray(from.size) { if (from[it]) 0 else far }
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            var v = d[i]
            if (x > 0) v = minOf(v, d[i - 1] + straight)
            if (y > 0) {
                v = minOf(v, d[i - width] + straight)
                if (x > 0) v = minOf(v, d[i - width - 1] + diagonal)
                if (x < width - 1) v = minOf(v, d[i - width + 1] + diagonal)
            }
            d[i] = v
        }
        for (y in height - 1 downTo 0) for (x in width - 1 downTo 0) {
            val i = y * width + x
            var v = d[i]
            if (x < width - 1) v = minOf(v, d[i + 1] + straight)
            if (y < height - 1) {
                v = minOf(v, d[i + width] + straight)
                if (x < width - 1) v = minOf(v, d[i + width + 1] + diagonal)
                if (x > 0) v = minOf(v, d[i + width - 1] + diagonal)
            }
            d[i] = v
        }
        return d
    }

    private fun growToDarkest(mask: BooleanArray, width: Int, height: Int, radius: Int, reference: IntArray): BooleanArray {
        var current = mask.copyOf()
        repeat(radius) {
            val next = current.copyOf()
            var changed = false
            for (y in 0 until height) for (x in 0 until width) {
                val i = y * width + x
                if (current[i]) continue
                val here = alpha(reference[i])
                // Steps out only onto a pixel at least as opaque as a filled neighbour: up the line's edge, not over its peak.
                val climbs = anyNeighbour(x, y, width, height) { n -> current[n] && here >= alpha(reference[n]) }
                if (climbs) { next[i] = true; changed = true }
            }
            current = next
            if (!changed) return current
        }
        return current
    }

    /** Anti-aliasing: an unfilled pixel beside the fill takes the part of it its line leaves uncovered. */
    private fun antiAliasedEdge(out: ByteArray, filled: BooleanArray, reference: IntArray, width: Int, height: Int) {
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (filled[i]) continue
            val a = alpha(reference[i])
            if (a == 0 || a == 255) continue
            if (anyNeighbour(x, y, width, height) { filled[it] }) out[i] = (255 - a).toByte()
        }
    }

    private inline fun anyNeighbour(x: Int, y: Int, width: Int, height: Int, test: (Int) -> Boolean): Boolean =
        (x > 0 && test(y * width + x - 1)) || (x < width - 1 && test(y * width + x + 1)) ||
            (y > 0 && test((y - 1) * width + x)) || (y < height - 1 && test((y + 1) * width + x))
}
