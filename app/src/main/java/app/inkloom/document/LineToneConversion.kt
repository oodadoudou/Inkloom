package app.inkloom.document

import app.inkloom.engine.v5.tools.LineExtractionParameters

/**
 * CSP Layer > LT conversion settings. The lines come from [lines]; [toneLevels] shading levels
 * (0 for lines only, up to [MAX_TONE_LEVELS]) become tone layers whose screens use the tone
 * layer's frequency, angle and dot settings.
 */
data class LineToneSettings(
    val lines: LineExtractionParameters = LineExtractionParameters(),
    val toneLevels: Int = 2,
    val tone: LayerGenerator.Tone = LayerGenerator.Tone(),
    /** Convert what is shown on the page instead of the chosen layer. */
    val visibleImage: Boolean = false,
) {
    init { require(toneLevels in 0..MAX_TONE_LEVELS) { "LT conversion makes up to $MAX_TONE_LEVELS tone layers" } }

    companion object { const val MAX_TONE_LEVELS = 3 }
}

/** Names of the layers LT conversion creates, in the user's language. */
data class LineToneNames(val folder: String = "LT conversion", val lines: String = "Lines", val tone: String = "Tone")

/**
 * Brightness levels of LT conversion. The brightness range is cut into `levels + 1` equal bands;
 * band 0 is the darkest, and the lightest band stays paper white with no tone.
 */
object ToneLevels {
    /** The tone band of [brightness] (0 black, 1 white), or null for the paper band. */
    fun band(brightness: Float, levels: Int): Int? {
        if (levels <= 0) return null
        val band = (brightness.coerceIn(0f, 1f) * (levels + 1)).toInt().coerceAtMost(levels)
        return band.takeIf { it < levels }
    }

    /** Dot coverage of a band: the mean darkness of the brightness it covers. */
    fun density(band: Int, levels: Int): Float {
        require(levels > 0 && band in 0 until levels) { "Band $band is not a tone band of $levels levels" }
        return 1f - (band + .5f) / (levels + 1)
    }

    /** For each tone band, an alpha mask (255 inside the band) over [brightness]. */
    fun bandMasks(brightness: FloatArray, levels: Int): List<ByteArray> {
        val masks = List(levels.coerceAtLeast(0)) { ByteArray(brightness.size) }
        brightness.forEachIndexed { i, value -> band(value, levels)?.let { masks[it][i] = 0xFF.toByte() } }
        return masks
    }
}
