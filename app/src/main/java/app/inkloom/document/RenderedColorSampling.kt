package app.inkloom.document

object RenderedColorSampling {
    /** A transparent hit has no drawing color; keep the selected swatch unchanged. */
    fun pick(argb: Int): Int? = argb.takeIf { (it ushr 24) != 0 }

    /** CSP's Average color: the mean of [pixels] (unpremultiplied ARGB), each colour weighed by its alpha. */
    fun average(pixels: IntArray): Int {
        if (pixels.isEmpty()) return 0
        var a = 0L; var r = 0L; var g = 0L; var b = 0L
        pixels.forEach { c -> val alpha = (c ushr 24).toLong(); a += alpha; r += alpha * (c shr 16 and 255); g += alpha * (c shr 8 and 255); b += alpha * (c and 255) }
        if (a == 0L) return 0
        val alpha = (a + pixels.size / 2) / pixels.size
        return (alpha.toInt() shl 24) or (((r + a / 2) / a).toInt() shl 16) or (((g + a / 2) / a).toInt() shl 8) or ((b + a / 2) / a).toInt()
    }
}
