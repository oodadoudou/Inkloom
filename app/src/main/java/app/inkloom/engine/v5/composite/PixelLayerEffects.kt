package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDensitySource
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
    /** Display decrease color: applied after the expression colour, before tone and border. */
    val decrease: LayerExpressionColor? = null,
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

    /** Watercolor edge blur width in projection pixels. */
    val blurPx: Float get() = (border as? LayerBorderEffect.Watercolor)?.blurPx?.takeIf(Float::isFinite)
        ?.coerceIn(0f, LayerPropertyEffects.MAX_BORDER_PX)?.times(safeScale) ?: 0f

    /** How far a pixel's result reads neighbouring pixels. */
    val haloPx: Int get() = if (border == null) 0 else ceil(borderPx + EDGE_REACH + blurPx / 2f).toInt()

    /** An edge paints outside the layer's own pixels; every other effect stays inside them. */
    val grows: Boolean get() = border is LayerBorderEffect.Edge && borderPx > 0f

    val isEmpty: Boolean get() = border == null && tone == null && expression == null && decrease == null

    companion object {
        /** CSP's Edge is full out to its width + 0.5 px and fades out over the next pixel. */
        const val EDGE_REACH = 1.5f

        fun of(effects: LayerPropertyEffects, dpi: Float, scale: Float): PixelLayerEffects? =
            if (!effects.hasPixelEffects) null else PixelLayerEffects(effects.border, effects.tone, effects.expression, scale, dpi, effects.decrease)
    }
}

