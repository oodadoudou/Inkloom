package app.inkloom.document

/**
 * Turns straight pixel rows into PSD channel rows of a [format]: RGB or grey, 8 or 16 bits, big
 * endian. One row buffer of each kind is reused.
 */
internal class PsdSamples(private val width: Int, private val format: PsdFormat) {
    private val argb = IntArray(width)
    private val wide = ShortArray(width * 4)
    private val inks = ByteArray(width * 5)

    /** Colour channels of the mode, then alpha: R, G, B, A or Gray, A. */
    val channelCount: Int get() = format.mode.colorChannels + 1

    /**
     * Reads row [y] of [rows] into [planes]: the colour channels in order, alpha at [alphaIndex]
     * (first for a layer record, last for the merged image).
     */
    fun fill(rows: PsdRows, y: Int, planes: Array<ByteArray>, alphaIndex: Int) {
        when (rows) {
            is PsdRows.Argb8 -> rows.fill(y, argb)
            is PsdRows.Rgba16 -> rows.fill(y, wide)
            is PsdRows.Cmyka8 -> rows.fill(y, inks)
        }
        val colors = format.mode.colorChannels
        for (x in 0 until width) {
            for (c in 0 until colors) {
                val plane = if (c >= alphaIndex) c + 1 else c
                put(planes[plane], x, color(rows, x, c))
            }
            put(planes[alphaIndex], x, alpha(rows, x))
        }
    }

    private fun color(rows: PsdRows, x: Int, channel: Int): Int {
        val deep = format.depth == 16
        if (rows is PsdRows.Cmyka8) {
            // Photoshop keeps CMYK as 255 for no ink.
            val v = 255 - (inks[x * 5 + channel].toInt() and 255)
            return if (deep) v * 257 else v
        }
        return if (rows is PsdRows.Argb8) {
            val p = argb[x]
            val v = if (format.mode == PsdColorMode.GRAYSCALE) ExportColorConversion.luma(p) else p ushr (16 - 8 * channel) and 255
            if (deep) v * 257 else v
        } else {
            val v = if (format.mode == PsdColorMode.GRAYSCALE) luma16(x) else wide[x * 4 + channel].toInt() and 0xffff
            if (deep) v else to8(v)
        }
    }

    private fun alpha(rows: PsdRows, x: Int): Int = if (rows is PsdRows.Cmyka8) {
        val a = inks[x * 5 + 4].toInt() and 255
        if (format.depth == 16) a * 257 else a
    } else if (rows is PsdRows.Argb8) {
        val a = argb[x] ushr 24
        if (format.depth == 16) a * 257 else a
    } else {
        val a = wide[x * 4 + 3].toInt() and 0xffff
        if (format.depth == 16) a else to8(a)
    }

    private fun luma16(x: Int): Int {
        val r = wide[x * 4].toLong() and 0xffff; val g = wide[x * 4 + 1].toLong() and 0xffff; val b = wide[x * 4 + 2].toLong() and 0xffff
        return ((2126 * r + 7152 * g + 722 * b + 5000) / 10000).toInt()
    }

    private fun put(plane: ByteArray, x: Int, value: Int) {
        if (format.depth == 16) { plane[x * 2] = (value ushr 8).toByte(); plane[x * 2 + 1] = value.toByte() }
        else plane[x] = value.toByte()
    }

    companion object {
        /** A 16-bit sample rounded to 8 bits; the inverse of × 257. */
        fun to8(value: Int): Int = (value * 255 + 32767) / 65535

        /** A mask row of 8-bit values as channel bytes of [depth]. */
        fun maskRow(source: ByteArray, target: ByteArray, width: Int, depth: Int) {
            if (depth != 16) { source.copyInto(target, 0, 0, width); return }
            for (x in 0 until width) { target[x * 2] = source[x]; target[x * 2 + 1] = source[x] }
        }
    }
}
