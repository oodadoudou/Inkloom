package app.inkloom.engine.v5.composite

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Engine blend modes. Alpha compositing is deliberately handled separately by [PixelBlendMath]. */
enum class PixelBlendMode {
    NORMAL,
    DARKEN,
    MULTIPLY,
    COLOR_BURN,
    LINEAR_BURN,
    LIGHTEN,
    SCREEN,
    COLOR_DODGE,
    ADD,
    OVERLAY,
    SOFT_LIGHT,
    HARD_LIGHT,
    DIFFERENCE,
    EXCLUSION,
    HUE,
    SATURATION,
    COLOR,
    LUMINOSITY,
    SUBTRACT,
    GLOW_DODGE,
    ADD_GLOW,
    VIVID_LIGHT,
    LINEAR_LIGHT,
    PIN_LIGHT,
    HARD_MIX,
    DARKER_COLOR,
    LIGHTER_COLOR,
    DIVIDE,
}

/** Premultiplied color in the surface's declared working space. */
data class PremultipliedRgba(
    val red: Float,
    val green: Float,
    val blue: Float,
    val alpha: Float,
)

/**
 * Clean-room blend implementation following the source/backdrop separation used by Skia and the
 * W3C compositing model. Inputs and output are premultiplied; blend functions receive straight RGB.
 */
object PixelBlendMath {
    private const val ALPHA_EPSILON = 1e-7f

    fun composite(
        source: PremultipliedRgba,
        destination: PremultipliedRgba,
        mode: PixelBlendMode,
        opacity: Float = 1f,
        bounded: Boolean = false,
    ): PremultipliedRgba {
        val output = FloatArray(4)
        compositeInto(
            source.red,
            source.green,
            source.blue,
            source.alpha,
            destination.red,
            destination.green,
            destination.blue,
            destination.alpha,
            mode,
            opacity,
            output,
            bounded,
        )
        return PremultipliedRgba(output[0], output[1], output[2], output[3])
    }

    /** Allocation-free hot-path entry point. [output] must contain at least four floats. */
    fun compositeInto(
        sourceRedPremultiplied: Float,
        sourceGreenPremultiplied: Float,
        sourceBluePremultiplied: Float,
        sourceAlpha: Float,
        destinationRedPremultiplied: Float,
        destinationGreenPremultiplied: Float,
        destinationBluePremultiplied: Float,
        destinationAlpha: Float,
        mode: PixelBlendMode,
        opacity: Float,
        output: FloatArray,
        bounded: Boolean = false,
    ) {
        require(output.size >= 4) { "Composite output needs four channels" }
        val layerOpacity = finite(opacity).coerceIn(0f, 1f)
        val rawSourceAlpha = finite(sourceAlpha).coerceIn(0f, 1f)
        val sourceScale = layerOpacity
        val sourceA = rawSourceAlpha * sourceScale
        val destinationA = finite(destinationAlpha).coerceIn(0f, 1f)
        if (sourceA <= ALPHA_EPSILON) {
            output[0] = finite(destinationRedPremultiplied)
            output[1] = finite(destinationGreenPremultiplied)
            output[2] = finite(destinationBluePremultiplied)
            output[3] = destinationA
            return
        }

        val sourceRed = straight(sourceRedPremultiplied, rawSourceAlpha)
        val sourceGreen = straight(sourceGreenPremultiplied, rawSourceAlpha)
        val sourceBlue = straight(sourceBluePremultiplied, rawSourceAlpha)
        val destinationRed = straight(destinationRedPremultiplied, destinationA)
        val destinationGreen = straight(destinationGreenPremultiplied, destinationA)
        val destinationBlue = straight(destinationBluePremultiplied, destinationA)
        if (sourceA < 1f && absorbsOpacity(mode)) {
            opacityBlendInto(destinationRed, destinationGreen, destinationBlue, sourceRed, sourceGreen, sourceBlue,
                mode, sourceA, bounded, output)
        } else {
            blendInto(
                destinationRed,
                destinationGreen,
                destinationBlue,
                sourceRed,
                sourceGreen,
                sourceBlue,
                mode,
                output,
            )

            if (bounded && mode != PixelBlendMode.ADD_GLOW && mode != PixelBlendMode.GLOW_DODGE) {
                output[0] = output[0].coerceIn(0f, 1f)
                output[1] = output[1].coerceIn(0f, 1f)
                output[2] = output[2].coerceIn(0f, 1f)
            }
        }
        val sourceRedEffective = finite(sourceRedPremultiplied) * sourceScale
        val sourceGreenEffective = finite(sourceGreenPremultiplied) * sourceScale
        val sourceBlueEffective = finite(sourceBluePremultiplied) * sourceScale
        val sourceOnly = 1f - destinationA
        val destinationOnly = 1f - sourceA
        val overlap = sourceA * destinationA
        output[0] = finite(sourceRedEffective * sourceOnly +
            finite(destinationRedPremultiplied) * destinationOnly + output[0] * overlap)
        output[1] = finite(sourceGreenEffective * sourceOnly +
            finite(destinationGreenPremultiplied) * destinationOnly + output[1] * overlap)
        output[2] = finite(sourceBlueEffective * sourceOnly +
            finite(destinationBluePremultiplied) * destinationOnly + output[2] * overlap)
        output[3] = (sourceA + destinationA * (1f - sourceA)).coerceIn(0f, 1f)
    }

