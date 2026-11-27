package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerToneEffect
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Layer property effects resolved for one projection: [scale] projection pixels per page pixel,
 * at the page's [dpi]. Effects are applied in CSP order: expression colour, tone, border.
 */
data class PixelLayerEffects(
    val border: LayerBorderEffect? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val scale: Float = 1f,
    val dpi: Float = 300f,
) {
    private val safeScale get() = if (scale.isFinite() && scale > 0f) scale else 1f

    /** Halftone cell size in projection pixels. */
    val tonePitchPx: Float get() = tone?.let {
        (dpi.coerceIn(1f, 2400f) / it.linesPerInch.coerceIn(LayerPropertyEffects.MIN_LPI, LayerPropertyEffects.MAX_LPI) * safeScale)
            .coerceAtLeast(2f)
    } ?: 0f

    /** Edge width or watercolour range in projection pixels. */
    val borderPx: Float get() = when (val b = border) {
        is LayerBorderEffect.Edge -> b.widthPx
        is LayerBorderEffect.Watercolor -> b.rangePx
        null -> 0f
    }.let { if (it.isFinite()) it.coerceIn(0f, LayerPropertyEffects.MAX_BORDER_PX) * safeScale else 0f }

    /** How far a pixel's result reads neighbouring pixels. */
    val haloPx: Int get() = if (border == null) 0 else ceil(borderPx).toInt() + 1

    /** An edge paints outside the layer's own pixels; every other effect stays inside them. */
    val grows: Boolean get() = border is LayerBorderEffect.Edge && borderPx > 0f

    val isEmpty: Boolean get() = border == null && tone == null && expression == null

    companion object {
        fun of(effects: LayerPropertyEffects, dpi: Float, scale: Float): PixelLayerEffects? =
            if (!effects.hasPixelEffects) null else PixelLayerEffects(effects.border, effects.tone, effects.expression, scale, dpi)
    }
}

/** Pure pixel maths for [PixelLayerEffects] on premultiplied ARGB8888 regions. Inputs are never edited. */
object LayerEffectPixels {
    /** Applies [effects] to a [width] × [height] region whose top-left is world pixel ([originX], [originY]). */
    fun apply(pixels: IntArray, width: Int, height: Int, originX: Int, originY: Int, effects: PixelLayerEffects): IntArray {
        require(pixels.size >= width * height)
        var result = pixels.copyOf(width * height)
        effects.expression?.let { expression -> result = IntArray(result.size) { expression(result[it], expression) } }
        effects.tone?.let { tone ->
            val radians = tone.angleDegrees * PI.toFloat() / 180f
            val c = cos(radians); val s = sin(radians)
            val pitch = effects.tonePitchPx
            val source = result
            result = IntArray(source.size) { index ->
                tone(source[index], originX + index % width + .5f, originY + index / width + .5f, pitch, c, s, tone)
            }
        }
        when (val border = effects.border) {
            is LayerBorderEffect.Edge -> result = edge(result, width, height, effects.borderPx, border.colorArgb.toInt())
            is LayerBorderEffect.Watercolor -> result = watercolor(result, width, height, effects.borderPx,
                border.opacity.coerceIn(0f, 1f), border.darkness.coerceIn(0f, 1f))
            null -> Unit
        }
        return result
    }

    fun luminance(argb: Int): Float {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 1f
        val red = (argb ushr 16 and 255) / alpha.toFloat()
        val green = (argb ushr 8 and 255) / alpha.toFloat()
        val blue = (argb and 255) / alpha.toFloat()
        return (.2126f * red + .7152f * green + .0722f * blue).coerceIn(0f, 1f)
    }

    /** Gray keeps alpha; monochrome makes alpha and brightness hard black-or-white. */
    fun expression(argb: Int, expression: LayerExpressionColor): Int {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 0
        val gray = luminance(argb)
        return when (expression.mode) {
            LayerExpressionMode.GRAY -> {
                val value = (gray * alpha + .5f).toInt().coerceIn(0, alpha)
                (alpha shl 24) or (value shl 16) or (value shl 8) or value
            }
            LayerExpressionMode.MONOCHROME -> when {
                alpha < monochromeAlphaCutoff(expression) -> 0
                gray < expression.threshold.coerceIn(0f, 1f) -> 0xFF000000.toInt()
                expression.showWhite -> -1
                else -> 0
            }
        }
    }

    /** The lowest alpha a monochrome layer keeps; never 0, so transparent pixels stay transparent. */
    fun monochromeAlphaCutoff(expression: LayerExpressionColor): Int {
        val fraction = expression.alphaThreshold.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f
        return kotlin.math.round(fraction * 255f).toInt().coerceIn(1, 255)
    }

    /** Darker pixels get larger black dots; dot alpha follows the pixel's alpha. */
    fun tone(argb: Int, x: Float, y: Float, pitch: Float, cos: Float, sin: Float, tone: LayerToneEffect): Int {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 0
        val coverage = PixelTone.coverage(x, y, 1f - luminance(argb), pitch, cos, sin, tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)
        val dotAlpha = (coverage * alpha + .5f).toInt().coerceIn(0, 255)
        return dotAlpha shl 24
    }

