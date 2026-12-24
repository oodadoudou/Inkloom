package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPaperTexture
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDensitySource
import app.inkloom.engine.v5.material.PaperRelief
import app.inkloom.engine.v5.selection.SelectionStrokePlacement
import app.inkloom.engine.v5.surface.PackedRgbaF16
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Layer property effects resolved for one projection: [scale] projection pixels per page pixel,
 * at the page's [dpi]. Effects are applied in this order: expression colour, tone, border.
 */
data class PixelLayerEffects(
    val border: LayerBorderEffect? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val scale: Float = 1f,
    val dpi: Float = 300f,
    /** Display decrease color: applied after the expression colour, before tone and border. */
    val decrease: LayerExpressionColor? = null,
    /** How to scale down screentones > Show gray: the tone effect shows its density as flat grey instead of dots. */
    val toneGray: Boolean = false,
    /** The same for a tone layer's own dots: averaged over one screen cell of this many projection pixels (0 leaves them). */
    val grayCellPx: Float = 0f,
    /** Extract line: the layer is shown as its lines, before every other effect. */
    val lines: app.inkloom.document.LayerLineExtract? = null,
    /** Texture: paper grain over the result, anchored to the page. */
    val paper: LayerPaperTexture? = null,
) {
    /** [lines] at this projection's scale. */
    val lineParameters: app.inkloom.engine.v5.tools.LineExtractionParameters? get() = lines?.parameters(safeScale)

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
    val haloPx: Int get() = maxOf(if (border == null) 0 else ceil(borderPx + EDGE_REACH + blurPx / 2f).toInt() + 1, grayRadius) +
        (lineParameters?.let(app.inkloom.engine.v5.tools.RasterLineExtraction::halo) ?: 0)

    /** [haloPx] in tiles of [tileSize]. */
    fun reach(tileSize: Int): Int = (haloPx + tileSize - 1) / tileSize

    /** Half the averaging window of [grayCellPx], in projection pixels. */
    val grayRadius: Int get() = if (grayCellPx.isFinite() && grayCellPx >= 2f) (grayCellPx / 2f).toInt().coerceAtMost(MAX_GRAY_RADIUS) else 0

    /** An edge outside or on the outline paints outside the layer's own pixels; every other effect stays inside them. */
    val grows: Boolean get() = border is LayerBorderEffect.Edge && border.placement != SelectionStrokePlacement.INSIDE && borderPx > 0f

    val isEmpty: Boolean get() = border == null && tone == null && expression == null && decrease == null && grayRadius == 0 && lines == null && paper == null

    companion object {
        /** Edge is full out to its width + 0.5 px and fades out over the next pixel. */
        const val EDGE_REACH = 1.5f
        /** The widest grey averaging window kept to a tile's reach. */
        const val MAX_GRAY_RADIUS = 32
        /** Texture: half the grain is tooth, half pits, as the brushes' paper at its middle density. */
        const val PAPER_DENSITY = .5f
        const val PAPER_SEED = 0x7A9E

        fun of(effects: LayerPropertyEffects, dpi: Float, scale: Float): PixelLayerEffects? =
            if (!effects.hasPixelEffects) null else PixelLayerEffects(effects.border, effects.tone, effects.expression, scale, dpi, effects.decrease, lines = effects.lines, paper = effects.paper)
    }
}

