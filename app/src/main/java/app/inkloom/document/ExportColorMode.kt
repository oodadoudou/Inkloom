package app.inkloom.document

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The colour of an export: as drawn, grey, or 1-bit black and white for manga print. */
enum class ExportColorMode {
    COLOR, GRAYSCALE, MONOCHROME,
    /** CSP's Auto detect appropriate color depth: the layers' expression colours decide. */
    AUTO,
    /** CSP's CMYK Color: JPEG, TIFF, PSD and PSB through the CMYK profile. */
    CMYK;

    companion object {
        /** The formats CSP writes CMYK in. */
        val CMYK_FORMATS = setOf(RasterFileFormat.JPEG, RasterFileFormat.TIFF, RasterFileFormat.PSD, RasterFileFormat.PSB)

        /**
         * CSP's Auto detect: monochrome when every shown drawing layer is monochrome, gray when
         * none is in colour, otherwise colour.
         */
        fun auto(page: InkPage): ExportColorMode {
            val drawn = page.layers.filter { it.visible && it.isPaintSurfaceLayer() }
            if (drawn.isEmpty()) return COLOR
            val modes = drawn.map { it.expressionColor?.mode }
            return when {
                modes.all { it == LayerExpressionMode.MONOCHROME } -> MONOCHROME
                modes.none { it == null } -> GRAYSCALE
                else -> COLOR
            }
        }
    }
}

/**
 * How monochrome output turns shades into black and white, as CSP's export colour settings: ink
 * where the luma is below [threshold], or, with [toneLines], every shade as round halftone dots of
 * that many lines per inch on a screen turned [toneAngle] degrees.
 */
data class MonochromeOptions(val threshold: Int = ExportColorConversion.THRESHOLD, val toneLines: Int? = null, val toneAngle: Int = 45) {
    init {
        require(threshold in 1..255) { "Threshold must be 1–255" }
        require(toneLines == null || toneLines in TONE_LINES) { "Tone must be ${TONE_LINES.first}–${TONE_LINES.last} lines per inch" }
    }

    companion object {
        val TONE_LINES = 10..300
        /** Common manga screens, in lines per inch; null is a plain threshold. */
        val TONE_CHOICES: List<Int?> = listOf(null, 60, 85, 120)
    }
}

/** How a flat image stores its output colour. */
enum class ExportChannels {
    RGBA, GRAY, GRAY_ALPHA, BILEVEL;

    companion object {
        /** Grey and 1-bit files drop alpha when the paper is included, as print output is opaque. */
        fun of(mode: ExportColorMode, opaque: Boolean): ExportChannels = when (mode) {
            ExportColorMode.COLOR, ExportColorMode.AUTO, ExportColorMode.CMYK -> RGBA
            ExportColorMode.GRAYSCALE -> if (opaque) GRAY else GRAY_ALPHA
            ExportColorMode.MONOCHROME -> if (opaque) BILEVEL else GRAY_ALPHA
        }
    }
}

/** Converts straight ARGB rows to an [ExportColorMode] after compositing, as CSP's export colour setting. */
object ExportColorConversion {
    /** Default monochrome threshold: luma and alpha at or above half become white and opaque. */
    const val THRESHOLD = 128

    /** Rec. 709 luma of a straight ARGB pixel, 0–255, on its encoded sRGB values. */
    fun luma(argb: Int): Int {
        val r = argb ushr 16 and 255; val g = argb ushr 8 and 255; val b = argb and 255
        return (2126 * r + 7152 * g + 722 * b + 5000) / 10000
    }

    /** One straight ARGB pixel in [mode]. Monochrome is pure black or white, opaque or fully transparent. */
    fun convert(argb: Int, mode: ExportColorMode, threshold: Int = THRESHOLD): Int = when (mode) {
        ExportColorMode.COLOR, ExportColorMode.AUTO, ExportColorMode.CMYK -> argb
        ExportColorMode.GRAYSCALE -> { val l = luma(argb); (argb and 0xff000000.toInt()) or (l shl 16) or (l shl 8) or l }
        ExportColorMode.MONOCHROME -> when {
            argb ushr 24 < THRESHOLD -> 0
            luma(argb) >= threshold -> -1
            else -> BLACK
        }
    }

    /** Converts the first [count] pixels of a reusable row buffer in place. */
    fun applyTo(row: IntArray, mode: ExportColorMode, count: Int = row.size) = applyTo(row, 0, mode, MonochromeOptions(), 300f, count)

    /**
     * Converts row [y] of an image drawn at [dpi] in place. Halftone dots are placed on the
     * output pixels, so a tone keeps its screen at any size.
     */
    fun applyTo(row: IntArray, y: Int, mode: ExportColorMode, mono: MonochromeOptions, dpi: Float, count: Int = row.size) {
        if (mode == ExportColorMode.COLOR) return
        val lines = mono.toneLines
        if (mode != ExportColorMode.MONOCHROME || lines == null) { for (x in 0 until count) row[x] = convert(row[x], mode, mono.threshold); return }
        val screen = HalftoneScreen(dpi / lines, mono.toneAngle.toFloat())
        for (x in 0 until count) {
            val p = row[x]
            val darkness = 1f - luma(overWhite(p)) / 255f
            row[x] = when {
                screen.inked(x, y, darkness) -> BLACK
                p ushr 24 < THRESHOLD -> 0
                else -> -1
            }
        }
    }

    /** A straight pixel flattened over white paper. */
    fun overWhite(argb: Int): Int {
        val a = argb ushr 24
        fun over(c: Int) = (c * a + 255 * (255 - a) + 127) / 255
        return BLACK or (over(argb ushr 16 and 255) shl 16) or (over(argb ushr 8 and 255) shl 8) or over(argb and 255)
    }

    /** 1-bit ink: dark once flattened over white. */
    fun isDark(argb: Int): Boolean = luma(overWhite(argb)) < THRESHOLD

    private const val BLACK = 0xff000000.toInt()
}

/**
 * A round-dot halftone screen of [pitch] pixels a cell, turned [angle] degrees. Shades up to half
 * are black dots growing from each cell's centre; darker ones leave white dots at the corners, so
 * the inked share of a cell matches the darkness and solid black stays solid.
 */
class HalftoneScreen(private val pitch: Float, angle: Float) {
    private val c = cos(angle * PI.toFloat() / 180f)
    private val s = sin(angle * PI.toFloat() / 180f)

    init { require(pitch.isFinite() && pitch >= 1f) { "A tone cell must be at least one pixel" } }

    /** Whether the pixel at ([x], [y]) is ink for a shade of [darkness], 0 white to 1 black. */
    fun inked(x: Int, y: Int, darkness: Float): Boolean {
        if (darkness <= 0f) return false
        if (darkness >= 1f) return true
        val px = x + .5f; val py = y + .5f
        val u = (px * c + py * s) / pitch; val v = (-px * s + py * c) / pitch
        val fu = u - floor(u) - .5f; val fv = v - floor(v) - .5f
        return if (darkness <= .5f) PI.toFloat() * (fu * fu + fv * fv) <= darkness
        else {
            val gu = .5f - kotlin.math.abs(fu); val gv = .5f - kotlin.math.abs(fv)
            PI.toFloat() * (gu * gu + gv * gv) >= 1f - darkness
        }
    }
}
