package app.inkloom.document

import app.inkloom.engine.v5.surface.LinearRgba

/**
 * Linear rows to CMYK inks and alpha, five bytes a pixel, through [pipeline]'s CMYK profile. Colour
 * is converted on its own (as opaque) and the pixel keeps its transparency, as a CMYK layer does.
 */
internal class CmykRowConverter(private val pipeline: app.inkloom.color.IccColorPipeline) {
    private var colour = FloatArray(0)
    private var inks = ByteArray(0)

    /** [row]: straight linear R, G, B, A for [width] pixels. */
    fun fromStraight(row: FloatArray, width: Int, out: ByteArray) =
        convert(width, out) { x, target -> for (c in 0..2) target[x * 4 + c] = row[x * 4 + c]; row[x * 4 + 3] }

    /** [pixel]: premultiplied linear colour of pixel x. */
    fun fromPremultiplied(width: Int, out: ByteArray, pixel: (Int) -> LinearRgba) = convert(width, out) { x, target ->
        val p = pixel(x); val a = p.alpha.coerceIn(0f, 1f)
        target[x * 4] = if (a > 0f) p.red / a else 1f
        target[x * 4 + 1] = if (a > 0f) p.green / a else 1f
        target[x * 4 + 2] = if (a > 0f) p.blue / a else 1f
        a
    }

    private inline fun convert(width: Int, out: ByteArray, fill: (Int, FloatArray) -> Float) {
        if (colour.size != width * 4) { colour = FloatArray(width * 4); inks = ByteArray(width * 4) }
        val alpha = FloatArray(width)
        for (x in 0 until width) { alpha[x] = fill(x, colour).coerceIn(0f, 1f); colour[x * 4 + 3] = 1f }
        pipeline.convert(colour, cmyk = inks)
        for (x in 0 until width) {
            inks.copyInto(out, x * 5, x * 4, x * 4 + 4)
            out[x * 5 + 4] = (alpha[x] * 255f + .5f).toInt().toByte()
        }
    }
}
