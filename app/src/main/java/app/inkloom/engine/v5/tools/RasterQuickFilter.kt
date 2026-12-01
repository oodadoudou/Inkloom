package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import kotlin.math.roundToInt

/** CSP's Quick Filters, in its gallery order. */
enum class QuickLook { VIVID, WARM, COOL, LEMONADE, COBALT_BLUE, AQUAMARINE, AURORA, SEPIA, MONOTONE }

/** The looks as colour changes of one straight (unpremultiplied) sRGB colour, 0..1. */
object QuickLooks {
    fun apply(look: QuickLook, r: Float, g: Float, b: Float): FloatArray {
        val l = .299f * r + .587f * g + .114f * b
        fun saturate(amount: Float) = floatArrayOf(l + (r - l) * amount, l + (g - l) * amount, l + (b - l) * amount)
        fun tint(tr: Float, tg: Float, tb: Float, amount: Float) = floatArrayOf(r + (tr - r) * amount, g + (tg - g) * amount, b + (tb - b) * amount)
        val out = when (look) {
            QuickLook.VIVID -> saturate(1.4f).map { (it - .5f) * 1.1f + .5f }.toFloatArray()
            QuickLook.WARM -> floatArrayOf(r * 1.08f + .03f, g * 1.02f, b * .88f)
            QuickLook.COOL -> floatArrayOf(r * .9f, g * 1.01f, b * 1.08f + .03f)
            QuickLook.LEMONADE -> floatArrayOf(r + .05f, g + .07f, b - .03f).let { (a, c, d) -> floatArrayOf(a, c, d) }
            QuickLook.COBALT_BLUE -> tint(0f, .28f, .67f, .3f * (1f - l))
            QuickLook.AQUAMARINE -> tint(.5f, 1f, .83f, .2f)
            QuickLook.AURORA -> if (l < .5f) tint(.35f, .2f, .6f, .3f * (1f - l * 2f)) else tint(.6f, 1f, .7f, .3f * (l * 2f - 1f))
            QuickLook.SEPIA -> floatArrayOf(.393f * r + .769f * g + .189f * b, .349f * r + .686f * g + .168f * b, .272f * r + .534f * g + .131f * b)
            QuickLook.MONOTONE -> floatArrayOf(l, l, l)
        }
        return floatArrayOf(out[0].coerceIn(0f, 1f), out[1].coerceIn(0f, 1f), out[2].coerceIn(0f, 1f))
    }
}

/** Applies a [RasterImageFilter.Effect.QuickFilter] pixel by pixel, mixed with the original by its strength and the selection. */
internal object RasterQuickFilter {
    fun apply(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect.QuickFilter, selection: MaskTileSurfaceSnapshot?,
              cancelled: () -> Boolean): PixelTileSurface {
        val result = PixelTileSurface(source.logicalWidth, source.logicalHeight, source.tileSize, pixelFormat = source.pixelFormat)
        result.beginWrite("quick filter").use { write ->
            source.tileInfo.forEach { info ->
                if (cancelled()) throw java.util.concurrent.CancellationException()
                val left = info.key.column * source.tileSize; val top = info.key.row * source.tileSize
                val w = minOf(source.tileSize, source.logicalWidth - left); val h = minOf(source.tileSize, source.logicalHeight - top)
                fun weight(x: Int, y: Int): Float = effect.strength.coerceIn(0f, 1f) * (selection?.alphaAt(
                    (x.toLong() * selection.logicalWidth / source.logicalWidth).toInt(),
                    (y.toLong() * selection.logicalHeight / source.logicalHeight).toInt())?.div(255f) ?: 1f)
                if (source.pixelFormat.isHighPrecision) write.editTileF16(info.key, PixelRect(0, 0, w, h)) { pixels, stride ->
                    for (y in 0 until h) for (x in 0 until w) {
                        val px = left + x; val py = top + y
                        val old = source.linearPixelAt(px, py)
                        val amount = weight(px, py)
                        pixels[y * stride + x] = if (old.alpha <= 0f || amount == 0f) source.packedF16At(px, py) else {
                            // The looks grade straight sRGB; the result goes back to linear light.
                            fun straight(v: Float) = linearToSrgb((v / old.alpha).coerceIn(0f, 1f))
                            val looked = QuickLooks.apply(effect.look, straight(old.red), straight(old.green), straight(old.blue))
                            fun channel(before: Float, index: Int) = before + (srgbToLinear(looked[index]) * old.alpha - before) * amount
                            PackedRgbaF16.packPremultiplied(channel(old.red, 0), channel(old.green, 1), channel(old.blue, 2), old.alpha)
                        }
                    }
                } else write.editTile(info.key, PixelRect(0, 0, w, h)) { pixels, stride ->
                    for (y in 0 until h) for (x in 0 until w) {
                        val px = left + x; val py = top + y
                        val old = source.pixelAt(px, py)
                        val alpha = old ushr 24
                        val amount = weight(px, py)
                        pixels[y * stride + x] = if (alpha == 0 || amount == 0f) old else {
                            fun straight(shift: Int) = (old ushr shift and 255) / alpha.toFloat()
                            val looked = QuickLooks.apply(effect.look, straight(16), straight(8), straight(0))
                            fun channel(index: Int, shift: Int): Int {
                                val before = old ushr shift and 255
                                val after = (looked[index] * alpha).roundToInt()
                                return (before + (after - before) * amount).roundToInt().coerceIn(0, alpha)
                            }
                            (alpha shl 24) or (channel(0, 16) shl 16) or (channel(1, 8) shl 8) or channel(2, 0)
                        }
                    }
                }
            }
            write.commit().close()
        }
        return result
    }
}

/** Adjust line width's "At least 1 pixel": whether a pixel is a line's middle, so narrowing keeps it. */
internal object LineWidthRidge {
    /**
     * [inked] tells whether the pixel at an offset is ink. A pixel that narrowing by [radius] would
     * remove is kept when, across its line (horizontally or vertically), it lies deepest in the ink.
     */
    fun keeps(inked: (Int, Int) -> Boolean, radius: Int): Boolean {
        fun depth(ox: Int, oy: Int): Int {
            if (!inked(ox, oy)) return 0
            for (d in 1..radius + 1) for (dy in -d..d) for (dx in -d..d) {
                if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) == d && !inked(ox + dx, oy + dy)) return d
            }
            return radius + 2
        }
        val here = depth(0, 0)
        if (here > radius) return false
        // Across the line the middle is at least as deep as both sides and deeper than one; along it the depths tie.
        fun ridge(a: Int, b: Int) = here >= a && here >= b && (here > a || here > b)
        return ridge(depth(-1, 0), depth(1, 0)) || ridge(depth(0, -1), depth(0, 1))
    }
}

private fun linearToSrgb(value: Float): Float = if (value <= .0031308f) value * 12.92f else 1.055f * Math.pow(value.toDouble(), 1 / 2.4).toFloat() - .055f
private fun srgbToLinear(value: Float): Float = if (value <= .04045f) value / 12.92f else Math.pow(((value + .055f) / 1.055f).toDouble(), 2.4).toFloat()
