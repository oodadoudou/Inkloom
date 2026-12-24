package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.hypot

/**
 * How many pixels of the source go into one before a transform that shrinks it samples them, along
 * each of its axes. The samplers read a fixed number of pixels round a point, so without this a
 * picture made much smaller would pass over the pixels between, and lose thin lines.
 */
internal data class SelectionReduction(val x: Int, val y: Int) {
    val isNone get() = x == 1 && y == 1

    companion object {
        val NONE = SelectionReduction(1, 1)
        /** A sampler still copes with source pixels this much closer together than the page's. */
        private const val SAMPLED_SHRINK = 1.7f
        private const val MOST = 64

        fun of(transform: SelectionRasterTransform, interpolation: SelectionInterpolation, source: PixelRect): SelectionReduction {
            // Nearest neighbour is chosen to keep pixels as they are.
            if (interpolation == SelectionInterpolation.NEAREST || transform.isIdentity) return NONE
            val (across, down) = when (transform) {
                is SelectionAffineTransform -> 1f / kotlin.math.abs(transform.scaleX) to 1f / kotlin.math.abs(transform.scaleY)
                else -> averageShrink(transform, source)
            }
            return SelectionReduction(factor(across), factor(down))
        }

        private fun factor(shrink: Float): Int {
            var factor = 1
            while (factor < MOST && shrink / factor > SAMPLED_SHRINK) factor *= 2
            return factor
        }

        /** Where the transform shrinks one place more than the next, what it does on the whole decides. */
        private fun averageShrink(transform: SelectionRasterTransform, source: PixelRect): Pair<Float, Float> {
            if (transform is SelectionProjectiveMapping && transform.crossesHorizon(source.left, source.top, source.right, source.bottom)) return 1f to 1f
            val points = Array(STEPS + 1) { row -> Array(STEPS + 1) { column ->
                transform.forward(source.left + source.width * column / STEPS.toFloat(), source.top + source.height * row / STEPS.toFloat())
            } }
            var across = 0f; var down = 0f
            for (row in 0..STEPS) for (step in 0 until STEPS) {
                across += hypot(points[row][step + 1].first - points[row][step].first, points[row][step + 1].second - points[row][step].second)
                down += hypot(points[step + 1][row].first - points[step][row].first, points[step + 1][row].second - points[step][row].second)
            }
            fun shrink(length: Int, drawn: Float) = (length * (STEPS + 1) / drawn).takeIf { it.isFinite() } ?: 1f
            return shrink(source.width, across) to shrink(source.height, down)
        }

        private const val STEPS = 8
    }
}

