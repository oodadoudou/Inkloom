package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.PixelSurfaceResampling
import kotlin.math.max
import kotlin.math.roundToInt

/** CSP's Smart Smoothing intensity: aimed at images enlarged 2×, 3× or 4×. */
enum class SmoothingIntensity(val factor: Int) { WEAK(2), MEDIUM(3), STRONG(4) }

/**
 * CSP's Edit > Smart Smoothing, on the device: the layer is brought down to the size it was before it was
 * enlarged ([SmoothingIntensity]) and enlarged again by the super resolution model, which draws smooth
 * edges where the enlargement left jaggies and blur. Remove noise takes a 3×3 median first.
 */
object SmartSmoothing {
    fun apply(source: PixelTileSurfaceSnapshot, intensity: SmoothingIntensity, removeNoise: Boolean,
              enlarger: RasterEnlarger?, cancelled: () -> Boolean = { false }): PixelTileSurface {
        val w = source.logicalWidth; val h = source.logicalHeight
        val start = if (removeNoise) median(source) else source
        val f = intensity.factor
        val sw = max(1, w / f); val sh = max(1, h / f)
        val small = PixelSurfaceResampling.resample(start, sw, sh, sw / w.toFloat(), sh / h.toFloat()).snapshot()
        if (cancelled()) throw java.util.concurrent.CancellationException("Smart smoothing cancelled")
        return enlarger?.enlarge(small, w, h, cancelled) ?: PixelSurfaceResampling.resample(small, w, h, w / sw.toFloat(), h / sh.toFloat())
    }

    /** A 3×3 median per channel of the premultiplied pixels. */
    fun median(source: PixelTileSurfaceSnapshot): PixelTileSurfaceSnapshot {
        val w = source.logicalWidth; val h = source.logicalHeight
        val pixels = source.copyPremultipliedPixels(PixelRect(0, 0, w, h))
        val out = IntArray(pixels.size)
        val window = IntArray(9)
        for (y in 0 until h) for (x in 0 until w) {
            var value = 0
            for (shift in intArrayOf(24, 16, 8, 0)) {
                var n = 0
                for (dy in -1..1) for (dx in -1..1) window[n++] = pixels[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)] ushr shift and 255
                window.sort()
                value = value or (window[4] shl shift)
            }
            out[y * w + x] = value
        }
        return PixelTileSurface(w, h, source.tileSize).also { s ->
            s.beginWrite("remove noise").run { replacePremultipliedPixels(PixelRect(0, 0, w, h), out); commit().close() }
        }.snapshot()
    }
}

/**
 * CSP's Edit > Remove tones, without its server: halftone dots are told from line art by their size (small
 * marks in large numbers) and either deleted or turned into the grey they stood for. [selection] (0 to 1 per
 * pixel) limits the change, as CSP's does; null changes the whole layer. Pixels are premultiplied ARGB.
 */
object RemoveTones {
    fun apply(pixels: IntArray, width: Int, height: Int, grayscale: Boolean, selection: ((Int, Int) -> Float)? = null): IntArray {
        val n = width * height
        val ink = FloatArray(n) { i -> val p = pixels[i]; val a = (p ushr 24) / 255f; if (a <= 0f) 0f else a * (1f - luma(p) / a) }
        val dots = dotMask(ink, width, height) ?: return pixels
        val opaque = pixels.count { it ushr 24 == 255 } > n * .9f
        val out = pixels.copyOf()
        val radius = (dotSize * 1.5f).roundToInt().coerceAtLeast(2)
        val density = if (grayscale) boxBlur(FloatArray(n) { if (dots[it]) ink[it] else 0f }, width, height, radius) else null
        val area = if (grayscale) boxBlur(FloatArray(n) { if (dots[it]) 1f else 0f }, width, height, radius) else null
        for (i in 0 until n) {
            val inTone = dots[i] || (area != null && area[i] > .02f && ink[i] <= .5f)
            if (!inTone) continue
            val replaced = when {
                density == null -> if (opaque) WHITE else 0
                opaque -> gray(1f - density[i].coerceIn(0f, 1f))
                else -> ((density[i].coerceIn(0f, 1f) * 255).roundToInt() shl 24)
            }
            val s = selection?.invoke(i % width, i / width)?.coerceIn(0f, 1f) ?: 1f
            out[i] = if (s >= 1f) replaced else mix(pixels[i], replaced, s)
        }
        return out
    }

    /** The typical dot size of the last [dotMask] call, in pixels. */
    private var dotSize = 3f

    /** Pixels of marks small enough to be tone dots; null when the layer has too few to be a tone. */
    internal fun dotMask(ink: FloatArray, width: Int, height: Int): BooleanArray? {
        val n = width * height
        val label = IntArray(n) { -1 }
        val queue = IntArray(n)
        val sizes = mutableListOf<Int>()
        val members = mutableListOf<IntArray>()
        for (start in 0 until n) {
            if (ink[start] <= .5f || label[start] >= 0) continue
            var head = 0; var tail = 0
            queue[tail++] = start; label[start] = sizes.size
            var minX = start % width; var maxX = minX; var minY = start / width; var maxY = minY
            while (head < tail) {
                val i = queue[head++]; val x = i % width; val y = i / width
                minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val j = ny * width + nx
                    if (label[j] < 0 && ink[j] > .5f) { label[j] = sizes.size; queue[tail++] = j }
                }
            }
            sizes += maxOf(maxX - minX, maxY - minY) + 1
            members += queue.copyOf(tail)
        }
        val small = sizes.filter { it <= MAX_DOT }.sorted()
        if (small.size < MIN_DOTS) return null
        dotSize = small[small.size / 2].toFloat()
        val limit = (dotSize * 2f).coerceIn(2f, MAX_DOT.toFloat())
        val mask = BooleanArray(n)
        sizes.forEachIndexed { c, size -> if (size <= limit) members[c].forEach { mask[it] = true } }
        // The soft rim of each dot belongs to it too.
        val grown = mask.copyOf()
        for (i in 0 until n) if (!mask[i] && ink[i] > .05f) {
            val x = i % width; val y = i / width
            if ((x > 0 && mask[i - 1]) || (x < width - 1 && mask[i + 1]) || (y > 0 && mask[i - width]) || (y < height - 1 && mask[i + width])) grown[i] = true
        }
        return grown
    }

    private const val MAX_DOT = 16
    private const val MIN_DOTS = 24
    private const val WHITE = -1

    private fun luma(p: Int): Float = ((p ushr 16 and 255) * .299f + (p ushr 8 and 255) * .587f + (p and 255) * .114f) / 255f
    private fun gray(v: Float): Int { val g = (v * 255).roundToInt().coerceIn(0, 255); return (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = ((a ushr shift and 255) * (1 - t) + (b ushr shift and 255) * t).roundToInt().coerceIn(0, 255)
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun boxBlur(values: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val a = values.copyOf(); val b = FloatArray(values.size)
        for (y in 0 until h) { var s = 0f; for (x in -r..r) s += a[y * w + x.coerceIn(0, w - 1)]
            for (x in 0 until w) { b[y * w + x] = s / (2 * r + 1); s += a[y * w + (x + r + 1).coerceIn(0, w - 1)] - a[y * w + (x - r).coerceIn(0, w - 1)] } }
        for (x in 0 until w) { var s = 0f; for (y in -r..r) s += b[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) { a[y * w + x] = s / (2 * r + 1); s += b[(y + r + 1).coerceIn(0, h - 1) * w + x] - b[(y - r).coerceIn(0, h - 1) * w + x] } }
        return a
    }
}
