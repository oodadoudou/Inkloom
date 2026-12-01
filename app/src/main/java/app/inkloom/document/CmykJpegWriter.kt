package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * A CMYK JPEG as Photoshop writes one: four full-resolution components stored inverted (255 is no
 * ink), an Adobe APP14 marker with no colour transform, baseline Huffman coding with the standard
 * tables, and the printer profile in APP2. Android's encoder writes RGB only.
 */
object CmykJpegWriter {
    private val ZIGZAG = intArrayOf(0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21,
        28, 35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63)
    private val LUMA_QUANT = intArrayOf(16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55, 14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29,
        51, 87, 80, 62, 18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92, 49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99)
    private val DC_BITS = intArrayOf(0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0)
    private val DC_VALUES = IntArray(12) { it }
    private val AC_BITS = intArrayOf(0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d)
    private val AC_VALUES = intArrayOf(0x01, 0x02, 0x03, 0x00, 0x04, 0x11, 0x05, 0x12, 0x21, 0x31, 0x41, 0x06, 0x13, 0x51, 0x61, 0x07, 0x22, 0x71,
        0x14, 0x32, 0x81, 0x91, 0xa1, 0x08, 0x23, 0x42, 0xb1, 0xc1, 0x15, 0x52, 0xd1, 0xf0, 0x24, 0x33, 0x62, 0x72, 0x82, 0x09, 0x0a, 0x16, 0x17,
        0x18, 0x19, 0x1a, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2a, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49,
        0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78,
        0x79, 0x7a, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x89, 0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9a, 0xa2, 0xa3, 0xa4, 0xa5,
        0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3, 0xc4, 0xc5, 0xc6, 0xc7, 0xc8, 0xc9, 0xca,
        0xd2, 0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda, 0xe1, 0xe2, 0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea, 0xf1, 0xf2, 0xf3, 0xf4,
        0xf5, 0xf6, 0xf7, 0xf8, 0xf9, 0xfa)
    private val COSINES = Array(8) { x -> DoubleArray(8) { u -> cos((2 * x + 1) * u * PI / 16) } }

    private class Huffman(bits: IntArray, values: IntArray) {
        val codes = IntArray(256); val sizes = IntArray(256)
        init {
            var code = 0; var k = 0
            for (length in 1..16) {
                repeat(bits[length - 1]) { val v = values[k++]; codes[v] = code; sizes[v] = length; code++ }
                code = code shl 1
            }
        }
    }