/** What the selection lifts and the selection itself, [reduction] pixels of theirs averaged into one. */
internal class ReducedSelectionSource(
    pixels: PixelTileSurfaceSnapshot, pixelKeys: Set<PixelTileKey>, coverage: (PixelRect) -> ByteArray,
    selection: MaskTileSurfaceSnapshot, maskKeys: Set<PixelTileKey>, val reduction: SelectionReduction,
) {
    val pixels: PixelTileSurfaceSnapshot = reducePixels(pixels, pixelKeys, coverage)
    val selection: MaskTileSurfaceSnapshot = reduceMask(selection, maskKeys)
    /** The pixels are lifted already: nothing more is taken from them. */
    val whole: MaskTileSurfaceSnapshot = MaskTileSurface(this.pixels.logicalWidth, this.pixels.logicalHeight, this.pixels.tileSize, initialDefaultAlpha = 255).snapshot()

    private fun smaller(size: Int, factor: Int) = (size + factor - 1) / factor
    /** Factors are powers of two no greater than a tile, so a tile of the source falls into one tile here. */
    private fun Set<PixelTileKey>.byReducedTile() = groupBy { PixelTileKey(it.column / reduction.x, it.row / reduction.y) }

    private fun reducePixels(source: PixelTileSurfaceSnapshot, keys: Set<PixelTileKey>, coverage: (PixelRect) -> ByteArray): PixelTileSurfaceSnapshot {
        val width = smaller(source.logicalWidth, reduction.x); val height = smaller(source.logicalHeight, reduction.y)
        val output = PixelTileSurface(width, height, source.tileSize, pixelFormat = source.pixelFormat)
        val tile = source.tileSize
        val high = source.pixelFormat.isHighPrecision
        val share = 1f / (reduction.x * reduction.y)
        output.beginWrite("reduce transform source").use { write ->
            keys.byReducedTile().forEach { (key, parts) ->
                val sums = FloatArray(tile * tile * 4)
                parts.forEach { part ->
                    val area = PixelRect(part.column * tile, part.row * tile, minOf((part.column + 1) * tile, source.logicalWidth), minOf((part.row + 1) * tile, source.logicalHeight))
                    val alpha = coverage(area)
                    val packed = if (high) source.copyPremultipliedF16(area) else null
                    val argb = if (high) null else source.copyPremultipliedPixels(area)
                    for (y in area.top until area.bottom) for (x in area.left until area.right) {
                        val at = (y - area.top) * area.width + x - area.left
                        val lifted = (alpha[at].toInt() and 255) / 255f
                        if (lifted == 0f) continue
                        val sum = ((y / reduction.y - key.row * tile) * tile + x / reduction.x - key.column * tile) * 4
                        if (packed != null) {
                            val color = packed[at]
                            if (color == 0L) continue
                            sums[sum] += PackedRgbaF16.premultipliedRed(color) * lifted; sums[sum + 1] += PackedRgbaF16.premultipliedGreen(color) * lifted
                            sums[sum + 2] += PackedRgbaF16.premultipliedBlue(color) * lifted; sums[sum + 3] += PackedRgbaF16.alpha(color) * lifted
                        } else {
                            val color = argb!![at]
                            if (color == 0) continue
                            sums[sum] += (color ushr 16 and 255) * lifted; sums[sum + 1] += (color ushr 8 and 255) * lifted
                            sums[sum + 2] += (color and 255) * lifted; sums[sum + 3] += (color ushr 24) * lifted
                        }
                    }
                }
                val local = PixelRect(0, 0, minOf(tile, width - key.column * tile), minOf(tile, height - key.row * tile))
                if (high) write.editTileF16(key, local) { target, stride ->
                    for (y in 0 until local.height) for (x in 0 until local.width) {
                        val at = (y * tile + x) * 4
                        if (sums[at + 3] > 0f) target[y * stride + x] = PackedRgbaF16.packPremultiplied(sums[at] * share, sums[at + 1] * share, sums[at + 2] * share, sums[at + 3] * share)
                    }
                } else write.editTile(key, local) { target, stride ->
                    for (y in 0 until local.height) for (x in 0 until local.width) {
                        val at = (y * tile + x) * 4
                        fun channel(offset: Int) = (sums[at + offset] * share + .5f).toInt()
                        target[y * stride + x] = (channel(3) shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
                    }
                }
            }
            write.commit().close()
        }
        return output.snapshot()
    }

    private fun reduceMask(source: MaskTileSurfaceSnapshot, keys: Set<PixelTileKey>): MaskTileSurfaceSnapshot {
        val width = smaller(source.logicalWidth, reduction.x); val height = smaller(source.logicalHeight, reduction.y)
        val output = MaskTileSurface(width, height, source.tileSize)
        val tile = source.tileSize
        val count = reduction.x * reduction.y
        output.beginWrite("reduce transform selection").use { write ->
            keys.byReducedTile().forEach { (key, parts) ->
                val sums = IntArray(tile * tile)
                parts.forEach { part ->
                    val area = PixelRect(part.column * tile, part.row * tile, minOf((part.column + 1) * tile, source.logicalWidth), minOf((part.row + 1) * tile, source.logicalHeight))
                    val alpha = source.copyAlpha(area)
                    for (y in area.top until area.bottom) for (x in area.left until area.right)
                        sums[(y / reduction.y - key.row * tile) * tile + x / reduction.x - key.column * tile] += alpha[(y - area.top) * area.width + x - area.left].toInt() and 255
                }
                val local = PixelRect(0, 0, minOf(tile, width - key.column * tile), minOf(tile, height - key.row * tile))
                write.editTile(key, local) { target, stride ->
                    for (y in 0 until local.height) for (x in 0 until local.width) target[y * stride + x] = ((sums[y * tile + x] + count / 2) / count).toByte()
                }
            }
            write.commit().close()
        }
        return output.snapshot()
    }
}