/** Pure pixel maths for [PixelLayerEffects] on premultiplied ARGB8888 regions. Inputs are never edited. */
object LayerEffectPixels {
    /** Applies [effects] to a [width] × [height] region whose top-left is world pixel ([originX], [originY]). */
    fun apply(pixels: IntArray, width: Int, height: Int, originX: Int, originY: Int, effects: PixelLayerEffects): IntArray {
        require(pixels.size >= width * height)
        var result = pixels.copyOf(width * height)
        effects.lineParameters?.let { result = lines(result, width, height, it) }
        effects.expression?.let { expression -> result = IntArray(result.size) { expression(result[it], expression) } }
        effects.decrease?.let { decrease -> result = IntArray(result.size) { expression(result[it], decrease) } }
        effects.tone?.let { tone ->
            val radians = tone.angleDegrees * PI.toFloat() / 180f
            val c = cos(radians); val s = sin(radians)
            val pitch = effects.tonePitchPx
            val source = result
            result = IntArray(source.size) { index ->
                tone(source[index], originX + index % width + .5f, originY + index / width + .5f, pitch, c, s, tone, effects.toneGray)
            }
        }
        if (effects.grayRadius > 0) result = boxAverage(result, width, height, effects.grayRadius)
        when (val border = effects.border) {
            is LayerBorderEffect.Edge -> result = edge(result, width, height, effects.borderPx, border.colorArgb.toInt(), border.antiAlias, border.placement)
            is LayerBorderEffect.Watercolor -> result = watercolor(result, width, height, effects.borderPx,
                border.opacity.coerceIn(0f, 1f), border.darkness.coerceIn(0f, 1f), effects.blurPx, border.vivid)
            null -> Unit
        }
        effects.paper?.let { result = paper(result, width, originX, originY, it, effects.scale) }
        return result
    }