    /**
     * Modes whose opacity works on the layer's colour rather than on the result: a lighter layer
     * pulls its colour toward the mode's neutral colour (the one that leaves the backdrop as it is)
     * and then blends in full, as the reference app does. Hard Mix eases from the backdrop at no
     * opacity to its hard threshold at full. (Add (Glow) already behaves this way; plain Add keeps
     * clipping before its opacity, as it is not one of the reference app's modes.)
     */
    fun absorbsOpacity(mode: PixelBlendMode): Boolean = neutralOf(mode) != null || mode == PixelBlendMode.HARD_MIX

    private fun neutralOf(mode: PixelBlendMode): Float? = when (mode) {
        PixelBlendMode.LINEAR_BURN, PixelBlendMode.COLOR_BURN -> 1f
        PixelBlendMode.COLOR_DODGE, PixelBlendMode.DIFFERENCE -> 0f
        PixelBlendMode.LINEAR_LIGHT, PixelBlendMode.VIVID_LIGHT -> .5f
        else -> null
    }

    /**
     * Writes the colour that the alpha step below turns into the [absorbsOpacity] result over an
     * opaque backdrop: the result r is stored as (r - b(1 - a)) / a, so b(1 - a) + stored · a = r.
     */
    private fun opacityBlendInto(
        backdropRed: Float, backdropGreen: Float, backdropBlue: Float,
        sourceRed: Float, sourceGreen: Float, sourceBlue: Float,
        mode: PixelBlendMode, alpha: Float, bounded: Boolean, output: FloatArray,
    ) {
        if (mode == PixelBlendMode.HARD_MIX) {
            output[0] = ((backdropRed - alpha * (1f - sourceRed)) / (1f - alpha)).coerceIn(0f, 1f)
            output[1] = ((backdropGreen - alpha * (1f - sourceGreen)) / (1f - alpha)).coerceIn(0f, 1f)
            output[2] = ((backdropBlue - alpha * (1f - sourceBlue)) / (1f - alpha)).coerceIn(0f, 1f)
        } else {
            val neutral = neutralOf(mode)!!
            blendInto(backdropRed, backdropGreen, backdropBlue,
                neutral + (sourceRed - neutral) * alpha, neutral + (sourceGreen - neutral) * alpha, neutral + (sourceBlue - neutral) * alpha,
                mode, output)
            if (bounded) {
                output[0] = output[0].coerceIn(0f, 1f)
                output[1] = output[1].coerceIn(0f, 1f)
                output[2] = output[2].coerceIn(0f, 1f)
            }
        }
        val keep = 1f - alpha
        output[0] = (output[0] - backdropRed * keep) / alpha
        output[1] = (output[1] - backdropGreen * keep) / alpha
        output[2] = (output[2] - backdropBlue * keep) / alpha
    }

    private fun blendInto(
        backdropRed: Float,
        backdropGreen: Float,
        backdropBlue: Float,
        sourceRed: Float,
        sourceGreen: Float,
        sourceBlue: Float,
        mode: PixelBlendMode,
        output: FloatArray,
    ) {
        if (mode == PixelBlendMode.DARKER_COLOR || mode == PixelBlendMode.LIGHTER_COLOR) {
            val bLum = .3f * backdropRed + .59f * backdropGreen + .11f * backdropBlue
            val sLum = .3f * sourceRed + .59f * sourceGreen + .11f * sourceBlue
            val sourceWins = if (mode == PixelBlendMode.DARKER_COLOR) sLum < bLum else sLum > bLum
            output[0] = if (sourceWins) sourceRed else backdropRed
            output[1] = if (sourceWins) sourceGreen else backdropGreen
            output[2] = if (sourceWins) sourceBlue else backdropBlue
            return
        }
        if (mode in NON_SEPARABLE_MODES) {
            nonSeparableInto(backdropRed, backdropGreen, backdropBlue, sourceRed, sourceGreen, sourceBlue, mode, output)
            return
        }
        output[0] = separable(backdropRed, sourceRed, mode)
        output[1] = separable(backdropGreen, sourceGreen, mode)
        output[2] = separable(backdropBlue, sourceBlue, mode)
    }

