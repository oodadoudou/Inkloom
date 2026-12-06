package app.inkloom.document.clip

import app.inkloom.document.StreamingPng
import java.io.ByteArrayOutputStream

/**
 * `CanvasPreview` (§3.8): this PNG shows first when a file opens, so it must be the
 * written picture. The size rule (halve, rounding down, until the long side is at most 2048 px)
 * is the format notes', measured on sample .clip files; the 1000 px template keeps its full size.
 */
object ClipPreview {
    const val MAX_SIDE = 2048
    private const val STRIP = 64

    fun size(width: Int, height: Int): Pair<Int, Int> {
        var w = width; var h = height
        while (maxOf(w, h) > MAX_SIDE) { w = maxOf(1, w / 2); h = maxOf(1, h / 2) }
        return w to h
    }

    /** The PNG of [source] over [paperArgb] (0 for none), straight RGBA. */
    fun png(width: Int, height: Int, dpi: Float, source: ClipArgbSource, paperArgb: Int): ByteArray {
        val strip = IntArray(STRIP * width)
        var stripTop = -STRIP
        val out = ByteArrayOutputStream()
        StreamingPng.write(out, width, height, dpi.coerceIn(1f, 10_000f)) { y, row ->
            if (y >= stripTop + STRIP) { stripTop = y; source.readRows(y, minOf(STRIP, height - y), width, strip) }
            val base = (y - stripTop) * width
            for (x in 0 until width) row[x] = straight(over(strip[base + x], paperArgb))
        }
        return out.toByteArray()
    }

    /** Premultiplied [top] over premultiplied [bottom]. */
    fun over(top: Int, bottom: Int): Int {
        val a = top ushr 24
        if (a == 255 || bottom == 0) return top
        if (a == 0) return bottom
        val k = 255 - a
        fun c(shift: Int) = minOf(255, (top ushr shift and 255) + ((bottom ushr shift and 255) * k + 127) / 255)
        return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    fun straight(p: Int): Int {
        val a = p ushr 24
        if (a == 0) return 0
        if (a == 255) return p
        fun c(shift: Int) = minOf(255, ((p ushr shift and 255) * 255 + a / 2) / a)
        return (a shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }
}