/** Pure pixel maths for [PixelLayerEffects] on premultiplied ARGB8888 regions. Inputs are never edited. */
object LayerEffectPixels {
    /** Applies [effects] to a [width] × [height] region whose top-left is world pixel ([originX], [originY]). */
    fun apply(pixels: IntArray, width: Int, height: Int, originX: Int, originY: Int, effects: PixelLayerEffects): IntArray {
        require(pixels.size >= width * height)
        var result = pixels.copyOf(width * height)
        effects.expression?.let { expression -> result = IntArray(result.size) { expression(result[it], expression) } }
        effects.decrease?.let { decrease -> result = IntArray(result.size) { expression(result[it], decrease) } }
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
            is LayerBorderEffect.Edge -> result = edge(result, width, height, effects.borderPx, border.colorArgb.toInt(), border.antiAlias)
            is LayerBorderEffect.Watercolor -> result = watercolor(result, width, height, effects.borderPx,
                border.opacity.coerceIn(0f, 1f), border.darkness.coerceIn(0f, 1f), effects.blurPx)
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
            LayerExpressionMode.MONOCHROME -> if (expression.reflectOpacity) when {
                alpha < monochromeAlphaCutoff(expression) -> 0
                gray < expression.threshold.coerceIn(0f, 1f) -> 0xFF000000.toInt()
                expression.showWhite -> -1
                else -> 0
            } else when {
                // Colours split first; each pixel keeps its own opacity.
                gray < expression.threshold.coerceIn(0f, 1f) -> alpha shl 24
                expression.showWhite -> (alpha shl 24) or (alpha shl 16) or (alpha shl 8) or alpha
                else -> 0
            }
        }
    }

    /** The lowest alpha a monochrome layer keeps; never 0, so transparent pixels stay transparent. */
    fun monochromeAlphaCutoff(expression: LayerExpressionColor): Int {
        val fraction = expression.alphaThreshold.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .5f
        return kotlin.math.round(fraction * 255f).toInt().coerceIn(1, 255)
    }

    /**
     * CSP's darkness for tone dots, measured against CSP's own export: the BT.601 weights fall on
     * the channels in the order blue, red, green (csp-format V6 §6).
     */
    fun toneDarkness(argb: Int): Float {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 0f
        val red = (argb ushr 16 and 255) / alpha.toFloat()
        val green = (argb ushr 8 and 255) / alpha.toFloat()
        val blue = (argb and 255) / alpha.toFloat()
        return (1f - (.114f * red + .299f * green + .587f * blue)).coerceIn(0f, 1f)
    }

    /**
     * Darker pixels get larger black dots. Image colour puts them on white; image brightness leaves the
     * gaps clear. With reflect opacity the pixel's alpha shrinks the dots, which stay opaque; without it
     * the dots keep their size and take the pixel's alpha.
     */
    fun tone(argb: Int, x: Float, y: Float, pitch: Float, cos: Float, sin: Float, tone: LayerToneEffect): Int {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 0
        val darkness = toneDarkness(argb)
        val density = tone.posterize?.density(darkness) ?: darkness
        fun cover(value: Float) = PixelTone.coverage(x, y, value, pitch, cos, sin, tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)
        val a = alpha / 255f
        val (drawn, black) = if (tone.reflectOpacity) cover(a) to cover(density * a) else a to cover(density) * a
        val black255 = (black.coerceAtMost(drawn) * 255f + .5f).toInt().coerceIn(0, 255)
        return when (tone.density) {
            ToneDensitySource.IMAGE_BRIGHTNESS -> black255 shl 24
            ToneDensitySource.IMAGE_COLOR -> {
                val total = (drawn * 255f + .5f).toInt().coerceIn(black255, 255)
                val white = total - black255
                (total shl 24) or (white shl 16) or (white shl 8) or white
            }
        }
    }

    /**
     * CSP's Edge: an outline of [color] full out to [widthPx] + 0.5 px from the layer's pixel centres,
     * fading to nothing over the next pixel (hard at the middle of that pixel without [antiAlias]).
     * The layer stays on top and the outline only fills the alpha up to its own: alpha = max(layer, edge).
     */
    fun edge(pixels: IntArray, width: Int, height: Int, widthPx: Float, color: Int, antiAlias: Boolean = true): IntArray {
        if (widthPx <= 0f) return pixels.copyOf()
        val distance = squaredDistanceToSeeds(BooleanArray(width * height) { (pixels[it] ushr 24 and 255) >= SEED_ALPHA }, width, height)
        val colorAlpha = color ushr 24 and 255
        return IntArray(width * height) { index ->
            val soft = (widthPx + PixelLayerEffects.EDGE_REACH - sqrt(distance[index])).coerceIn(0f, 1f)
            val coverage = if (antiAlias) soft else if (soft >= .5f) 1f else 0f
            val edgeAlpha = (coverage * colorAlpha + .5f).toInt()
            val source = pixels[index]
            val sourceAlpha = source ushr 24 and 255
            val added = edgeAlpha - sourceAlpha
            if (added <= 0) return@IntArray source
            fun channel(shift: Int) = ((source ushr shift and 255) + ((color ushr shift and 255) * added + 127) / 255).coerceAtMost(edgeAlpha)
            (edgeAlpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }

    /** Darkens the inner rim, [rangePx] wide, and lowers the inside to [opacity]; [blurPx] spreads the rim's falloff. */
    fun watercolor(pixels: IntArray, width: Int, height: Int, rangePx: Float, opacity: Float, darkness: Float, blurPx: Float = 0f): IntArray {
        if (rangePx <= 0f) return pixels.copyOf()
        val distance = squaredDistanceToSeeds(BooleanArray(width * height) { (pixels[it] ushr 24 and 255) < SEED_ALPHA }, width, height)
        return IntArray(width * height) { index ->
            val argb = pixels[index]
            val alpha = argb ushr 24 and 255
            if (alpha == 0) return@IntArray 0
            val rim = rimAt(sqrt(distance[index]), rangePx, blurPx)
            val keep = opacity + (1f - opacity) * rim
            val shade = 1f - darkness * rim
            fun channel(shift: Int) = ((argb ushr shift and 255) * shade * keep + .5f).toInt()
            val newAlpha = (alpha * keep + .5f).toInt().coerceIn(0, 255)
            (newAlpha shl 24) or (channel(16).coerceAtMost(newAlpha) shl 16) or
                (channel(8).coerceAtMost(newAlpha) shl 8) or channel(0).coerceAtMost(newAlpha)
        }
    }

    private fun rimAt(distance: Float, rangePx: Float, blurPx: Float): Float {
        fun rim(d: Float): Float { val linear = (1f - (d - 1f) / rangePx).coerceIn(0f, 1f); return linear * linear }
        if (blurPx <= 0f) return rim(distance)
        // A box blur of the rim profile across the blur width, along the distance to the outside.
        var sum = 0f
        for (i in 0 until BLUR_SAMPLES) sum += rim(distance + blurPx * ((i + .5f) / BLUR_SAMPLES - .5f))
        return sum / BLUR_SAMPLES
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

    private const val SEED_ALPHA = 128
    private const val BLUR_SAMPLES = 9
}
