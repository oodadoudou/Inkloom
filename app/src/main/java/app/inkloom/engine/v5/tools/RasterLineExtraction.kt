package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * CSP Extract lines and the lines of LT conversion. [edge] and [threshold] are 0..100 percent,
 * [width] is the line width in pixels, [noise] the largest speck removed (0 keeps every speck),
 * [blackFill] the brightness, in percent, below which areas are filled solid (0 is off).
 */
data class LineExtractionParameters(
    val edge: Float = 50f,
    val threshold: Float = 50f,
    val width: Float = 1f,
    val noise: Int = 2,
    val blackFill: Float = 0f,
    val colorArgb: Int = 0xFF000000.toInt(),
) {
    init {
        require(edge in 0f..100f && threshold in 0f..100f && blackFill in 0f..100f) { "Line settings must be between 0 and 100" }
        require(width in 1f..RasterLineExtraction.MAX_WIDTH) { "Line width must be between 1 and ${RasterLineExtraction.MAX_WIDTH.toInt()} pixels" }
        require(noise in 0..RasterLineExtraction.MAX_NOISE) { "Noise size must be between 0 and ${RasterLineExtraction.MAX_NOISE} pixels" }
    }
}

/**
 * Lines are where a pixel is darker than its 5 × 5 neighbourhood, so both the edges of dark
 * shapes and thin dark strokes become lines while flat areas, dark or light, stay empty. The
 * response is thresholded with a soft one-step ramp, thickened to the line width and cleaned of
 * specks. Each output tile reads a padded region, so tiles join without seams.
 */
internal object RasterLineExtraction {
    const val MAX_WIDTH = 10f
    const val MAX_NOISE = 20
    private const val MEAN_RADIUS = 2
    private const val RAMP = .08f

    /** How far one output pixel reads: the local mean, the thickening and the speck search. */
    fun halo(p: LineExtractionParameters): Int = MEAN_RADIUS + reach(p) + if (p.noise > 0) p.noise + 2 else 0

    private fun reach(p: LineExtractionParameters) = ceil((p.width - 1f) / 2f).toInt()

    fun apply(source: PixelTileSurfaceSnapshot, p: LineExtractionParameters, selection: MaskTileSurfaceSnapshot?,
              cancelled: () -> Boolean): PixelTileSurface {
        val halo = halo(p)
        val red = (p.colorArgb ushr 16 and 255) / 255f; val green = (p.colorArgb ushr 8 and 255) / 255f
        val blue = (p.colorArgb and 255) / 255f; val alpha = (p.colorArgb ushr 24 and 255) / 255f
        val keys = RasterEffectFilter.haloKeys(source, reach(p) + 1)
        return RasterEffectFilter.render(source, selection, keys, cancelled) { left, top, w, h, out ->
            val rw = w + halo * 2; val rh = h + halo * 2
            val region = RasterEffectFilter.region(source, left - halo, top - halo, rw, rh)
            val luminance = FloatArray(rw * rh) { region.luminance(left - halo + it % rw, top - halo + it / rw) }
            val coverage = coverage(luminance, rw, rh, p)
            for (y in 0 until h) for (x in 0 until w) {
                val o = (y * w + x) * 4
                out[o] = red; out[o + 1] = green; out[o + 2] = blue
                out[o + 3] = coverage[(y + halo) * rw + x + halo] * alpha
            }
        }
    }

    /** Line coverage 0..1 for each pixel of a [width] × [height] brightness image (0 black, 1 white). */
    fun coverage(luminance: FloatArray, width: Int, height: Int, p: LineExtractionParameters): FloatArray {
        require(luminance.size >= width * height)
        val mean = boxMean(luminance, width, height, MEAN_RADIUS)
        val gain = .5f + p.edge / 100f * 3f
        val cut = .02f + p.threshold / 100f * .96f
        val fill = p.blackFill / 100f
        var lines = FloatArray(width * height) { i ->
            if (fill > 0f && luminance[i] < fill) 1f
            else (((mean[i] - luminance[i]) * gain - cut) / RAMP + .5f).coerceIn(0f, 1f)
        }
        if (p.width > 1f) lines = thicken(lines, width, height, (p.width - 1f) / 2f)
        if (p.noise > 0) removeSpecks(lines, width, height, p.noise)
        return lines
    }

    /** Mean of the (2r+1)² neighbourhood with clamped edges, through a summed-area table. */
    fun boxMean(values: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
        val stride = width + 1
        val table = DoubleArray(stride * (height + 1))
        for (y in 0 until height) {
            var row = 0.0
            for (x in 0 until width) {
                row += values[y * width + x]
                table[(y + 1) * stride + x + 1] = table[y * stride + x + 1] + row
            }
        }
        return FloatArray(width * height) { i ->
            val x = i % width; val y = i / width
            val x0 = maxOf(0, x - radius); val x1 = minOf(width, x + radius + 1)
            val y0 = maxOf(0, y - radius); val y1 = minOf(height, y + radius + 1)
            val sum = table[y1 * stride + x1] - table[y0 * stride + x1] - table[y1 * stride + x0] + table[y0 * stride + x0]
            (sum / ((x1 - x0) * (y1 - y0))).toFloat()
        }
    }

    /** Grows every line by [radius] pixels with a round, anti-aliased brush. */
    fun thicken(lines: FloatArray, width: Int, height: Int, radius: Float): FloatArray {
        val reach = ceil(radius).toInt()
        val offsets = buildList {
            for (dy in -reach..reach) for (dx in -reach..reach) {
                val weight = (radius + 1f - sqrt((dx * dx + dy * dy).toFloat())).coerceIn(0f, 1f)
                if (weight > 0f) add(Triple(dx, dy, weight))
            }
        }
        return FloatArray(width * height) { i ->
            val x = i % width; val y = i / width
            var best = 0f
            for ((dx, dy, weight) in offsets) {
                val nx = x + dx; val ny = y + dy
                if (nx !in 0 until width || ny !in 0 until height) continue
                best = maxOf(best, lines[ny * width + nx] * weight)
                if (best >= 1f) break
            }
            best
        }
    }

    /**
     * Clears, in place, every 8-connected group of line pixels whose bounds fit in [size] × [size]
     * and that does not reach the image edge (where it may continue beyond the region).
     */
    fun removeSpecks(lines: FloatArray, width: Int, height: Int, size: Int) {
        val count = width * height
        val seen = BooleanArray(count)
        val members = IntArray(count)
        for (start in 0 until count) {
            if (seen[start] || lines[start] < .5f) continue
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
                    val nx = x + dx; val ny = y + dy
                    if ((dx == 0 && dy == 0) || nx !in 0 until width || ny !in 0 until height) continue
                    val next = ny * width + nx
                    if (!seen[next] && lines[next] >= .5f) { seen[next] = true; members[found++] = next }
                }
            }
            if (edge || maxX - minX + 1 > size || maxY - minY + 1 > size) continue
            for (i in 0 until found) {
                val at = members[i]; lines[at] = 0f
                // The faint rim around the speck goes with it.
                val x = at % width; val y = at / width
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until width && ny in 0 until height && lines[ny * width + nx] < .5f) lines[ny * width + nx] = 0f
                }
            }
        }
    }
}