    /** Texture over a region whose top-left is projection pixel ([originX], [originY]); see [PixelPaperTexture]. */
    fun paper(pixels: IntArray, width: Int, originX: Int, originY: Int, paper: LayerPaperTexture, scale: Float): IntArray =
        PixelPaperTexture(paper, scale).rgba8(pixels, width, originX, originY)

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
     * The darkness for tone dots, measured on exported samples: the BT.601 weights fall on
     * the channels in the order blue, red, green (format notes V6 §6).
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
    fun tone(argb: Int, x: Float, y: Float, pitch: Float, cos: Float, sin: Float, tone: LayerToneEffect, gray: Boolean = false): Int {
        val alpha = argb ushr 24 and 255
        if (alpha == 0) return 0
        val darkness = toneDarkness(argb)
        val density = tone.posterize?.density(darkness) ?: darkness
        // Show gray: a cell's dot covers its density on average, so the density itself is the grey.
        fun cover(value: Float) = if (gray) value.coerceIn(0f, 1f) else PixelTone.coverage(x, y, value, pitch, cos, sin, tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)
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
     * Extract line as a layer property: the layer's pixels, seen over white, become the lines
     * Convert to lines and tones finds in them, in black; areas without lines are left clear.
     */
    fun lines(pixels: IntArray, width: Int, height: Int, p: app.inkloom.engine.v5.tools.LineExtractionParameters): IntArray {
        val luminance = FloatArray(width * height) { i ->
            val c = pixels[i]
            val a = (c ushr 24 and 255) / 255f
            // Premultiplied colour over white.
            val r = (c ushr 16 and 255) / 255f + 1f - a; val g = (c ushr 8 and 255) / 255f + 1f - a; val b = (c and 255) / 255f + 1f - a
            (.299f * r + .587f * g + .114f * b).coerceIn(0f, 1f)
        }
        val coverage = app.inkloom.engine.v5.tools.RasterLineExtraction.coverage(luminance, width, height, p)
        val alphaScale = (p.colorArgb ushr 24 and 255) / 255f
        val red = p.colorArgb ushr 16 and 255; val green = p.colorArgb ushr 8 and 255; val blue = p.colorArgb and 255
        return IntArray(width * height) { i ->
            val a = coverage[i] * alphaScale
            if (a <= 0f) 0 else {
                val a255 = (a * 255f + .5f).toInt().coerceIn(0, 255)
                (a255 shl 24) or ((red * a255 / 255) shl 16) or ((green * a255 / 255) shl 8) or (blue * a255 / 255)
            }
        }
    }

    /**
     * Premultiplied [pixels] averaged over a (2 [radius] + 1)² window, separably: halftone dots become
     * the grey they make on average. Pixels near the region's edge average what lies inside it.
     */
    fun boxAverage(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
        if (radius <= 0 || width == 0 || height == 0) return pixels.copyOf(width * height)
        fun pass(input: IntArray, horizontal: Boolean): IntArray {
            val out = IntArray(width * height)
            val lines = if (horizontal) height else width
            val length = if (horizontal) width else height
            val sums = LongArray(4)
            for (line in 0 until lines) {
                fun at(i: Int) = input[if (horizontal) line * width + i else i * width + line]
                sums.fill(0L)
                var count = 0
                fun add(value: Int, sign: Int) { for (c in 0 until 4) sums[c] += sign * (value ushr (24 - c * 8) and 255).toLong() }
                for (i in 0..minOf(radius, length - 1)) { add(at(i), 1); count++ }
                for (i in 0 until length) {
                    var value = 0
                    for (c in 0 until 4) value = value or (((sums[c] + count / 2) / count).toInt().coerceIn(0, 255) shl (24 - c * 8))
                    out[if (horizontal) line * width + i else i * width + line] = value
                    val enter = i + radius + 1; val leave = i - radius
                    if (enter < length) { add(at(enter), 1); count++ }
                    if (leave >= 0) { add(at(leave), -1); count-- }
                }
            }
            return out
        }
        return pass(pass(pixels, true), false)
    }

    /**
     * Edge: an outline of [color] full out to [widthPx] + 0.5 px from the layer's pixel centres
     * (measured from where the paint really ends, see [distanceToShape]), fading to nothing over the
     * next pixel (hard at the middle of that pixel without [antiAlias]).
     * The layer stays on top and the outline only fills the alpha up to its own: alpha = max(layer, edge).
     * Inside, an outline equally wide lies over the layer's own rim and keeps its opacity; centred, half
     * of the width goes to each side.
     */
    fun edge(pixels: IntArray, width: Int, height: Int, widthPx: Float, color: Int, antiAlias: Boolean = true,
             placement: SelectionStrokePlacement = SelectionStrokePlacement.OUTSIDE): IntArray {
        if (widthPx <= 0f) return pixels.copyOf()
        return when (placement) {
            SelectionStrokePlacement.OUTSIDE -> edgeOutside(pixels, width, height, widthPx + PixelLayerEffects.EDGE_REACH, color, antiAlias)
            SelectionStrokePlacement.INSIDE -> edgeInside(pixels, width, height, widthPx + PixelLayerEffects.EDGE_REACH, color, antiAlias)
            SelectionStrokePlacement.CENTER -> {
                val reach = (widthPx + PixelLayerEffects.EDGE_REACH - 1f) / 2f + 1f
                val outer = edgeOutside(pixels, width, height, reach, color, antiAlias)
                val inner = edgeInside(pixels, width, height, reach, color, antiAlias)
                // Where the layer has paint of its own the inner half shows, filled up to the outer half's opacity.
                IntArray(width * height) { index ->
                    val missing = (outer[index] ushr 24 and 255) - (inner[index] ushr 24 and 255)
                    if (inner[index] == 0 || missing <= 0) (if (inner[index] == 0) outer[index] else inner[index]) else {
                        fun channel(shift: Int) = (inner[index] ushr shift and 255) + ((color ushr shift and 255) * missing + 127) / 255
                        val alpha = outer[index] ushr 24 and 255
                        (alpha shl 24) or (channel(16).coerceAtMost(alpha) shl 16) or (channel(8).coerceAtMost(alpha) shl 8) or channel(0).coerceAtMost(alpha)
                    }
                }
            }
        }
    }

    /** The part of an outline inside the shape, laid over the layer's own rim; [reach] is where it has faded out. */
    private fun edgeInside(pixels: IntArray, width: Int, height: Int, reach: Float, color: Int, antiAlias: Boolean): IntArray {
        val distance = distanceToShape(pixels, width, height, outside = true, limit = reach)
        val colorAlpha = (color ushr 24 and 255) / 255f
        return IntArray(width * height) { index ->
            val source = pixels[index]
            val alpha = source ushr 24 and 255
            val soft = (reach - distance[index]).coerceIn(0f, 1f)
            val coverage = (if (antiAlias) soft else if (soft >= .5f) 1f else 0f) * colorAlpha
            if (alpha == 0 || coverage <= 0f) return@IntArray source
            fun channel(shift: Int) = ((source ushr shift and 255) * (1f - coverage) + (color ushr shift and 255) * alpha / 255f * coverage + .5f)
                .toInt().coerceIn(0, alpha)
            (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }

    /** The part of an outline outside the shape, under the layer; [reach] is where it has faded out. */
    private fun edgeOutside(pixels: IntArray, width: Int, height: Int, reach: Float, color: Int, antiAlias: Boolean): IntArray {
        val distance = distanceToShape(pixels, width, height, outside = false, limit = reach)
        val colorAlpha = color ushr 24 and 255
        return IntArray(width * height) { index ->
            val soft = (reach - distance[index]).coerceIn(0f, 1f)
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

    /**
     * Darkens the inner rim, [rangePx] wide, and lowers the inside to [opacity]; [blurPx] spreads the
     * rim's falloff. [vivid] raises the paint's own colour to a power, as more layers of the same
     * pigment do (Montesdeoca et al. 2017), the brushes' vivid edge; without it the rim turns black.
     */
    fun watercolor(pixels: IntArray, width: Int, height: Int, rangePx: Float, opacity: Float, darkness: Float, blurPx: Float = 0f,
                   vivid: Boolean = false): IntArray {
        if (rangePx <= 0f) return pixels.copyOf()
        val distance = distanceToShape(pixels, width, height, outside = true, limit = rangePx + 1f + blurPx / 2f)
        return IntArray(width * height) { index ->
            val argb = pixels[index]
            val alpha = argb ushr 24 and 255
            if (alpha == 0) return@IntArray 0
            val rim = rimAt(distance[index], rangePx, blurPx)
            val keep = opacity + (1f - opacity) * rim
            val shade = 1f - darkness * rim
            val gamma = 1f + WatercolorEdgeFilter.VIVID_GAMMA * darkness * rim
            fun channel(shift: Int): Int {
                val value = (argb ushr shift and 255).toFloat()
                val shaded = if (vivid) (value / alpha).coerceAtMost(1f).pow(gamma) * alpha else value * shade
                return (shaded * keep + .5f).toInt()
            }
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
     * How far each pixel's centre is from the layer's shape ([outside] false) or from the empty
     * space around it ([outside] true), counted so that the first pixel past a straight edge between
     * two pixels is 1 away. A half-covered pixel on an anti-aliased edge says where between two pixel
     * centres the edge runs, so a slanted edge is followed smoothly instead of in steps; the idea is
     * Gustavson and Strand's anti-aliased distance transform (2011). Values past [limit] are only
     * lower-bounded by it. Soft paint without a clear edge keeps its half-opacity outline.
     */
    fun distanceToShape(pixels: IntArray, width: Int, height: Int, outside: Boolean, limit: Float): FloatArray {
        // What each pixel lacks to be a full seed: 0 for a whole one, above 1 for none.
        val lack = FloatArray(width * height) { index ->
            val inside = insideShare(pixels, width, height, index)
            val share = if (outside) 1f - inside else inside
            if (share <= 0f) NO_SEED else 1f - share
        }
        val nearest = IntArray(width * height)
        val squared = squaredDistanceToSeeds(BooleanArray(lack.size) { lack[it] <= 1f }, width, height, nearest)
        val cutoff = (limit + 1f) * (limit + 1f)
        return FloatArray(lack.size) { index ->
            if (lack[index] == 0f) return@FloatArray 0f
            if (squared[index] > cutoff) return@FloatArray if (squared[index] == Float.MAX_VALUE) Float.MAX_VALUE else sqrt(squared[index])
            if (lack[nearest[index]] == 0f) return@FloatArray sqrt(squared[index])
            // The nearest seed is only partly covered: one beside it may hold more of the shape and so lie closer.
            val x = index % width; val y = index / width
            val seedX = nearest[index] % width; val seedY = nearest[index] / width
            var best = Float.MAX_VALUE
            for (sy in maxOf(0, seedY - 1)..minOf(height - 1, seedY + 1)) for (sx in maxOf(0, seedX - 1)..minOf(width - 1, seedX + 1)) {
                val missing = lack[sy * width + sx]
                if (missing > 1f) continue
                val dx = (x - sx).toFloat(); val dy = (y - sy).toFloat()
                best = minOf(best, sqrt(dx * dx + dy * dy) + missing)
            }
            best
        }
    }

    /**
     * How much of a pixel lies inside the layer's shape. On an anti-aliased edge, where paint of at
     * least half opacity meets an empty pixel, that is its alpha against the paint beside it, so a
     * translucent layer has the same edge as an opaque one; anywhere else it is all or nothing.
     */
    private fun insideShare(pixels: IntArray, width: Int, height: Int, index: Int): Float {
        val alpha = pixels[index] ushr 24 and 255
        if (alpha == 0) return 0f
        if (alpha == 255) return 1f
        val x = index % width; val y = index / width
        var most = alpha; var least = alpha
        for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
            val other = pixels[ny * width + nx] ushr 24 and 255
            if (other > most) most = other
            if (other < least) least = other
        }
        return if (least <= EMPTY_ALPHA && most >= SEED_ALPHA) alpha / most.toFloat() else if (alpha >= SEED_ALPHA) 1f else 0f
    }

    /**
     * Exact squared Euclidean distance from each pixel to the nearest seed (Felzenszwalb and
     * Huttenlocher). Pixels with no seed in the region get [Float.MAX_VALUE]. [nearest] receives
     * the index of that seed.
     */
    fun squaredDistanceToSeeds(seeds: BooleanArray, width: Int, height: Int, nearest: IntArray? = null): FloatArray {
        val far = 1e20f
        val grid = FloatArray(width * height) { if (seeds[it]) 0f else far }
        val line = FloatArray(maxOf(width, height))
        val out = FloatArray(maxOf(width, height))
        val hull = IntArray(maxOf(width, height))
        val bounds = FloatArray(maxOf(width, height) + 1)
        val from = IntArray(maxOf(width, height))
        for (x in 0 until width) {
            for (y in 0 until height) line[y] = grid[y * width + x]
            transform1d(line, height, out, hull, bounds, from)
            for (y in 0 until height) { grid[y * width + x] = out[y]; nearest?.set(y * width + x, from[y] * width + x) }
        }
        val rows = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) line[x] = grid[y * width + x]
            transform1d(line, width, out, hull, bounds, from)
            for (x in 0 until width) grid[y * width + x] = out[x]
            if (nearest != null) {
                for (x in 0 until width) rows[x] = nearest[y * width + from[x]]
                rows.copyInto(nearest, y * width)
            }
        }
        return FloatArray(grid.size) { if (grid[it] >= far / 2f) Float.MAX_VALUE else grid[it] }
    }

    private fun transform1d(f: FloatArray, n: Int, d: FloatArray, v: IntArray, z: FloatArray, from: IntArray) {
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
            from[q] = p
        }
    }

    private const val SEED_ALPHA = 128
    /** At most this alpha is as good as empty beside an anti-aliased edge. */
    private const val EMPTY_ALPHA = 8
    private const val NO_SEED = 2f
    private const val BLUR_SAMPLES = 9
}

/**
 * Layer property "Texture" as the compositor applies it: each pixel keeps the paper's coverage at
 * its page position, so paint thins out in the pits. The grain is the brushes' document paper.
 * Granulation then lays pigment of density d as colour^d, d above 1 in the pits of a finer relief and
 * below 1 on its tops (Montesdeoca et al. 2017); it leaves opacity alone. Both are anchored to the page:
 * [scale] is projection pixels per page pixel, which keeps the grain fixed on the page at any zoom.
 * Only the pixels read for compositing change; the layer's own pixels never do.
 */
data class PixelPaperTexture(val paper: LayerPaperTexture, val scale: Float) {
    private val strength = paper.strength.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    private val perPage = if (scale.isFinite() && scale > 0f) 1f / scale else 1f
    private val scalePercent = paper.scalePercent.takeIf(Float::isFinite)
        ?.coerceIn(LayerPaperTexture.MIN_SCALE, LayerPaperTexture.MAX_SCALE) ?: 100f
    private val grain = app.inkloom.engine.v5.material.DocumentPaperGrain(
        scale = scalePercent, density = PixelLayerEffects.PAPER_DENSITY, strength = strength, seed = PixelLayerEffects.PAPER_SEED)
    private val granulation = paper.granulation.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    private val relief = if (granulation > 0f) PaperRelief(scalePercent) else null

    /** Pigment density at a projection pixel, 1 where granulation changes nothing. */
    private fun densityAt(x: Int, y: Int): Float = relief?.let {
        (1f - granulation * GRANULATION_SPREAD * it.heightAt((x + .5f) * perPage, (y + .5f) * perPage)).coerceIn(MIN_DENSITY, MAX_DENSITY)
    } ?: 1f

    /** How much of a pixel at projection pixel ([x], [y]) stays, 1 on the paper's tooth. */
    fun keepAt(x: Int, y: Int): Float =
        if (strength <= 0f) 1f else grain.coverageAt((x + .5f) * perPage, (y + .5f) * perPage, strength)

    /** A premultiplied ARGB8888 region [width] wide whose top-left is projection pixel ([originX], [originY]). */
    fun rgba8(pixels: IntArray, width: Int, originX: Int, originY: Int): IntArray {
        if (strength <= 0f && relief == null) return pixels.copyOf()
        return IntArray(pixels.size) { index ->
            var argb = pixels[index]
            if (argb ushr 24 == 0) return@IntArray argb
            if (relief != null) argb = granulated(argb, densityAt(originX + index % width, originY + index / width))
            val keep = keepAt(originX + index % width, originY + index / width)
            if (keep >= 1f) argb else {
                fun channel(shift: Int) = ((argb ushr shift and 255) * keep + .5f).toInt().coerceIn(0, 255)
                (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
            }
        }
    }

    private fun granulated(argb: Int, density: Float): Int {
        val alpha = argb ushr 24 and 255
        val row = ((density - MIN_DENSITY) / (MAX_DENSITY - MIN_DENSITY) * (DENSITY_STEPS - 1) + .5f).toInt() * 256
        fun channel(shift: Int): Int {
            val straight = ((argb ushr shift and 255) * 255 + alpha / 2) / alpha
            return (POWERS[row + straight.coerceAtMost(255)] * alpha + .5f).toInt().coerceIn(0, alpha)
        }
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** The same for a premultiplied F16 region. */
    fun f16(pixels: LongArray, width: Int, originX: Int, originY: Int): LongArray {
        if (strength <= 0f && relief == null) return pixels.copyOf()
        return LongArray(pixels.size) { index ->
            var value = pixels[index]
            if (value == 0L) return@LongArray value
            if (relief != null) value = granulated(value, densityAt(originX + index % width, originY + index / width))
            val keep = keepAt(originX + index % width, originY + index / width)
            if (keep >= 1f) value else PackedRgbaF16.packPremultiplied(
                PackedRgbaF16.premultipliedRed(value) * keep,
                PackedRgbaF16.premultipliedGreen(value) * keep,
                PackedRgbaF16.premultipliedBlue(value) * keep,
                PackedRgbaF16.alpha(value) * keep)
        }
    }

    /** Light behaves nearly as a power of the shown value, so the same exponent serves linear light; light past white stays. */
    private fun granulated(value: Long, density: Float): Long {
        val alpha = PackedRgbaF16.alpha(value)
        if (alpha <= 0f) return value
        fun channel(premultiplied: Float): Float {
            val straight = premultiplied / alpha
            return if (straight <= 0f || straight >= 1f) premultiplied else straight.pow(density) * alpha
        }
        return PackedRgbaF16.packPremultiplied(channel(PackedRgbaF16.premultipliedRed(value)),
            channel(PackedRgbaF16.premultipliedGreen(value)), channel(PackedRgbaF16.premultipliedBlue(value)), alpha)
    }

    private companion object {
        /** How much density a relief one spread high takes away at full granulation. */
        const val GRANULATION_SPREAD = .5f
        const val MIN_DENSITY = .25f
        const val MAX_DENSITY = 3f
        const val DENSITY_STEPS = 256
        /** Straight 8-bit value to its density's power, 0–1: one row of 256 per density step. */
        val POWERS: FloatArray by lazy {
            FloatArray(DENSITY_STEPS * 256) {
                (it % 256 / 255f).pow(MIN_DENSITY + (MAX_DENSITY - MIN_DENSITY) * (it / 256) / (DENSITY_STEPS - 1))
            }
        }
    }
}
