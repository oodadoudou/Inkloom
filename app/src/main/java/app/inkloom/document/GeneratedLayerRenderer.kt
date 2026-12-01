package app.inkloom.document

import app.inkloom.engine.v5.composite.ExtendedSrgb
import app.inkloom.engine.v5.composite.PixelTone
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders a fill, gradient, tone or effect-lines layer's pixels for a page of [width] × [height] pixels at
 * [dpi]. Colours are straight sRGB; F16 pages receive the same colours in linear light.
 */
internal object GeneratedLayerRenderer {
    fun render(generator: LayerGenerator, width: Int, height: Int, dpi: Float, format: PixelTileFormat): PixelTileSurface {
        require(width in 1..8192 && height in 1..8192) { "Generated layers support up to 8192 pixels per side" }
        val colour: (Float, Float) -> Int = when (generator) {
            is LayerGenerator.Fill -> { _, _ -> generator.colorArgb.toInt() }
            is LayerGenerator.Gradient -> gradient(generator, width, height)
            is LayerGenerator.Tone -> tone(generator, dpi)
            is LayerGenerator.EffectLines -> effectLines(generator, width, height)
            is LayerGenerator.ImageMaterial -> error("Image material layers render through ImageMaterialRenderer")
        }
        val surface = PixelTileSurface(width, height, pixelFormat = format)
        val tile = surface.tileSize
        surface.beginWrite("generated layer").use { write ->
            for (row in 0 until (height + tile - 1) / tile) for (column in 0 until (width + tile - 1) / tile) {
                val key = PixelTileKey(column, row)
                val w = min(tile, width - column * tile); val h = min(tile, height - row * tile)
                if (format.isHighPrecision) write.editTileF16(key, PixelRect(0, 0, w, h)) { pixels, stride ->
                    for (y in 0 until h) for (x in 0 until w) {
                        val argb = colour(column * tile + x + .5f, row * tile + y + .5f)
                        val alpha = (argb ushr 24 and 255) / 255f
                        fun linear(shift: Int) = ExtendedSrgb.decode((argb ushr shift and 255) / 255f) * alpha
                        pixels[y * stride + x] = if (alpha == 0f) 0L else PackedRgbaF16.packPremultiplied(linear(16), linear(8), linear(0), alpha)
                    }
                } else write.editTile(key, PixelRect(0, 0, w, h)) { pixels, stride ->
                    for (y in 0 until h) for (x in 0 until w) pixels[y * stride + x] = premultiply(colour(column * tile + x + .5f, row * tile + y + .5f))
                }
            }
            write.commit().close()
        }
        return surface
    }

    private fun premultiply(argb: Int): Int {
        val a = argb ushr 24 and 255
        if (a == 255) return argb
        if (a == 0) return 0
        fun channel(shift: Int) = ((argb ushr shift and 255) * a + 127) / 255
        return (a shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Position along the gradient for each of Inkloom's six gradient shapes. */
    private fun gradient(generator: LayerGenerator.Gradient, width: Int, height: Int): (Float, Float) -> Int {
        val definition = generator.definition.normalized()
        val stops = GradientColors.resolved(definition)
        val sx = generator.startX * width; val sy = generator.startY * height
        val dx = generator.endX * width - sx; val dy = generator.endY * height - sy
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / length; val uy = dy / length
        val baseAngle = atan2(dy, dx)
        return { x, y ->
            val px = x - sx; val py = y - sy
            val along = (px * ux + py * uy) / length
            val across = (-px * uy + py * ux) / length
            val position = when (definition.kind) {
                GradientKind.LINEAR -> along
                GradientKind.REFLECTED -> abs(along)
                GradientKind.RADIAL -> hypot(px, py) / length
                GradientKind.ELLIPSE -> hypot(along, across / definition.ellipseRatio)
                GradientKind.ANGULAR -> ((atan2(py, px) - baseAngle) / (2 * PI.toFloat())).let { it - floor(it) }
                GradientKind.DIAMOND -> abs(along) + abs(across)
            }
            GradientColors.sample(stops, position, definition.edgeMode)
        }
    }

    /** Effect lines in their colour, with the line coverage as alpha. */
    private fun effectLines(generator: LayerGenerator.EffectLines, width: Int, height: Int): (Float, Float) -> Int {
        val coverage = EffectLines.coverage(generator, width, height)
        val color = generator.colorArgb.toInt() and 0xFFFFFF
        val baseAlpha = (generator.colorArgb ushr 24 and 255).toInt()
        // Fill center sits under the lines (focus and flash only).
        val fill = generator.takeIf { it.fillCenter && it.kind != EffectLineKind.SPEED }
        val fillAlpha = ((generator.fillArgb ushr 24 and 255) * generator.fillOpacity.coerceIn(0f, 1f)).toInt()
        val fillColor = generator.fillArgb.toInt() and 0xFFFFFF
        return { x, y ->
            val index = y.toInt().coerceIn(0, height - 1) * width + x.toInt().coerceIn(0, width - 1)
            val alpha = ((coverage[index].toInt() and 255) * baseAlpha + 127) / 255
            val under = if (fill != null && fillAlpha > 0 && EffectLines.insideCenter(fill, width, height, x + .5f, y + .5f)) fillAlpha else 0
            when {
                under == 0 -> if (alpha == 0) 0 else (alpha shl 24) or color
                alpha == 0 -> (under shl 24) or fillColor
                else -> overArgb(color, alpha, fillColor, under)
            }
        }
    }

    /**
     * An amplitude-modulated halftone: a screen of [LayerGenerator.Tone.linesPerInch] cells at the
     * page DPI, rotated by the screen angle, each cell covered to the requested density by its dot.
     * Coverage is computed analytically with a one-pixel soft edge, so dots stay round when small.
     */
    private fun tone(generator: LayerGenerator.Tone, dpi: Float): (Float, Float) -> Int {
        val pitch = (dpi.coerceIn(1f, 2400f) / generator.linesPerInch.coerceIn(5f, 300f)).coerceAtLeast(2f)
        val density = generator.density.coerceIn(0f, 1f)
        val radians = generator.angleDegrees * PI.toFloat() / 180f
        val c = cos(radians); val s = sin(radians)
        val color = generator.colorArgb.toInt() and 0xFFFFFF
        val baseAlpha = (generator.colorArgb ushr 24 and 255).toInt()
        return { x, y ->
            val coverage = PixelTone.coverage(x, y, density, pitch, c, s, generator.dot, generator.offsetX, generator.offsetY, generator.noiseSize)
            val alpha = (coverage * baseAlpha).roundToInt()
            if (alpha == 0) 0 else (alpha shl 24) or color
        }
    }

    /** Straight-alpha [top] over [bottom]. */
    private fun overArgb(top: Int, topAlpha: Int, bottom: Int, bottomAlpha: Int): Int {
        val ta = topAlpha / 255f; val ba = bottomAlpha / 255f
        val outA = ta + ba * (1f - ta)
        if (outA <= 0f) return 0
        fun channel(shift: Int) = (((top shr shift and 255) * ta + (bottom shr shift and 255) * ba * (1f - ta)) / outA).toInt().coerceIn(0, 255)
        return ((outA * 255f).toInt().coerceIn(0, 255) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
