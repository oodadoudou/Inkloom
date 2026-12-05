package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * CSP Filter > Correct line > Remove dust. Ink specks, and with [RasterImageFilter.Effect.RemoveDust.holes]
 * paper holes in ink, whose bounds fit in a square of the dust size take the colour around them.
 * Paper is transparent or near-white, so a speck on a white scan turns white and one on a
 * transparent layer turns transparent.
 *
 * Each tile labels the connected areas of a region one dust size wider on every side. An area
 * that reaches the region's edge is bigger than dust, so every tile judges an area the same way
 * and tile edges never show.
 */
/**
 * CSP's Remove dust modes: specks made transparent (Remove dust from transparency) or white (Remove
 * dust from white background); transparent gaps filled with the surrounding colour or the drawing colour.
 */
enum class DustMode { TRANSPARENCY, WHITE_BACKGROUND, SURROUNDING, FOREGROUND }

/**
 * Remove dust's Refer other layers: where the other layers have drawing, as a [width] × [height]
 * mask over a layer of [layerWidth] × [layerHeight] pixels (it may be smaller than the layer).
 */
class DustReference(val width: Int, val height: Int, val ink: BooleanArray, val layerWidth: Int, val layerHeight: Int) {
    init { require(ink.size == width * height && width > 0 && height > 0 && layerWidth > 0 && layerHeight > 0) }

    /** The mask over the layer pixels of a [w] × [h] region at ([left], [top]); outside the layer is empty. */
    fun region(left: Int, top: Int, w: Int, h: Int): BooleanArray = BooleanArray(w * h) { at ->
        val x = left + at % w; val y = top + at / w
        if (x !in 0 until layerWidth || y !in 0 until layerHeight) false
        else ink[(y.toLong() * height / layerHeight).toInt() * width + (x.toLong() * width / layerWidth).toInt()]
    }
}

