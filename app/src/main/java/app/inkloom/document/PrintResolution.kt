package app.inkloom.document

import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** PDF export settings: resolution and output colour. */
data class PdfExportOptions(val dpi: Int = PrintResolution.DEFAULT_DPI, val colorMode: ExportColorMode = ExportColorMode.COLOR,
                            val monochrome: MonochromeOptions = MonochromeOptions(),
                            /** CSP's PDF Page layout and Compression. */
                            val layout: PdfPageLayout = PdfPageLayout.SINGLE_PAGE,
                            val compression: PdfCompression = PdfCompression.ZIP,
                            val output: PageOutputOptions = PageOutputOptions(),
                            val marks: ComicMarks = ComicMarks.NONE) {
    init { require(dpi in PrintResolution.MIN_DPI..PrintResolution.MAX_DPI) { "PDF resolution must be ${PrintResolution.MIN_DPI}–${PrintResolution.MAX_DPI} dpi" } }
}

/**
 * Print size of a page: its physical size from its own dpi, and its pixels at a chosen output dpi.
 * Pixels stay within the export raster budget; a page too large for the chosen dpi is printed at
 * a lower effective dpi and keeps its physical size.
 */
object PrintResolution {
    val CHOICES = listOf(150, 300, 600)
    const val DEFAULT_DPI = 300
    const val MIN_DPI = 36
    const val MAX_DPI = 1200
    const val MAX_SIDE = 8192
    const val MAX_PIXELS = 67_108_864L
    /** PDF's own page limit, 200 inches. */
    const val MAX_POINTS = 14_400
    /** Pixels in one PDF raster strip: about 32 MB of bitmap. */
    const val STRIP_PIXELS = 8_388_608
    private const val FALLBACK_PAGE_DPI = 300f

    /** A page's output pixels and its PDF size in points (1/72 inch). */
    data class Size(val width: Int, val height: Int, val widthPoints: Int, val heightPoints: Int)

    /**
     * [visibleWidth] × [visibleHeight] page pixels authored at [pageDpi], output at [targetDpi].
     * Pixel art scales by a whole number, so every pixel stays square and sharp.
     */
    fun of(visibleWidth: Float, visibleHeight: Float, pageDpi: Float, targetDpi: Int, pixelArt: Boolean = false): Size {
        require(visibleWidth.isFinite() && visibleHeight.isFinite() && visibleWidth > 0f && visibleHeight > 0f) { "The visible page has invalid dimensions" }
        require(targetDpi in MIN_DPI..MAX_DPI) { "Resolution must be $MIN_DPI–$MAX_DPI dpi" }
        val dpi = pageDpi.takeIf { it.isFinite() && it > 0f } ?: FALLBACK_PAGE_DPI
        val points = { pixels: Float -> (pixels / dpi * 72f).roundToInt().coerceIn(1, MAX_POINTS) }
        val wanted = targetDpi / dpi
        val scale = if (pixelArt) maxOf(1, wanted.roundToInt()).toFloat() else wanted
        val width = visibleWidth * scale; val height = visibleHeight * scale
        val fit = minOf(1.0, MAX_SIDE / width.toDouble(), MAX_SIDE / height.toDouble(), sqrt(MAX_PIXELS / (width.toDouble() * height)))
        val (w, h) = if (fit >= 1.0) width.roundToInt() to height.roundToInt()
            else if (pixelArt) {
                // Largest whole-number scale that still fits.
                val whole = maxOf(1, floor(scale * fit).toInt()).toFloat()
                (visibleWidth * whole).roundToInt() to (visibleHeight * whole).roundToInt()
            } else floor(width * fit).toInt() to floor(height * fit).toInt()
        return Size(w.coerceIn(1, MAX_SIDE), h.coerceIn(1, MAX_SIDE), points(visibleWidth), points(visibleHeight))
    }

    /** Rows per PDF raster strip for a [width]-pixel page, so a strip stays near [STRIP_PIXELS]. */
    fun stripRows(width: Int, height: Int): Int {
        require(width > 0 && height > 0)
        return (STRIP_PIXELS / width).coerceAtLeast(64).coerceAtMost(height)
    }
}

/** CSP's PDF Page layout: how a reader opens the pages. */
enum class PdfPageLayout(val name_: String) { SINGLE_PAGE("SinglePage"), SINGLE_PAGE_CONTINUOUS("OneColumn"), TWO_UP("TwoPageRight"), TWO_UP_CONTINUOUS("TwoColumnRight") }

/** CSP's PDF Compression: lossless ZIP, or JPEG at four qualities. */
enum class PdfCompression(val jpegQuality: Int?) { ZIP(null), JPEG_HIGHEST(100), JPEG_HIGH(90), JPEG_MEDIUM(75), JPEG_LOW(50) }
