package app.inkloom.document

import kotlin.math.PI
import kotlin.math.cos

/**
 * Reads a four-component (CMYK or YCCK) baseline JPEG as its inks, with the embedded ICC profile
 * (APP2), so it can be converted through that profile as CSP does. Android's decoder turns CMYK into
 * RGB without the profile. An Adobe APP14 marker means the components are stored inverted (255 is
 * no ink) and says whether they are YCCK. Progressive and other files return null.
 */
object CmykJpegReader {
    /** C, M, Y, K a pixel (0 none, 255 full) and the file's ICC profile, when it has one. */
    class Image(val width: Int, val height: Int, val inks: ByteArray, val profile: ByteArray?)

    private class Component(val id: Int, val h: Int, val v: Int, val table: Int) {
        var dcTable = 0; var acTable = 0; var previous = 0
        lateinit var plane: ByteArray; var stride = 0
    }

    private class Huffman(counts: IntArray, val values: IntArray) {
        val maxCode = IntArray(18) { -1 }; val offset = IntArray(17)
        init {
            var code = 0; var k = 0
            for (length in 1..16) {
                offset[length] = k - code
                code += counts[length - 1]; k += counts[length - 1]
                if (counts[length - 1] > 0) maxCode[length] = code - 1
                code = code shl 1
            }
            maxCode[17] = Int.MAX_VALUE
        }
    }

    /** True for a JPEG whose frame has four components. */
    fun isFourComponent(bytes: ByteArray): Boolean = runCatching { frameComponents(bytes) == 4 }.getOrDefault(false)

    fun read(bytes: ByteArray): Image? {
        require(bytes.size > 4 && u8(bytes, 0) == 0xFF && u8(bytes, 1) == 0xD8) { "Not a JPEG" }
        val quant = arrayOfNulls<IntArray>(4); val dc = arrayOfNulls<Huffman>(4); val ac = arrayOfNulls<Huffman>(4)
        val iccChunks = sortedMapOf<Int, ByteArray>()
        var adobe = false; var transform = -1
        var width = 0; var height = 0; var components = emptyList<Component>(); var restart = 0
        var p = 2
        while (p + 4 <= bytes.size) {
            if (u8(bytes, p) != 0xFF) { p++; continue }
            val marker = u8(bytes, p + 1)
            if (marker == 0xFF) { p++; continue }
            if (marker == 0xD9) break
            val length = u16(bytes, p + 2); val start = p + 4; val end = p + 2 + length
            require(length >= 2 && end <= bytes.size) { "Truncated JPEG" }
            when (marker) {
                0xE2 -> if (length > 16 && String(bytes, start, 12, Charsets.US_ASCII) == "ICC_PROFILE\u0000")
                    iccChunks[u8(bytes, start + 12)] = bytes.copyOfRange(start + 14, end)
                0xEE -> if (length >= 14 && String(bytes, start, 5, Charsets.US_ASCII) == "Adobe") { adobe = true; transform = u8(bytes, start + 11) }
                0xDB -> { var q = start; while (q < end) {
                    val precision = u8(bytes, q) shr 4; val id = u8(bytes, q) and 3; q++
                    quant[id] = IntArray(64) { if (precision == 0) u8(bytes, q + it) else u16(bytes, q + it * 2) }
                    q += if (precision == 0) 64 else 128
                } }
                0xC4 -> { var q = start; while (q < end) {
                    val kind = u8(bytes, q) shr 4; val id = u8(bytes, q) and 3
                    val counts = IntArray(16) { u8(bytes, q + 1 + it) }; val total = counts.sum()
                    val table = Huffman(counts, IntArray(total) { u8(bytes, q + 17 + it) })
                    if (kind == 0) dc[id] = table else ac[id] = table
                    q += 17 + total
                } }
                0xC0, 0xC1 -> {
                    require(u8(bytes, start) == 8) { "Only 8-bit JPEGs" }
                    height = u16(bytes, start + 1); width = u16(bytes, start + 3)
                    val count = u8(bytes, start + 5)
                    if (count != 4) return null
                    require(width in 1..16384 && height in 1..16384) { "JPEG is too large" }
                    components = List(count) { i -> val o = start + 6 + i * 3
                        Component(u8(bytes, o), u8(bytes, o + 1) shr 4, u8(bytes, o + 1) and 15, u8(bytes, o + 2)) }
                }
                0xC2, 0xC3, in 0xC5..0xC7, in 0xC9..0xCB, in 0xCD..0xCF -> return null // progressive, lossless or arithmetic
                0xDD -> restart = u16(bytes, start)
                0xDA -> {
                    if (components.isEmpty()) return null
                    val count = u8(bytes, start)
                    require(count == components.size) { "Only interleaved baseline JPEGs" }
                    for (i in 0 until count) {
                        val component = components.first { it.id == u8(bytes, start + 1 + i * 2) }
                        component.dcTable = u8(bytes, start + 2 + i * 2) shr 4; component.acTable = u8(bytes, start + 2 + i * 2) and 15
                    }
                    decodeScan(bytes, end, width, height, components, quant, dc, ac, restart)
                    val inks = toInks(width, height, components, adobe, transform)
                    val profile = iccChunks.values.takeIf { it.isNotEmpty() }?.reduce { a, b -> a + b }
                    return Image(width, height, inks, profile)
                }
            }
            p = end
        }
        return null
    }

