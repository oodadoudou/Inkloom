package app.inkloom.document

import kotlin.math.max
import kotlin.math.min

/**
 * CSP's Convert layer > Vector: centre-line tracing of raster line art into vector lines.
 *
 * Ink is the opaque pixels of a transparent layer, or the dark pixels of an opaque (scanned)
 * one. The ink is thinned to a one-pixel skeleton, walked into lines split at junctions, short
 * spurs are pruned, and each line is smoothed and simplified. A line's width follows the ink's
 * thickness, measured by a distance transform; its colour is the average ink colour under it.
 */
object RasterCenterlineTrace {
    data class Settings(
        /** Lowest alpha (0–255) counted as ink on a transparent layer. */
        val alphaThreshold: Int = 96,
        /** Highest luminance (0–1) counted as ink on an opaque layer. */
        val maximumLuminance: Float = .55f,
        /** Simplification tolerance in pixels. */
        val simplifyTolerance: Float = .8f,
        /** Lines shorter than this many pixels are dropped as specks. */
        val minimumLength: Float = 2f,
    )

    /** Traces [argb] (unpremultiplied, row-major, the frame's size) into vector lines. */
    fun trace(argb: IntArray, frame: VectorFrame, settings: Settings = Settings(), cancelled: () -> Boolean = { false }): VectorLayerContent {
        val width = frame.width; val height = frame.height
        require(argb.size == width * height) { "Pixels do not match the frame" }
        val ink = inkMask(argb, settings)
        if (ink.none { it }) return VectorLayerContent()
        val distance = distances(ink, width, height)
        val skeleton = InkSkeleton.thin(ink, width, height, cancelled)
        if (cancelled()) return VectorLayerContent()
        val paths = InkSkeleton.pruned(InkSkeleton.walk(skeleton, width, height), width) { path ->
            max(3f, 1.5f * max(distance[path.first()], distance[path.last()]))
        }
        return VectorLayerContent(paths.mapNotNull { path ->
            if (cancelled()) return VectorLayerContent()
            stroke(path, argb, distance, frame, settings)
        })
    }

    /** Ink pixels: opaque ones on a mostly transparent layer, dark ones on a mostly opaque layer. */
    internal fun inkMask(argb: IntArray, settings: Settings): BooleanArray {
        val opaque = argb.count { it ushr 24 >= 250 }
        val paper = opaque * 2 > argb.size
        return BooleanArray(argb.size) { i ->
            val pixel = argb[i]
            val alpha = pixel ushr 24
            if (alpha < settings.alphaThreshold) false
            else !paper || luminance(pixel) <= settings.maximumLuminance
        }
    }

    private fun luminance(pixel: Int) = (.2126f * (pixel shr 16 and 255) + .7152f * (pixel shr 8 and 255) + .0722f * (pixel and 255)) / 255f

    /** Chamfer (3-4) distance in pixels from each ink pixel to the nearest non-ink pixel; 0 off the ink. */
    internal fun distances(ink: BooleanArray, width: Int, height: Int): FloatArray {
        val far = Int.MAX_VALUE / 2
        val d = IntArray(ink.size) { if (ink[it]) far else 0 }
        fun get(x: Int, y: Int) = if (x in 0 until width && y in 0 until height) d[y * width + x] else 0
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (d[i] == 0) continue
            d[i] = minOf(d[i], get(x - 1, y) + 3, get(x, y - 1) + 3, min(get(x - 1, y - 1), get(x + 1, y - 1)) + 4)
        }
        for (y in height - 1 downTo 0) for (x in width - 1 downTo 0) {
            val i = y * width + x
            if (d[i] == 0) continue
            d[i] = minOf(d[i], get(x + 1, y) + 3, get(x, y + 1) + 3, min(get(x + 1, y + 1), get(x - 1, y + 1)) + 4)
        }
        return FloatArray(d.size) { d[it] / 3f }
    }

    private fun stroke(path: IntArray, argb: IntArray, distance: FloatArray, frame: VectorFrame, settings: Settings): VectorStroke? {
        val width = frame.width
        val closed = path.size > 2 && path.first() == path.last()
        if (path.size == 1 && distance[path[0]] < MINIMUM_DOT_RADIUS) return null
        if (path.size > 1 && InkSkeleton.length(path, width) < settings.minimumLength) return null
        val xs = FloatArray(path.size) { path[it] % width + .5f }
        val ys = FloatArray(path.size) { path[it] / width + .5f }
        val ws = FloatArray(path.size) { max(1f, 2f * distance[path[it]] - 1f) }
        val sx = smoothed(xs, closed); val sy = smoothed(ys, closed); val sw = smoothed(ws, closed)
        val kept = simplified(sx, sy, settings.simplifyTolerance)
        val widest = kept.maxOf { sw[it] }
        val uniform = kept.all { sw[it] >= widest * .95f }
        val points = kept.flatMap { listOf(frame.pageX(sx[it]), frame.pageY(sy[it]), if (uniform) 1f else (sw[it] / widest).coerceIn(.02f, 1f)) }
        return VectorStroke(points = points, colorArgb = averageColor(path, argb), diameter = (widest / frame.pixelsPerUnit).coerceAtLeast(.01f),
            minimumPressureScale = if (uniform) 1f else 0f)
    }

    /** One pass of a [1, 2, 1] average over interior points, which takes the staircase out of pixel paths. */
    private fun smoothed(values: FloatArray, closed: Boolean): FloatArray {
        val n = values.size
        if (n < 3) return values
        return FloatArray(n) { i ->
            when {
                closed && (i == 0 || i == n - 1) -> (values[n - 2] + 2f * values[0] + values[1]) / 4f
                i == 0 || i == n - 1 -> values[i]
                else -> (values[i - 1] + 2f * values[i] + values[i + 1]) / 4f
            }
        }
    }

    /** Indices kept by Ramer–Douglas–Peucker at [tolerance] pixels; both ends always stay. */
    private fun simplified(xs: FloatArray, ys: FloatArray, tolerance: Float): List<Int> {
        val n = xs.size
        if (n < 3) return (0 until n).toList()
        val keep = BooleanArray(n); keep[0] = true; keep[n - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>().apply { add(0 to n - 1) }
        while (stack.isNotEmpty()) {
            val (first, last) = stack.removeLast()
            if (last - first < 2) continue
            var worst = -1f; var index = -1
            for (i in first + 1 until last) {
                val d = VectorEditMath.pointSegment(xs[i], ys[i], xs[first], ys[first], xs[last], ys[last])
                if (d > worst) { worst = d; index = i }
            }
            if (worst > tolerance) {
                keep[index] = true; stack.add(first to index); stack.add(index to last)
            }
        }
        return (0 until n).filter { keep[it] }
    }

    /** A lone skeleton pixel is kept as a dot only when the ink around it is at least this thick. */
    private const val MINIMUM_DOT_RADIUS = 1.5f

    private fun averageColor(path: IntArray, argb: IntArray): Int {
        var r = 0L; var g = 0L; var b = 0L
        path.forEach { i -> val p = argb[i]; r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255 }
        val n = path.size.coerceAtLeast(1)
        return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }
}
