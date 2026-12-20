package app.inkloom.document

import kotlin.math.min
import kotlin.math.sqrt

/**
 * Texture > Texture mode, coded as .sut stores Variant.TextureCompositeMode and
 * DualTextureCompositeMode: the position in the list, from 0 (measured on sample .sut files).
 *
 * The manual names the modes and shows a stroke in each, but not its private raster equations.
 * Inkloom applies the corresponding standard scalar blend equation to normalized paint density,
 * where the texture's dark parts are its paint; Normal uses the neutral-midpoint soft-light
 * transfer so a 50% texture does not change authored density. Subtract and Height take paint
 * away where the texture is light, so a texture of white spots leaves white spots. Outline
 * receives local texture-edge strength from the shared decoder.
 * Unknown source values keep Multiply.
 */
object TextureComposite {
    const val NORMAL = 0
    const val MULTIPLY = 1
    const val SUBTRACT = 2
    const val DARKEN = 3
    const val OUTLINE = 4
    const val OVERLAY = 5
    const val COLOR_DODGE = 6
    const val COLOR_BURN = 7
    const val HARD_MIX = 8
    const val HEIGHT = 9

    /** Texture mode list, in its order. */
    val documentedModes: List<Int> = (NORMAL..HEIGHT).toList()

    /**
     * A mode as Inkloom saved it before the .sut codes: 1 Normal … 7 Color dodge, 8 Hard mix,
     * 9 Height (no Color burn). Anything else was Multiply.
     */
    fun fromLegacy(code: Int): Int = when (code) {
        in 1..7 -> code - 1
        8, 9 -> code
        else -> MULTIPLY
    }

    fun displayName(mode: Int): String = when (mode) {
        NORMAL -> "Normal"
        MULTIPLY -> "Multiply"
        SUBTRACT -> "Subtract"
        DARKEN -> "Darken"
        OUTLINE -> "Outline"
        OVERLAY -> "Overlay"
        COLOR_DODGE -> "Color dodge"
        COLOR_BURN -> "Color burn"
        HARD_MIX -> "Hard mix"
        HEIGHT -> "Height"
        else -> "Unknown $mode"
    }

    fun isDocumented(mode: Int): Boolean = mode in documentedModes

    /**
     * Outline's texture edge: the change in texture across one texture pixel, summed on both
     * axes as the tip decoder measures it. [sample] reads the texture at a document point.
     */
    fun edge(x: Float, y: Float, step: Float, sample: (Float, Float) -> Float): Float =
        (kotlin.math.abs(sample(x + step, y) - sample(x - step, y)) +
            kotlin.math.abs(sample(x, y + step) - sample(x, y - step))).coerceIn(0f, 1f)

    /** Combines authored tip density with the normalized .sut texture density. */
    fun density(
        baseDensity: Float,
        textureDensity: Float,
        strength: Float,
        mode: Int,
        textureEdge: Float = 0f,
    ): Float {
        val base = baseDensity.coerceIn(0f, 1f)
        val texture = textureDensity.coerceIn(0f, 1f)
        val amount = strength.coerceIn(0f, 1f)
        if (amount <= 0f || base <= 0f) return base
        val target = when (mode) {
            NORMAL -> normal(base, texture)
            MULTIPLY -> base * texture
            SUBTRACT -> return (base - amount * (1f - texture)).coerceAtLeast(0f)
            // Darken keeps the lower density.
            DARKEN -> min(base, texture)
            OUTLINE -> edgeOnly(base, textureEdge.coerceIn(0f, 1f))
            OVERLAY -> overlay(base, texture)
            COLOR_DODGE -> colorDodge(base, texture)
            COLOR_BURN -> colorBurn(base, texture)
            HARD_MIX -> if (vividLight(base, texture) < .5f) 0f else 1f
            // The paint as a height the texture stands in: its low parts fill first, and strength
            // sets how soon. A few percent show the pattern, 100% only roughens the rim.
            HEIGHT -> return (HEIGHT_RANGE * amount * base - (1f - texture)).coerceIn(0f, 1f)
            else -> base * texture
        }
        return (base + (target - base) * amount).coerceIn(0f, 1f)
    }

    private const val HEIGHT_RANGE = 10f

    /** Normal is intentionally less destructive than Multiply: transparent/opaque
     * plateaus stay fixed and a balanced grain preserves authored mid-density. */
    private fun normal(base: Float, texture: Float): Float = if (texture <= .5f) {
        base - (1f - 2f * texture) * base * (1f - base)
    } else {
        val lifted = if (base <= .25f) ((16f * base - 12f) * base + 4f) * base else sqrt(base)
        base + (2f * texture - 1f) * (lifted - base)
    }

    private fun edgeOnly(base: Float, texture: Float): Float {
        // Zero at the transparent and opaque plateaus, one at a 50% soft edge.
        val edgeWeight = (4f * base * (1f - base)).coerceIn(0f, 1f)
        return base * (1f - edgeWeight + edgeWeight * texture)
    }

    private fun overlay(base: Float, texture: Float): Float =
        if (base <= .5f) 2f * base * texture else 1f - 2f * (1f - base) * (1f - texture)

    private fun colorDodge(base: Float, texture: Float): Float = when {
        base <= 0f -> 0f
        texture >= 1f -> 1f
        else -> (base / (1f - texture)).coerceAtMost(1f)
    }

    private fun colorBurn(base: Float, texture: Float): Float = when {
        base >= 1f -> 1f
        texture <= 0f -> 0f
        else -> (1f - (1f - base) / texture).coerceAtLeast(0f)
    }

    private fun vividLight(base: Float, texture: Float): Float =
        if (texture < .5f) colorBurn(base, texture * 2f) else colorDodge(base, (texture - .5f) * 2f)
}
