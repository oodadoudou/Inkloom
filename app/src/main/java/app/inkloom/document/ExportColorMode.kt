package app.inkloom.document

/** The colour of a flat image export: as drawn, grey, or 1-bit black and white for manga print. */
enum class ExportColorMode { COLOR, GRAYSCALE, MONOCHROME }

/** Converts straight ARGB rows to an [ExportColorMode] after compositing, as CSP's export colour setting. */
object ExportColorConversion {
    /** Monochrome threshold: luma and alpha at or above half become white and opaque. */
    const val THRESHOLD = 128

    /** Rec. 709 luma of a straight ARGB pixel, 0–255, on its encoded sRGB values. */
    fun luma(argb: Int): Int {
        val r = argb ushr 16 and 255; val g = argb ushr 8 and 255; val b = argb and 255
        return (2126 * r + 7152 * g + 722 * b + 5000) / 10000
    }

    /** One straight ARGB pixel in [mode]. Monochrome is pure black or white, opaque or fully transparent. */
    fun convert(argb: Int, mode: ExportColorMode): Int = when (mode) {
        ExportColorMode.COLOR -> argb
        ExportColorMode.GRAYSCALE -> { val l = luma(argb); (argb and 0xff000000.toInt()) or (l shl 16) or (l shl 8) or l }
        ExportColorMode.MONOCHROME -> when {
            argb ushr 24 < THRESHOLD -> 0
            luma(argb) >= THRESHOLD -> -1
            else -> 0xff000000.toInt()
        }
    }

    /** Converts the first [count] pixels of a reusable row buffer in place. */
    fun applyTo(row: IntArray, mode: ExportColorMode, count: Int = row.size) {
        if (mode == ExportColorMode.COLOR) return
        for (x in 0 until count) row[x] = convert(row[x], mode)
    }
}