    private fun frameComponents(bytes: ByteArray): Int {
        var p = 2
        while (p + 9 < bytes.size) {
            if (u8(bytes, p) != 0xFF) { p++; continue }
            val marker = u8(bytes, p + 1)
            if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) return u8(bytes, p + 9)
            if (marker == 0xDA || marker == 0xD9) return 0
            p += 2 + u16(bytes, p + 2)
        }
        return 0
    }

    private class Bits(val bytes: ByteArray, var at: Int) {
        private var buffer = 0; private var count = 0
        fun bit(): Int {
            if (count == 0) {
                var value = if (at < bytes.size) u8(bytes, at) else 0
                if (value == 0xFF) {
                    val next = if (at + 1 < bytes.size) u8(bytes, at + 1) else 0
                    if (next == 0) at += 2 else value = 0 // a marker: pad with zeros
                    if (next != 0) { buffer = 0; count = 8; return 0 }
                } else at++
                buffer = value; count = 8
            }
            count--
            return buffer shr count and 1
        }
        fun bits(n: Int): Int { var v = 0; repeat(n) { v = v shl 1 or bit() }; return v }
        /** Skips to after the next RSTn marker. */
        fun restart() {
            count = 0
            while (at + 1 < bytes.size && !(u8(bytes, at) == 0xFF && u8(bytes, at + 1) in 0xD0..0xD7)) at++
            at += 2
        }
    }

    private fun decode(bits: Bits, table: Huffman): Int {
        var code = bits.bit(); var length = 1
        while (code > table.maxCode[length]) { code = code shl 1 or bits.bit(); length++; require(length <= 16) { "Bad JPEG Huffman code" } }
        return table.values[code + table.offset[length]]
    }

    private fun extend(value: Int, size: Int): Int = if (size == 0) 0 else if (value < 1 shl (size - 1)) value - (1 shl size) + 1 else value

    private fun decodeScan(bytes: ByteArray, start: Int, width: Int, height: Int, components: List<Component>,
        quant: Array<IntArray?>, dc: Array<Huffman?>, ac: Array<Huffman?>, restart: Int) {
        val hMax = components.maxOf { it.h }; val vMax = components.maxOf { it.v }
        val mcusX = (width + 8 * hMax - 1) / (8 * hMax); val mcusY = (height + 8 * vMax - 1) / (8 * vMax)
        components.forEach { it.stride = mcusX * it.h * 8; it.plane = ByteArray(it.stride * mcusY * it.v * 8) }
        val bits = Bits(bytes, start); val block = IntArray(64); val pixels = IntArray(64); val temp = DoubleArray(64)
        var mcu = 0
        for (my in 0 until mcusY) for (mx in 0 until mcusX) {
            if (restart > 0 && mcu > 0 && mcu % restart == 0) { bits.restart(); components.forEach { it.previous = 0 } }
            for (c in components) {
                val q = requireNotNull(quant[c.table]) { "Missing JPEG quantization table" }
                val dcTable = requireNotNull(dc[c.dcTable]); val acTable = requireNotNull(ac[c.acTable])
                for (by in 0 until c.v) for (bx in 0 until c.h) {
                    block.fill(0)
                    val size = decode(bits, dcTable)
                    c.previous += extend(bits.bits(size), size); block[0] = c.previous * q[0]
                    var k = 1
                    while (k < 64) {
                        val rs = decode(bits, acTable); val run = rs shr 4; val s = rs and 15
                        if (s == 0) { if (run == 15) { k += 16; continue } else break }
                        k += run; if (k > 63) break
                        block[ZIGZAG[k]] = extend(bits.bits(s), s) * q[k]; k++
                    }
                    idct(block, pixels, temp)
                    val left = (mx * c.h + bx) * 8; val top = (my * c.v + by) * 8
                    for (y in 0 until 8) for (x in 0 until 8) c.plane[(top + y) * c.stride + left + x] = pixels[y * 8 + x].toByte()
                }
            }
            mcu++
        }
    }

    private fun idct(input: IntArray, output: IntArray, temp: DoubleArray) {
        for (y in 0 until 8) for (u in 0 until 8) {
            var sum = 0.0
            for (v in 0 until 8) sum += SCALE[v] * input[v * 8 + u] * COSINES[y][v]
            temp[y * 8 + u] = sum
        }
        for (y in 0 until 8) for (x in 0 until 8) {
            var sum = 0.0
            for (u in 0 until 8) sum += SCALE[u] * temp[y * 8 + u] * COSINES[x][u]
            output[y * 8 + x] = (sum / 4 + 128).toInt().coerceIn(0, 255)
        }
    }

    private fun toInks(width: Int, height: Int, components: List<Component>, adobe: Boolean, transform: Int): ByteArray {
        val hMax = components.maxOf { it.h }; val vMax = components.maxOf { it.v }
        val inks = ByteArray(width * height * 4); val sample = IntArray(4)
        for (y in 0 until height) for (x in 0 until width) {
            for (c in 0 until 4) { val comp = components[c]
                sample[c] = u8(comp.plane, (y * comp.v / vMax) * comp.stride + x * comp.h / hMax) }
            if (adobe && transform == 2) {
                // YCCK: Y, Cb, Cr give the inverted C, M, Y as R, G, B; K stays as stored.
                val luma = sample[0]; val cb = sample[1] - 128; val cr = sample[2] - 128
                sample[0] = (luma + 1.402 * cr).toInt().coerceIn(0, 255)
                sample[1] = (luma - .344136 * cb - .714136 * cr).toInt().coerceIn(0, 255)
                sample[2] = (luma + 1.772 * cb).toInt().coerceIn(0, 255)
            }
            val i = (y * width + x) * 4
            for (c in 0 until 4) inks[i + c] = (if (adobe) 255 - sample[c] else sample[c]).toByte()
        }
        return inks
    }

    private fun u8(bytes: ByteArray, i: Int) = bytes[i].toInt() and 255
    private fun u16(bytes: ByteArray, i: Int) = u8(bytes, i) shl 8 or u8(bytes, i + 1)

    private val ZIGZAG = intArrayOf(0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5, 12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21,
        28, 35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51, 58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63)
    private val COSINES = Array(8) { x -> DoubleArray(8) { u -> cos((2 * x + 1) * u * PI / 16) } }
    private val SCALE = DoubleArray(8) { if (it == 0) 1 / kotlin.math.sqrt(2.0) else 1.0 }
}
