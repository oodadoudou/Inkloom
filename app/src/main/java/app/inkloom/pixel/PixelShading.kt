package app.inkloom.pixel

/** Shading the way pixel artists do by hand, ported from 像素: value steps with a hue shift. */
object PixelShading {
    /**
     * One shading step for [color]: if it is in [palette] (by RGB), the neighbour along the
     * palette's ramp; otherwise a value step with a slight hue shift towards warm when lightening
     * and cool when darkening, the way pixel artists shade by hand. Alpha is kept.
     */
    fun shade(color: Int, palette: List<Int>, lighten: Boolean): Int {
        if (color ushr 24 == 0) return color
        val rgb = color and 0xFFFFFF
        val index = palette.indexOfFirst { it and 0xFFFFFF == rgb }
        if (index >= 0) {
            val next = palette.getOrNull(if (lighten) index + 1 else index - 1) ?: return color
            return (color and 0xFF000000.toInt()) or (next and 0xFFFFFF)
        }
        val hsv = toHsv(color)
        val warm = 60f
        val cool = 240f
        val target = if (lighten) warm else cool
        val diff = ((target - hsv[0] + 540f) % 360f) - 180f
        if (hsv[1] > .05f) hsv[0] = (hsv[0] + diff.coerceIn(-SHIFT, SHIFT) + 360f) % 360f
        hsv[2] = (hsv[2] + if (lighten) STEP else -STEP).coerceIn(0f, 1f)
        if (lighten) hsv[1] = (hsv[1] - STEP / 2f).coerceIn(0f, 1f) else hsv[1] = (hsv[1] + STEP / 2f).coerceIn(0f, 1f)
        return fromHsv(color ushr 24, hsv)
    }

    /** Hue (0–360), saturation and value (0–1) of an ARGB colour. */
    fun toHsv(color: Int): FloatArray {
        val r = (color shr 16 and 255) / 255f; val g = (color shr 8 and 255) / 255f; val b = (color and 255) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return floatArrayOf((h + 360f) % 360f, if (max == 0f) 0f else d / max, max)
    }

    fun fromHsv(alpha: Int, hsv: FloatArray): Int {
        val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
        val c = v * s
        val x = c * (1 - kotlin.math.abs((h / 60f) % 2f - 1))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun byte(f: Float) = ((f + m) * 255f).let { kotlin.math.round(it).toInt() }.coerceIn(0, 255)
        return (alpha shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    /** Five shades around [color]: two darker, the colour, two lighter, hue-shifted like hand shading. */
    fun ramp(color: Int): List<Int> {
        val base = color or (0xFF shl 24)
        val dark1 = shade(base, emptyList(), lighten = false)
        val light1 = shade(base, emptyList(), lighten = true)
        return listOf(shade(dark1, emptyList(), lighten = false), dark1, base, light1, shade(light1, emptyList(), lighten = true))
    }

    private const val STEP = .12f
    private const val SHIFT = 8f
}