internal object RasterDustFilter {
    fun apply(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect.RemoveDust, selection: MaskTileSurfaceSnapshot?,
              cancelled: () -> Boolean): PixelTileSurface {
        val reach = effect.size + 2
        val fill = when (effect.mode) {
            DustMode.TRANSPARENCY -> floatArrayOf(0f, 0f, 0f, 0f)
            DustMode.WHITE_BACKGROUND -> floatArrayOf(1f, 1f, 1f, 1f)
            DustMode.SURROUNDING -> null
            DustMode.FOREGROUND -> effect.colorArgb.let { c -> floatArrayOf((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f, 1f) }
        }
        val ink = effect.mode == DustMode.TRANSPARENCY || effect.mode == DustMode.WHITE_BACKGROUND
        return RasterEffectFilter.render(source, selection, RasterEffectFilter.haloKeys(source, 0), cancelled) { left, top, w, h, out ->
            val rw = w + reach * 2; val rh = h + reach * 2
            val rgba = RasterEffectFilter.region(source, left - reach, top - reach, rw, rh).rgba
            clean(rgba, rw, rh, effect.size, ink = ink, fill = fill, others = effect.reference?.region(left - reach, top - reach, rw, rh))
            for (y in 0 until h) rgba.copyInto(out, y * w * 4, ((y + reach) * rw + reach) * 4, ((y + reach) * rw + reach + w) * 4)
        }
    }

    /**
     * Replaces, in place, every small area of ink ([ink]) or of paper with the mean colour of the
     * pixels bordering it. Ink joins on 8 neighbours and paper on 4, so a diagonal line still
     * closes a hole. With [others] (Refer other layers), drawing there joins the ink (or is not paper)
     * when judging an area's size, but only this layer's own pixels change.
     */
    fun clean(rgba: FloatArray, width: Int, height: Int, size: Int, ink: Boolean, fill: FloatArray? = null, others: BooleanArray? = null) {
        search(rgba, width, height, size, ink, others) { members, found, wanted ->
            val own = ownOnly(rgba, members, found, ink, others)
            if (fill == null) fillWithSurroundings(rgba, width, height, members, own, wanted)
            else for (i in 0 until own) fill.copyInto(rgba, members[i] * 4)
        }
    }

    /** Moves the area's own pixels (not those only the other layers fill) to the front of [members]; returns how many. */
    private fun ownOnly(rgba: FloatArray, members: IntArray, found: Int, ink: Boolean, others: BooleanArray?): Int {
        if (others == null) return found
        var own = 0
        for (i in 0 until found) if (isPaper(rgba, members[i]) != ink) members[own++] = members[i]
        return own
    }

    /**
     * CSP's Select dust: the pixels of every small area of ink ([ink]; on transparency or white)
     * or of transparent gaps, as a mask, without changing anything.
     */
    fun dustMask(rgba: FloatArray, width: Int, height: Int, size: Int, ink: Boolean, others: BooleanArray? = null): BooleanArray {
        val mask = BooleanArray(width * height)
        search(rgba, width, height, size, ink, others) { members, found, _ ->
            for (i in 0 until ownOnly(rgba, members, found, ink, others)) mask[members[i]] = true
        }
        return mask
    }

    private inline fun search(rgba: FloatArray, width: Int, height: Int, size: Int, ink: Boolean, others: BooleanArray?,
        onArea: (IntArray, Int, BooleanArray) -> Unit) {
        val count = width * height
        val wanted = BooleanArray(count) { (isPaper(rgba, it) != ink).let { own -> if (others == null) own else if (ink) own || others[it] else own && !others[it] } }
        val seen = BooleanArray(count)
        val members = IntArray(count)
        for (start in 0 until count) {
            if (!wanted[start] || seen[start]) continue
            var found = 0; var head = 0
            members[found++] = start; seen[start] = true
            var minX = start % width; var maxX = minX; var minY = start / width; var maxY = minY
            var edge = false
            while (head < found) {
                val at = members[head++]
                val x = at % width; val y = at / width
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) edge = true
                minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    if ((dx == 0 && dy == 0) || (!ink && dx != 0 && dy != 0)) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val next = ny * width + nx
                    if (wanted[next] && !seen[next]) { seen[next] = true; members[found++] = next }
                }
            }
            if (edge || maxX - minX + 1 > size || maxY - minY + 1 > size) continue
            onArea(members, found, wanted)
        }
    }

    private fun fillWithSurroundings(rgba: FloatArray, width: Int, height: Int, members: IntArray, count: Int, wanted: BooleanArray) {
        // Premultiplied mean of the 4-neighbours outside the area, each counted once per contact.
        var r = 0f; var g = 0f; var b = 0f; var a = 0f; var n = 0
        for (i in 0 until count) {
            val at = members[i]; val x = at % width; val y = at / width
            for ((dx, dy) in NEIGHBOURS) {
                val nx = x + dx; val ny = y + dy
                if (nx !in 0 until width || ny !in 0 until height) continue
                val next = ny * width + nx
                if (wanted[next]) continue
                val alpha = rgba[next * 4 + 3]
                r += rgba[next * 4] * alpha; g += rgba[next * 4 + 1] * alpha; b += rgba[next * 4 + 2] * alpha; a += alpha; n++
            }
        }
        val alpha = if (n == 0) 0f else a / n
        for (i in 0 until count) {
            val o = members[i] * 4
            if (alpha <= 0f) { rgba[o] = 0f; rgba[o + 1] = 0f; rgba[o + 2] = 0f; rgba[o + 3] = 0f; continue }
            rgba[o] = r / a; rgba[o + 1] = g / a; rgba[o + 2] = b / a; rgba[o + 3] = alpha
        }
    }

    /** Transparent, or so light that it reads as white paper. */
    private fun isPaper(rgba: FloatArray, at: Int): Boolean {
        val o = at * 4
        return rgba[o + 3] < PAPER_ALPHA || minOf(rgba[o], rgba[o + 1], rgba[o + 2]) >= PAPER_WHITE
    }

    private val NEIGHBOURS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private const val PAPER_ALPHA = .03f
    private const val PAPER_WHITE = .9f
    const val MAX_SIZE = 50
}