    /** The layer drawn over an outline of [color] reaching [widthPx] beyond its half-opaque pixels. */
    fun edge(pixels: IntArray, width: Int, height: Int, widthPx: Float, color: Int): IntArray {
        if (widthPx <= 0f) return pixels.copyOf()
        val distance = squaredDistanceToSeeds(BooleanArray(width * height) { (pixels[it] ushr 24 and 255) >= SEED_ALPHA }, width, height)
        val colorAlpha = color ushr 24 and 255
        return IntArray(width * height) { index ->
            // Centre-to-centre distance: a pixel [widthPx] away still lies fully inside the outline.
            val coverage = (widthPx + 1f - sqrt(distance[index])).coerceIn(0f, 1f)
            val edgeAlpha = (coverage * colorAlpha + .5f).toInt()
            val under = if (edgeAlpha == 0) 0 else premultiply(color, edgeAlpha)
            sourceOver(under, pixels[index])
        }
    }

    /** Darkens the inner rim, [rangePx] wide, and lowers the inside to [opacity]. */
    fun watercolor(pixels: IntArray, width: Int, height: Int, rangePx: Float, opacity: Float, darkness: Float): IntArray {
        if (rangePx <= 0f) return pixels.copyOf()
        val distance = squaredDistanceToSeeds(BooleanArray(width * height) { (pixels[it] ushr 24 and 255) < SEED_ALPHA }, width, height)
        return IntArray(width * height) { index ->
            val argb = pixels[index]
            val alpha = argb ushr 24 and 255
            if (alpha == 0) return@IntArray 0
            val linear = (1f - (sqrt(distance[index]) - 1f) / rangePx).coerceIn(0f, 1f)
            val rim = linear * linear
            val keep = opacity + (1f - opacity) * rim
            val shade = 1f - darkness * rim
            fun channel(shift: Int) = ((argb ushr shift and 255) * shade * keep + .5f).toInt()
            val newAlpha = (alpha * keep + .5f).toInt().coerceIn(0, 255)
            (newAlpha shl 24) or (channel(16).coerceAtMost(newAlpha) shl 16) or
                (channel(8).coerceAtMost(newAlpha) shl 8) or channel(0).coerceAtMost(newAlpha)
        }
    }

    /**
     * Exact squared Euclidean distance from each pixel to the nearest seed (Felzenszwalb and
     * Huttenlocher). Pixels with no seed in the region get [Float.MAX_VALUE].
     */
    fun squaredDistanceToSeeds(seeds: BooleanArray, width: Int, height: Int): FloatArray {
        val far = 1e20f
        val grid = FloatArray(width * height) { if (seeds[it]) 0f else far }
        val line = FloatArray(maxOf(width, height))
        val out = FloatArray(maxOf(width, height))
        val hull = IntArray(maxOf(width, height))
        val bounds = FloatArray(maxOf(width, height) + 1)
        for (x in 0 until width) {
            for (y in 0 until height) line[y] = grid[y * width + x]
            transform1d(line, height, out, hull, bounds)
            for (y in 0 until height) grid[y * width + x] = out[y]
        }
        for (y in 0 until height) {
            for (x in 0 until width) line[x] = grid[y * width + x]
            transform1d(line, width, out, hull, bounds)
            for (x in 0 until width) grid[y * width + x] = out[x]
        }
        return FloatArray(grid.size) { if (grid[it] >= far / 2f) Float.MAX_VALUE else grid[it] }
    }

    private fun transform1d(f: FloatArray, n: Int, d: FloatArray, v: IntArray, z: FloatArray) {
        fun intersection(q: Int, p: Int) = ((f[q] + q.toFloat() * q) - (f[p] + p.toFloat() * p)) / (2f * (q - p))
        var k = 0
        v[0] = 0
        z[0] = Float.NEGATIVE_INFINITY
        z[1] = Float.POSITIVE_INFINITY
        for (q in 1 until n) {
            var s = intersection(q, v[k])
            while (s <= z[k]) { k--; s = intersection(q, v[k]) }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = Float.POSITIVE_INFINITY
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val p = v[k]
            d[q] = (q - p).toFloat() * (q - p) + f[p]
        }
    }

    private fun premultiply(color: Int, alpha: Int): Int {
        fun channel(shift: Int) = ((color ushr shift and 255) * alpha + 127) / 255
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun sourceOver(destination: Int, source: Int): Int {
        val sourceAlpha = source ushr 24 and 255
        if (sourceAlpha == 255 || destination == 0) return source
        if (sourceAlpha == 0) return destination
        val inverse = 255 - sourceAlpha
        fun channel(shift: Int) = ((source ushr shift and 255) + ((destination ushr shift and 255) * inverse + 127) / 255).coerceAtMost(255)
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private const val SEED_ALPHA = 128
}
