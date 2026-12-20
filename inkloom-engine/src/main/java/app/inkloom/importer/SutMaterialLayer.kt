package app.inkloom.importer

import java.nio.ByteBuffer
import java.util.zip.Inflater

/**
 * The full-size image of a .sut material file (`data/material_0.layer`). The thumbnail beside it is at
 * most 300 px wide, which loses a paper texture's grain and its real size.
 *
 * The file is an SQLite database whose first page is scrambled; the pages after it are plain. So the
 * tables are not opened but looked for: every leaf page is read for rows of the Offscreen table, which
 * are known by their six columns and the header of their Attribute.
 */
class SutMaterialLayer private constructor(
    val width: Int,
    val height: Int,
    val kind: Kind,
    private val columns: Int,
    private val fill: Int,
    private val blocks: ByteArray,
) {
    enum class Kind(val blockBytes: Int) { COLOR(327_680), GRAY(131_072), MONO(16_384), ALPHA(65_536), ALPHA_MONO(8_192) }

    /** Calls [visit] for every 256 px block with its place and straight ARGB pixels; the array is reused. */
    fun forEachBlock(visit: (column: Int, row: Int, argb: IntArray) -> Unit) {
        val argb = IntArray(BLOCK * BLOCK)
        val raw = ByteArray(kind.blockBytes)
        val data = ByteBuffer.wrap(blocks)
        val inflater = Inflater()
        val rows = (height + BLOCK - 1) / BLOCK
        val seen = BooleanArray(columns * rows)
        try {
            var offset = 0
            while (offset + 8 <= blocks.size) {
                val size = data.getInt(offset)
                if (data.getInt(offset + 4) != BEGIN || size < HEADER || size > blocks.size - offset) break
                val start = offset + 8 + BEGIN * 2
                val index = data.getInt(start)
                if (data.getInt(start + 16) != 0 && index in seen.indices) {
                    val length = Integer.reverseBytes(data.getInt(start + 24))
                    if (length in 1..size - HEADER) {
                        inflater.reset()
                        inflater.setInput(blocks, start + 28, length)
                        var filled = 0
                        while (filled < raw.size) {
                            val n = inflater.inflate(raw, filled, raw.size - filled)
                            if (n <= 0) break
                            filled += n
                        }
                        if (filled == raw.size) {
                            seen[index] = true
                            unpack(raw, argb)
                            visit(index % columns, index / columns, argb)
                        }
                    }
                }
                offset += size
            }
            if (fill ushr 24 != 0) {
                argb.fill(fill)
                seen.forEachIndexed { index, done -> if (!done) visit(index % columns, index / columns, argb) }
            }
        } finally { inflater.end() }
    }

    private fun unpack(raw: ByteArray, argb: IntArray) {
        val plane = BLOCK * BLOCK
        fun at(i: Int) = raw[i].toInt() and 0xff
        fun bit(start: Int, i: Int) = if (raw[start + (i ushr 3)].toInt() shr (7 - (i and 7)) and 1 != 0) 255 else 0
        for (i in 0 until plane) argb[i] = when (kind) {
            Kind.COLOR -> { val p = plane + i * 4; at(i) shl 24 or (at(p + 2) shl 16) or (at(p + 1) shl 8) or at(p) }
            Kind.GRAY -> at(i) shl 24 or at(plane + i) * 0x010101
            Kind.MONO -> bit(0, i) shl 24 or bit(plane / 8, i) * 0x010101
            Kind.ALPHA -> at(i) shl 24
            Kind.ALPHA_MONO -> bit(0, i) shl 24
        }
    }

    companion object {
        const val BLOCK = 256
        /** Larger images are not read; the brush keeps the thumbnail. */
        private const val MAX_SIDE = 8_192
        private const val MAX_PIXELS = 4_096L * 4_096L
        private const val SCRAMBLED = 5_120
        private const val BEGIN = 19 // "BlockDataBeginChunk"
        private const val HEADER = 8 + BEGIN * 2 + 28
        private val MAGIC = byteArrayOf(0x89.toByte(), 'C'.code.toByte(), '2'.code.toByte(), 'F'.code.toByte())
        private val PAGE_SIZES = intArrayOf(4096, 1024, 2048, 8192, 16_384, 512)

        /** The largest image stored in [file], or null when it has none that can be read. */
        fun read(file: ByteArray): SutMaterialLayer? = runCatching {
            if (file.size < 24 || !MAGIC.indices.all { file[it] == MAGIC[it] }) return null
            val body = body(file) ?: return null
            PAGE_SIZES.asSequence().mapNotNull { size -> images(body, size).maxWithOrNull(compareBy({ it.width.toLong() * it.height }, { it.blocks.size })) }.firstOrNull()
        }.getOrNull()

        /** The plain part of the database: the second dATA chunk, after its two leading bytes. */
        private fun body(file: ByteArray): ByteArray? {
            var offset = 8
            var chunk = 0
            val data = ByteBuffer.wrap(file)
            while (offset + 12 <= file.size) {
                val length = Integer.reverseBytes(data.getInt(offset))
                if (length < 0 || length > file.size - offset - 12) return null
                if (String(file, offset + 4, 4, Charsets.ISO_8859_1) == "dATA" && chunk++ == 1) return file.copyOfRange(offset + 10, offset + 8 + length)
                offset += 12 + length
            }
            return null
        }

        private fun images(body: ByteArray, pageSize: Int): List<SutMaterialLayer> {
            val data = ByteBuffer.wrap(body)
            val found = mutableListOf<SutMaterialLayer>()
            val pages = (body.size + SCRAMBLED) / pageSize
            for (page in 1..pages) {
                val start = (page - 1) * pageSize - SCRAMBLED
                if (start < 0 || start + pageSize > body.size || body[start].toInt() != 0x0d) continue
                val cells = data.getShort(start + 3).toInt() and 0xffff
                if (8 + cells * 2 > pageSize) continue
                for (cell in 0 until cells) runCatching {
                    val payload = payload(data, body, start, pageSize, data.getShort(start + 8 + cell * 2).toInt() and 0xffff)
                    payload?.let(::image)?.let(found::add)
                }
            }
            return found
        }

        /** A table leaf cell's record, its overflow pages joined. */
        private fun payload(data: ByteBuffer, body: ByteArray, page: Int, pageSize: Int, cell: Int): ByteArray? {
            val (length, afterLength) = varint(body, page + cell)
            val (_, start) = varint(body, afterLength)
            if (length !in 1..body.size.toLong()) return null
            val total = length.toInt()
            val most = pageSize - 35
            if (total <= most) return body.copyOfRange(start, start + total)
            val least = (pageSize - 12) * 32 / 255 - 23
            val fitting = least + (total - least) % (pageSize - 4)
            val local = if (fitting <= most) fitting else least
            val result = ByteArray(total)
            body.copyInto(result, 0, start, start + local)
            var filled = local
            var next = data.getInt(start + local)
            while (filled < total) {
                val at = (next - 1) * pageSize - SCRAMBLED
                if (next <= 0 || at < 0) return null
                val count = minOf(pageSize - 4, total - filled)
                body.copyInto(result, filled, at + 4, at + 4 + count)
                filled += count
                next = data.getInt(at)
            }
            return result
        }

        /** An Offscreen row: id, main id, canvas, layer, Attribute and BlockData. */
        private fun image(record: ByteArray): SutMaterialLayer? {
            val (headerEnd, first) = varint(record, 0)
            var at = first
            var value = headerEnd.toInt()
            val columns = buildList {
                while (at < headerEnd) {
                    val (type, next) = varint(record, at)
                    at = next
                    val size = when { type >= 12 -> ((type - 12) / 2).toInt(); type == 7L || type == 6L -> 8; type == 5L -> 6; type in 1..4 -> type.toInt(); else -> 0 }
                    add(Triple(type, value, size))
                    value += size
                }
            }
            if (columns.size != 6 || value != record.size) return null
            fun blob(index: Int) = columns[index].takeIf { it.first >= 12 && it.first % 2 == 0L }?.let { record.copyOfRange(it.second, it.second + it.third) }
            return of(blob(4) ?: return null, blob(5) ?: return null)
        }

        /** An image from its Attribute (size, pixel kind, fill colour) and block list. */
        fun of(attribute: ByteArray, blocks: ByteArray): SutMaterialLayer? {
            val data = ByteBuffer.wrap(attribute)
            if (attribute.size < 16 || data.getInt(0) != 16) return null
            val sections = HashMap<String, Int>()
            var section = 16
            for (i in 0..2) {
                val nameLength = data.getInt(section)
                if (nameLength !in 1..32) return null
                sections[String(attribute, section + 4, nameLength * 2, Charsets.UTF_16BE)] = section + 4 + nameLength * 2
                section += data.getInt(4 + i * 4)
            }
            val parameter = sections["Parameter"] ?: return null
            val width = data.getInt(parameter); val height = data.getInt(parameter + 4); val columns = data.getInt(parameter + 8)
            if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE || width.toLong() * height > MAX_PIXELS || columns != (width + BLOCK - 1) / BLOCK) return null
            val expanded = expandedSize(blocks) ?: return null
            val mode = data.getInt(parameter + 16)
            val kind = Kind.entries.firstOrNull { it.blockBytes == expanded && (mode == when (it) { Kind.COLOR -> 0x21; Kind.GRAY, Kind.MONO -> 0x11; else -> 0x01 }) } ?: return null
            val fill = sections["InitColor"]?.takeIf { it + 12 <= attribute.size && data.getInt(it + 4) != 0 }?.let { Integer.rotateRight(data.getInt(it + 8), 8) } ?: 0
            return SutMaterialLayer(width, height, kind, columns, fill, blocks)
        }

        /** The unpacked size of the first block that has pixels; null when none has. */
        private fun expandedSize(blocks: ByteArray): Int? {
            val data = ByteBuffer.wrap(blocks)
            var offset = 0
            while (offset + 8 <= blocks.size) {
                val size = data.getInt(offset)
                if (data.getInt(offset + 4) != BEGIN || size < 8 + BEGIN * 2 + 20 || size > blocks.size - offset) return null
                if (data.getInt(offset + 8 + BEGIN * 2 + 16) != 0) return data.getInt(offset + 8 + BEGIN * 2 + 4)
                offset += size
            }
            return null
        }

        private fun varint(bytes: ByteArray, start: Int): Pair<Long, Int> {
            var value = 0L
            for (i in 0 until 8) {
                val b = bytes[start + i].toInt()
                value = value shl 7 or (b and 0x7f).toLong()
                if (b >= 0) return value to start + i + 1
            }
            return (value shl 8 or (bytes[start + 8].toLong() and 0xff)) to start + 9
        }
    }
}
