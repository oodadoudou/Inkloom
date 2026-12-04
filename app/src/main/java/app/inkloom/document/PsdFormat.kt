package app.inkloom.document

import java.io.DataOutputStream

/** Photoshop colour modes Inkloom writes, with their header numbers and colour channel counts. */
enum class PsdColorMode(val code: Int, val colorChannels: Int) { BITMAP(0, 1), GRAYSCALE(1, 1), RGB(3, 3), CMYK(4, 4) }

/**
 * A Photoshop file layout: PSD (version 1) or PSB (version 2, the large document format), [depth]
 * bits per channel and a colour mode. Bitmap is 1 bit and flat, as in Photoshop, which keeps no
 * layers in that mode.
 */
data class PsdFormat(val large: Boolean = false, val depth: Int = 8, val mode: PsdColorMode = PsdColorMode.RGB) {
    init {
        require(if (mode == PsdColorMode.BITMAP) depth == 1 else depth == 8 || depth == 16) { "PSD $mode cannot be $depth-bit" }
    }

    val version: Int get() = if (large) 2 else 1
    /** Photoshop's side limit: 30 000 px in PSD, 300 000 px in PSB. */
    val maxSide: Int get() = if (large) PSB_MAX_SIDE else PSD_MAX_SIDE
    val bytesPerSample: Int get() = if (depth == 16) 2 else 1
    /** Bytes in one channel row: bitmap packs eight pixels a byte. */
    fun rowBytes(width: Int): Int = if (depth == 1) (width + 7) / 8 else width * bytesPerSample
    /** Bytes of one RLE row count: 2 in PSD, 4 in PSB. */
    val rowCountBytes: Int get() = if (large) 4 else 2

    /** Section, layer info and channel lengths are 8 bytes in PSB, 4 in PSD. */
    fun writeLength(out: DataOutputStream, value: Long) {
        require(value >= 0)
        if (large) out.writeLong(value) else {
            require(value <= Int.MAX_VALUE) { "PSD data exceeds 2 GB; export as PSB" }
            out.writeInt(value.toInt())
        }
    }

    fun writeRowCount(out: DataOutputStream, count: Int) = if (large) out.writeInt(count) else out.writeShort(count)

    companion object {
        const val PSD_MAX_SIDE = 30_000
        const val PSB_MAX_SIDE = 300_000

        /** The layout an export writes: PSB or PSD, the output colour and the bit depth. */
        fun of(format: RasterFileFormat, color: ExportColorMode, deep: Boolean): PsdFormat {
            require(format == RasterFileFormat.PSD || format == RasterFileFormat.PSB)
            val mode = when (color) {
                ExportColorMode.COLOR, ExportColorMode.AUTO -> PsdColorMode.RGB
                ExportColorMode.CMYK -> PsdColorMode.CMYK
                ExportColorMode.GRAYSCALE -> PsdColorMode.GRAYSCALE
                ExportColorMode.MONOCHROME -> PsdColorMode.BITMAP
            }
            val depth = if (mode == PsdColorMode.BITMAP) 1 else if (deep) 16 else 8
            return PsdFormat(format == RasterFileFormat.PSB, depth, mode)
        }
    }
}

/** Straight pixel rows a PSD layer or merged image is written from. */
sealed interface PsdRows {
    /** 8-bit straight ARGB, one Int a pixel. */
    class Argb8(val fill: (Int, IntArray) -> Unit) : PsdRows
    /** 16-bit straight encoded samples R, G, B, A per pixel, each 0–65535 held in a Short. */
    class Rgba16(val fill: (Int, ShortArray) -> Unit) : PsdRows
    /** CMYK: C, M, Y, K as ink (0 none, 255 full) then alpha, five bytes a pixel. */
    class Cmyka8(val fill: (Int, ByteArray) -> Unit) : PsdRows
}

/** Photoshop's resolution resource (ID 1005): [dpi] across and down, shown in inches. */
internal object PsdResolution {
    const val ID = 0x03ED

    fun resource(dpi: Float): ByteArray {
        require(dpi.isFinite() && dpi > 0f)
        val bytes = java.io.ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write("8BIM".toByteArray(Charsets.US_ASCII)); out.writeShort(ID); out.writeShort(0) // empty, padded name
            out.writeInt(16)
            val fixed = (dpi.toDouble() * 65536).toLong().coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            repeat(2) { out.writeInt(fixed); out.writeShort(1); out.writeShort(1) }
        }
        return bytes.toByteArray()
    }
}
