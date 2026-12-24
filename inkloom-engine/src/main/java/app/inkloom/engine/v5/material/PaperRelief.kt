package app.inkloom.engine.v5.material

import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The fine height of watercolour paper, anchored to the page: three sizes of smooth noise in one
 * repeating tile, with mean 0 and spread 1. Pigment settles in its pits (negative heights).
 * [DocumentPaperGrain], the brushes' and the layer texture's tooth, stays as it is: its single
 * coarse size shows its grid once colour rather than coverage follows it.
 */
class PaperRelief(scalePercent: Float) {
    init { require(scalePercent.isFinite() && scalePercent > 0f) }
    private val perPixel = 100f / scalePercent

    fun heightAt(x: Float, y: Float): Float {
        val px = x * perPixel; val py = y * perPixel
        val ix = floor(px).toInt(); val iy = floor(py).toInt()
        val fx = px - ix; val fy = py - iy
        val left = ix and MASK; val right = (ix + 1) and MASK
        val top = (iy and MASK) * SIZE; val bottom = ((iy + 1) and MASK) * SIZE
        val upper = TILE[top + left] * (1f - fx) + TILE[top + right] * fx
        val lower = TILE[bottom + left] * (1f - fx) + TILE[bottom + right] * fx
        return upper * (1f - fy) + lower * fy
    }

    private companion object {
        const val SIZE = 512
        const val MASK = SIZE - 1
        /** Noise cells in pixels at 100 %, and how much each adds. */
        val CELLS = floatArrayOf(5f, 3f, 2f)
        val WEIGHTS = floatArrayOf(.5f, .6f, .6f)

        val TILE: FloatArray by lazy {
            val sum = FloatArray(SIZE * SIZE)
            CELLS.forEachIndexed { octave, cell -> add(sum, (SIZE / cell).roundToInt(), WEIGHTS[octave], octave) }
            var mean = 0.0; for (v in sum) mean += v; mean /= sum.size
            var spread = 0.0; for (v in sum) spread += (v - mean) * (v - mean)
            val scale = 1.0 / sqrt(spread / sum.size)
            FloatArray(sum.size) { ((sum[it] - mean) * scale).toFloat() }
        }

        /** Adds noise with [cells] cells across the tile, joined by Catmull-Rom curves and closed at the tile's sides. */
        fun add(sum: FloatArray, cells: Int, weight: Float, octave: Int) {
            val across = FloatArray(cells * SIZE)
            for (row in 0 until cells) for (x in 0 until SIZE)
                across[row * SIZE + x] = curve(x, cells) { column -> noise(column, row, octave) }
            for (y in 0 until SIZE) for (x in 0 until SIZE)
                sum[y * SIZE + x] += weight * curve(y, cells) { row -> across[row * SIZE + x] }
        }

        inline fun curve(position: Int, cells: Int, value: (Int) -> Float): Float {
            val at = position * cells / SIZE.toFloat()
            val i = floor(at).toInt(); val t = at - i
            val a = value((i - 1 + cells) % cells); val b = value(i % cells)
            val c = value((i + 1) % cells); val d = value((i + 2) % cells)
            return b + .5f * t * (c - a + t * (2f * a - 5f * b + 4f * c - d + t * (3f * (b - c) + d - a)))
        }

        fun noise(x: Int, y: Int, octave: Int): Float {
            var value = x * 0x1f1f1f1f + y * 0x45d9f3b + (octave + 1) * 0x7A9E
            value = value xor (value ushr 16)
            value *= 0x45d9f3b
            value = value xor (value ushr 16)
            return (value and 0xffff) / 65535f
        }
    }
}