    private fun separable(backdrop: Float, source: Float, mode: PixelBlendMode): Float = when (mode) {
        PixelBlendMode.NORMAL -> source
        PixelBlendMode.DARKEN -> min(backdrop, source)
        PixelBlendMode.MULTIPLY -> backdrop * source
        PixelBlendMode.COLOR_BURN -> colorBurn(backdrop, source)
        PixelBlendMode.LINEAR_BURN -> backdrop + source - 1f
        PixelBlendMode.LIGHTEN -> max(backdrop, source)
        PixelBlendMode.SCREEN -> backdrop + source - backdrop * source
        PixelBlendMode.COLOR_DODGE -> colorDodge(backdrop, source)
        PixelBlendMode.ADD, PixelBlendMode.ADD_GLOW -> backdrop + source
        PixelBlendMode.SUBTRACT -> backdrop - source
        PixelBlendMode.GLOW_DODGE -> when { backdrop <= 0f -> 0f; source >= 1f -> 1f; else -> min(65504f, backdrop / max(ALPHA_EPSILON, 1f - source)) }
        PixelBlendMode.VIVID_LIGHT -> if (source < .5f) colorBurn(backdrop, 2f * source) else colorDodge(backdrop, 2f * source - 1f)
        PixelBlendMode.LINEAR_LIGHT -> backdrop + 2f * source - 1f
        PixelBlendMode.PIN_LIGHT -> if (source < .5f) min(backdrop, 2f * source) else max(backdrop, 2f * source - 1f)
        PixelBlendMode.HARD_MIX -> if (backdrop + source < 1f) 0f else 1f
        PixelBlendMode.DIVIDE -> if (backdrop <= 0f) 0f else min(1f, backdrop / max(ALPHA_EPSILON, source))
        PixelBlendMode.DARKER_COLOR, PixelBlendMode.LIGHTER_COLOR -> error("Whole-color mode routed to separable function")
        PixelBlendMode.OVERLAY -> hardLight(source, backdrop)
        PixelBlendMode.SOFT_LIGHT -> softLight(backdrop, source)
        PixelBlendMode.HARD_LIGHT -> hardLight(backdrop, source)
        PixelBlendMode.DIFFERENCE -> abs(backdrop - source)
        PixelBlendMode.EXCLUSION -> backdrop + source - 2f * backdrop * source
        PixelBlendMode.HUE,
        PixelBlendMode.SATURATION,
        PixelBlendMode.COLOR,
        PixelBlendMode.LUMINOSITY,
        -> error("Non-separable mode routed to separable function")
    }

    /** Multiply by 2s below mid grey, screen with 2s - 1 above it. */
    private fun hardLight(backdrop: Float, source: Float): Float =
        if (source <= .5f) 2f * backdrop * source
        else (2f * source - 1f).let { lifted -> backdrop + lifted - backdrop * lifted }

    private fun softLight(backdropValue: Float, sourceValue: Float): Float {
        val backdrop = backdropValue.coerceIn(0f, 1f)
        val source = sourceValue.coerceIn(0f, 1f)
        return if (source <= .5f) {
            backdrop - (1f - 2f * source) * backdrop * (1f - backdrop)
        } else {
            val d = if (backdrop <= .25f) {
                ((16f * backdrop - 12f) * backdrop + 4f) * backdrop
            } else {
                sqrt(backdrop)
            }
            backdrop + (2f * source - 1f) * (d - backdrop)
        }
    }

    private fun colorDodge(backdropValue: Float, sourceValue: Float): Float {
        val backdrop = backdropValue.coerceIn(0f, 1f)
        val source = sourceValue.coerceIn(0f, 1f)
        return if (source >= 1f) 1f else min(1f, backdrop / (1f - source))
    }

    private fun colorBurn(backdropValue: Float, sourceValue: Float): Float {
        val backdrop = backdropValue.coerceIn(0f, 1f)
        val source = sourceValue.coerceIn(0f, 1f)
        return if (source <= 0f) 0f else 1f - min(1f, (1f - backdrop) / source)
    }

