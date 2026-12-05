package app.inkloom.document

/** CSP's Print size: the page's own size, a percentage of it, or fitted to the paper. */
enum class PrintSize { ACTUAL, SCALED, FIT }

/**
 * CSP's File > Print settings that make sense on Android: print size, the output range and marks
 * as the PDF export has them, and the output colour. The paper itself is the print service's choice.
 */
data class PrintSettings(
    val size: PrintSize = PrintSize.ACTUAL,
    val scalePercent: Int = 100,
    val pdf: PdfExportOptions = PdfExportOptions(),
)

/** Where a page goes on the paper, in points. */
data class PrintBox(val left: Float, val top: Float, val width: Float, val height: Float)

object PrintLayout {
    /**
     * A [pageWidth] by [pageHeight] point page on [paperWidth] by [paperHeight] point paper: actual size or
     * [scalePercent] of it centred (parts past the paper are cut off, as on paper), or as large as fits.
     */
    fun place(pageWidth: Float, pageHeight: Float, paperWidth: Float, paperHeight: Float, size: PrintSize, scalePercent: Int = 100): PrintBox {
        require(pageWidth > 0f && pageHeight > 0f && paperWidth > 0f && paperHeight > 0f) { "Page and paper need a size" }
        val scale = when (size) {
            PrintSize.ACTUAL -> 1f
            PrintSize.SCALED -> scalePercent.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT) / 100f
            PrintSize.FIT -> minOf(paperWidth / pageWidth, paperHeight / pageHeight)
        }
        val width = pageWidth * scale; val height = pageHeight * scale
        return PrintBox((paperWidth - width) / 2f, (paperHeight - height) / 2f, width, height)
    }

    const val MIN_SCALE_PERCENT = 10
    const val MAX_SCALE_PERCENT = 400
}
