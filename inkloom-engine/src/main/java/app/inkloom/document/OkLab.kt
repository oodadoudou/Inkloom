package app.inkloom.document

/**
 * Linear sRGB to and from OKLab (Björn Ottosson, 2020), whose lightness, a and b keep to what the
 * eye sees. The cone responses are shared with [ColorMix]'s perceptual mixing.
 */
object OkLab {
    fun coneL(r: Float, g: Float, b: Float) = .4122214708f * r + .5363325363f * g + .0514459929f * b
    fun coneM(r: Float, g: Float, b: Float) = .2119034982f * r + .6806995451f * g + .1073969566f * b
    fun coneS(r: Float, g: Float, b: Float) = .0883024619f * r + .2817188376f * g + .6299787005f * b
    fun red(l: Float, m: Float, s: Float) = 4.0767416621f * l - 3.3077115913f * m + .2309699292f * s
    fun green(l: Float, m: Float, s: Float) = -1.2684380046f * l + 2.6097574011f * m - .3413193965f * s
    fun blue(l: Float, m: Float, s: Float) = -.0041960863f * l - .7034186147f * m + 1.7076147010f * s

    /** Linear RGB to lightness, a and b in [out]. */
    fun fromLinear(r: Float, g: Float, b: Float, out: FloatArray) {
        val l = Math.cbrt(coneL(r, g, b).toDouble()).toFloat()
        val m = Math.cbrt(coneM(r, g, b).toDouble()).toFloat()
        val s = Math.cbrt(coneS(r, g, b).toDouble()).toFloat()
        out[0] = .2104542553f * l + .7936177850f * m - .0040720468f * s
        out[1] = 1.9779984951f * l - 2.4285922050f * m + .4505937099f * s
        out[2] = .0259040371f * l + .7827717662f * m - .8086757660f * s
    }

    fun toLinear(lightness: Float, a: Float, b: Float, out: FloatArray) {
        val l = lightness + .3963377774f * a + .2158037573f * b
        val m = lightness - .1055613458f * a - .0638541728f * b
        val s = lightness - .0894841775f * a - 1.2914855480f * b
        val l3 = l * l * l; val m3 = m * m * m; val s3 = s * s * s
        out[0] = red(l3, m3, s3); out[1] = green(l3, m3, s3); out[2] = blue(l3, m3, s3)
    }

    /**
     * [toLinear] for a colour the screen can show: one outside sRGB keeps its lightness and hue
     * and loses only as much colourfulness as it must.
     */
    fun toDisplayable(lightness: Float, a: Float, b: Float, out: FloatArray) {
        val share = displayableShare(lightness, a, b, out)
        if (share >= 1f) return
        toLinear(lightness, a * share, b * share, out)
        for (i in 0..2) out[i] = out[i].coerceIn(0f, 1f)
    }

    /** The part of a and b, 0..1, that the screen can show at [lightness]; 1 leaves the colour itself in [out], which is otherwise scratch. */
    fun displayableShare(lightness: Float, a: Float, b: Float, out: FloatArray): Float {
        toLinear(lightness, a, b, out)
        if (displayable(out)) return 1f
        var inside = 0f; var outside = 1f
        repeat(GAMUT_STEPS) {
            val middle = (inside + outside) / 2f
            toLinear(lightness, a * middle, b * middle, out)
            if (displayable(out)) inside = middle else outside = middle
        }
        return inside
    }

    private fun displayable(rgb: FloatArray) = rgb[0] in RANGE && rgb[1] in RANGE && rgb[2] in RANGE

    private val RANGE = -1e-4f..1.0001f
    private const val GAMUT_STEPS = 10
}