    /** W3C non-separable modes, written straight into [output] without allocating. */
    private fun nonSeparableInto(
        backdropRed: Float, backdropGreen: Float, backdropBlue: Float,
        sourceRed: Float, sourceGreen: Float, sourceBlue: Float,
        mode: PixelBlendMode, output: FloatArray,
    ) {
        val br = backdropRed.coerceIn(0f, 1f); val bg = backdropGreen.coerceIn(0f, 1f); val bb = backdropBlue.coerceIn(0f, 1f)
        val sr = sourceRed.coerceIn(0f, 1f); val sg = sourceGreen.coerceIn(0f, 1f); val sb = sourceBlue.coerceIn(0f, 1f)
        when (mode) {
            PixelBlendMode.HUE -> { setSatInto(sr, sg, sb, saturation(br, bg, bb), output); setLumInto(output[0], output[1], output[2], luminosity(br, bg, bb), output) }
            PixelBlendMode.SATURATION -> { setSatInto(br, bg, bb, saturation(sr, sg, sb), output); setLumInto(output[0], output[1], output[2], luminosity(br, bg, bb), output) }
            PixelBlendMode.COLOR -> setLumInto(sr, sg, sb, luminosity(br, bg, bb), output)
            PixelBlendMode.LUMINOSITY -> setLumInto(br, bg, bb, luminosity(sr, sg, sb), output)
            else -> error("Separable mode routed to non-separable function")
        }
    }

    private fun channel(index: Int, red: Float, green: Float, blue: Float): Float =
        when (index) { 0 -> red; 1 -> green; else -> blue }

    private fun luminosity(red: Float, green: Float, blue: Float): Float = .3f * red + .59f * green + .11f * blue

    private fun saturation(red: Float, green: Float, blue: Float): Float =
        max(red, max(green, blue)) - min(red, min(green, blue))

    private fun setLumInto(red: Float, green: Float, blue: Float, targetLuminosity: Float, output: FloatArray) {
        val delta = targetLuminosity - luminosity(red, green, blue)
        var r = red + delta
        var g = green + delta
        var b = blue + delta
        val l = luminosity(r, g, b)
        val minimum = min(r, min(g, b))
        val maximum = max(r, max(g, b))
        if (minimum < 0f && l > minimum) {
            val scale = l / (l - minimum)
            r = l + (r - l) * scale; g = l + (g - l) * scale; b = l + (b - l) * scale
        }
        if (maximum > 1f && maximum > l) {
            val scale = (1f - l) / (maximum - l)
            r = l + (r - l) * scale; g = l + (g - l) * scale; b = l + (b - l) * scale
        }
        output[0] = r.coerceIn(0f, 1f)
        output[1] = g.coerceIn(0f, 1f)
        output[2] = b.coerceIn(0f, 1f)
    }

    private fun setSatInto(red: Float, green: Float, blue: Float, targetSaturation: Float, output: FloatArray) {
        val maximum = max(red, max(green, blue))
        val minimum = min(red, min(green, blue))
        // Stable insertion sort of the three channel indices, matching sortedBy on ties.
        var low = 0
        var mid = 1
        var high = 2
        if (channel(mid, red, green, blue) < channel(low, red, green, blue)) { val t = low; low = mid; mid = t }
        if (channel(high, red, green, blue) < channel(mid, red, green, blue)) {
            val t = mid; mid = high; high = t
            if (channel(mid, red, green, blue) < channel(low, red, green, blue)) { val u = low; low = mid; mid = u }
        }
        val midIndex = mid
        val maxIndex = high
        val middle = channel(midIndex, red, green, blue)
        output[0] = 0f; output[1] = 0f; output[2] = 0f
        // A grey has hue 0 (red), as in the reference app, so Hue and Saturation give it a colour.
        if (maximum <= minimum) output[0] = targetSaturation
        else {
            output[midIndex] = (middle - minimum) * targetSaturation / (maximum - minimum)
            output[maxIndex] = targetSaturation
        }
    }

    private fun straight(premultiplied: Float, alpha: Float): Float =
        if (alpha <= ALPHA_EPSILON) 0f else finite(premultiplied) / alpha

    private fun finite(value: Float): Float = if (value.isFinite()) value else 0f

    private val NON_SEPARABLE_MODES = java.util.EnumSet.of(
        PixelBlendMode.HUE,
        PixelBlendMode.SATURATION,
        PixelBlendMode.COLOR,
        PixelBlendMode.LUMINOSITY,
    )
}