    private class Bits(private val out: OutputStream) {
        private var buffer = 0; private var count = 0
        fun write(code: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                buffer = (buffer shl 1) or ((code ushr i) and 1); count++
                if (count == 8) { out.write(buffer); if (buffer == 0xFF) out.write(0); buffer = 0; count = 0 }
            }
        }
        fun flush() { if (count > 0) write(0x7F, 8 - count) }
    }

    /**
     * Writes a [width] × [height] CMYK JPEG; [row] fills four ink bytes a pixel (0 no ink, 255
     * full) for row y. [profile] is embedded when given.
     */
    fun write(output: OutputStream, width: Int, height: Int, quality: Int, dpi: Float, profile: ByteArray?, row: (Int, ByteArray) -> Unit) {
        require(width in 1..65535 && height in 1..65535)
        val q = quality.coerceIn(1, 100)
        val scale = if (q < 50) 5000 / q else 200 - q * 2
        val quant = IntArray(64) { ((LUMA_QUANT[it] * scale + 50) / 100).coerceIn(1, 255) }
        val dc = Huffman(DC_BITS, DC_VALUES); val ac = Huffman(AC_BITS, AC_VALUES)
        val header = ByteArrayOutputStream()
        fun marker(code: Int, body: ByteArray) { header.write(0xFF); header.write(code); header.write((body.size + 2) ushr 8); header.write((body.size + 2) and 0xFF); header.write(body) }
        header.write(0xFF); header.write(0xD8)
        val density = dpi.roundToInt().coerceIn(1, 65535)
        marker(0xE0, "JFIF\u0000".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(1, 1, 1, (density ushr 8).toByte(), density.toByte(), (density ushr 8).toByte(), density.toByte(), 0, 0))
        // Adobe APP14: version 100, no flags, transform 0 (stored as CMYK, inverted).
        marker(0xEE, "Adobe".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 100, 0, 0, 0, 0, 0))
        marker(0xDB, byteArrayOf(0) + ByteArray(64) { quant[ZIGZAG[it]].toByte() })
        marker(0xC0, byteArrayOf(8, (height ushr 8).toByte(), height.toByte(), (width ushr 8).toByte(), width.toByte(), 4) +
            (1..4).flatMap { listOf(it.toByte(), 0x11, 0) }.toByteArray())
        marker(0xC4, byteArrayOf(0x00) + DC_BITS.map { it.toByte() } + DC_VALUES.map { it.toByte() })
        marker(0xC4, byteArrayOf(0x10) + AC_BITS.map { it.toByte() } + AC_VALUES.map { it.toByte() })
        marker(0xDA, byteArrayOf(4) + (1..4).flatMap { listOf(it.toByte(), 0x00) }.toByteArray() + byteArrayOf(0, 63, 0))
        val start = header.toByteArray()
        output.write(if (profile != null) JpegIcc.embed(start + byteArrayOf(0xFF.toByte(), 0xD9.toByte()), profile).let { it.copyOf(it.size - 2) } else start)
        val bits = Bits(output)
        val previous = IntArray(4)
        val stripe = Array(8) { ByteArray(width * 4) }
        val block = DoubleArray(64); val rowPass = DoubleArray(64); val coefficients = IntArray(64)
        for (top in 0 until height step 8) {
            for (r in 0 until 8) row(minOf(top + r, height - 1), stripe[r])
            for (left in 0 until width step 8) for (component in 0 until 4) {
                for (y in 0 until 8) for (x in 0 until 8) {
                    val sx = minOf(left + x, width - 1)
                    // Stored inverted: 255 is no ink, as Photoshop writes CMYK JPEGs.
                    block[y * 8 + x] = (255 - (stripe[y][sx * 4 + component].toInt() and 0xFF)) - 128.0
                }
                // Separable DCT: along each row, then down each column.
                for (y in 0 until 8) for (u in 0 until 8) {
                    var sum = 0.0
                    for (x in 0 until 8) sum += block[y * 8 + x] * COSINES[x][u]
                    rowPass[y * 8 + u] = sum
                }
                for (v in 0 until 8) for (u in 0 until 8) {
                    var sum = 0.0
                    for (y in 0 until 8) sum += rowPass[y * 8 + u] * COSINES[y][v]
                    val cu = if (u == 0) 1 / Math.sqrt(2.0) else 1.0; val cv = if (v == 0) 1 / Math.sqrt(2.0) else 1.0
                    coefficients[v * 8 + u] = (sum * cu * cv / 4 / quant[v * 8 + u]).roundToInt()
                }
                val difference = coefficients[0] - previous[component]; previous[component] = coefficients[0]
                encode(bits, difference, dc, 0)
                var zeros = 0
                for (i in 1 until 64) {
                    val value = coefficients[ZIGZAG[i]]
                    if (value == 0) { zeros++; continue }
                    while (zeros > 15) { bits.write(ac.codes[0xF0], ac.sizes[0xF0]); zeros -= 16 }
                    encode(bits, value, ac, zeros); zeros = 0
                }
                if (zeros > 0) bits.write(ac.codes[0], ac.sizes[0])
            }
        }
        bits.flush()
        output.write(0xFF); output.write(0xD9)
    }

    private fun encode(bits: Bits, value: Int, table: Huffman, run: Int) {
        val magnitude = if (value < 0) -value else value
        var size = 0; while (magnitude ushr size != 0) size++
        val symbol = (run shl 4) or size
        bits.write(table.codes[symbol], table.sizes[symbol])
        if (size > 0) bits.write(if (value < 0) value - 1 + (1 shl size) else value, size)
    }
}
