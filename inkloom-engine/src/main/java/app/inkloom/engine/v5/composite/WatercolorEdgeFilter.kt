package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.WatercolorEdge
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Watercolor edge on a stroke's own pixels. The edge mask is the stroke's alpha minus
 * its box-blurred alpha (radius = range), normalised so a hard boundary reads 1 and the interior
 * at range distance reads 0; blur softens that mask. Near the edge the stroke gains opacity and
 * darkens. Pixels the stroke does not cover stay untouched.
 *
 * One instance owns its scratch buffers and is reused across tiles; it is not thread-safe.
 */
class WatercolorEdgeFilter(val edge: WatercolorEdge) {
    private val radius = ceil(edge.rangePixels).toInt().coerceIn(1, MAX_RADIUS)
    private val blurRadius = edge.blurPixels.roundToInt().coerceIn(0, MAX_RADIUS)

    /** Pixels outside a region that can change its result. */
    val halo: Int = radius + blurRadius
    private var gather = IntArray(0)
    private var alpha = IntArray(0)
    private var blurred = IntArray(0)
    private var mask = IntArray(0)
    private var rowSums = IntArray(0)

    /** Writes the edged stroke for [region] of [delta] into [output], row-major with [region] width. */
    fun render(delta: PixelTileSurfaceSnapshot, region: PixelRect, output: IntArray) {
        require(!region.isEmpty && output.size >= region.width * region.height)
        val expanded = PixelRect(region.left - halo, region.top - halo, region.right + halo, region.bottom + halo)
            .intersect(PixelRect(0, 0, delta.logicalWidth, delta.logicalHeight))
        val width = expanded.width
        val height = expanded.height
        ensureCapacity(width * height)
        delta.copyPremultipliedPixels(expanded, gather)
        for (index in 0 until width * height) alpha[index] = gather[index] ushr 24
        edgeMask(alpha, mask, width, height)
        for (y in region.top until region.bottom) {
            val row = (y - expanded.top) * width - expanded.left
            val outRow = (y - region.top) * region.width - region.left
            for (x in region.left until region.right) {
                output[outRow + x] = shade(gather[row + x], mask[row + x])
            }
        }
    }

    /** Edge strength 0..255 for each pixel of an alpha plane, using the instance's radii. */
    internal fun edgeMask(alphaPlane: IntArray, output: IntArray, width: Int, height: Int) {
        ensureCapacity(width * height)
        boxBlur(alphaPlane, blurred, width, height, radius)
        for (index in 0 until width * height) {
            val a = alphaPlane[index]
            output[index] = if (a == 0) 0 else (2 * (a - blurred[index]) * 255 / a).coerceIn(0, 255)
        }
        if (blurRadius > 0) {
            boxBlur(output, blurred, width, height, blurRadius)
            for (index in 0 until width * height) output[index] = if (alphaPlane[index] == 0) 0 else blurred[index]
        }
    }

    /** The stroke pixel with an edge of strength [strength] (0..255) applied. */
    internal fun shade(pixel: Int, strength: Int): Int {
        val a = pixel ushr 24
        if (a == 0 || strength == 0) return pixel
        val e = strength / 255f
        val newAlpha = (a + (255 - a) * edge.opacity * e).roundToInt().coerceIn(a, 255)
        val darken = edge.darkness * e
        fun channel(shift: Int): Int {
            val straight = (pixel ushr shift and 0xff) / a.toFloat()
            val shaded = if (edge.vivid) straight.pow(1f + VIVID_GAMMA * darken) else straight * (1f - darken)
            return (shaded * newAlpha + .5f).toInt().coerceIn(0, newAlpha)
        }
        return (newAlpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun ensureCapacity(size: Int) {
        if (gather.size >= size) return
        gather = IntArray(size)
        alpha = IntArray(size)
        blurred = IntArray(size)
        mask = IntArray(size)
        rowSums = IntArray(size)
    }

    /** Separable box blur with zero padding; [destination] may not alias [source]. */
    private fun boxBlur(source: IntArray, destination: IntArray, width: Int, height: Int, r: Int) {
        val window = 2 * r + 1
        for (y in 0 until height) {
            val row = y * width
            var sum = 0
            for (x in 0..minOf(r, width - 1)) sum += source[row + x]
            for (x in 0 until width) {
                rowSums[row + x] = sum
                val add = x + r + 1
                val remove = x - r
                if (add < width) sum += source[row + add]
                if (remove >= 0) sum -= source[row + remove]
            }
        }
        val area = window * window
        for (x in 0 until width) {
            var sum = 0
            for (y in 0..minOf(r, height - 1)) sum += rowSums[y * width + x]
            for (y in 0 until height) {
                destination[y * width + x] = sum / area
                val add = y + r + 1
                val remove = y - r
                if (add < height) sum += rowSums[add * width + x]
                if (remove >= 0) sum -= rowSums[remove * width + x]
            }
        }
    }

    companion object {
        private const val MAX_RADIUS = 256
        /** A vivid edge deepens its own colour: at full darkness the colour is laid 1 + this many times. */
        const val VIVID_GAMMA = 2f
    }
}
