package app.inkloom.document.clip

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.Adler32
import java.util.zip.Deflater

/** Builds `.clip` containers and Offscreen payloads byte by byte, from the public layout. */
object ClipFixtures {
    private fun bytes(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()

    private fun DataOutputStream.name(text: String) { writeInt(text.length); writeChars(text) }

    fun attribute(width: Int, height: Int, kind: ClipPixelKind, initialize: Boolean = false, initColor: Long = 0): ByteArray {
        val (mode, channels, pixelBytes) = when (kind) {
            ClipPixelKind.COLOR -> Triple(0x21, 4, 5); ClipPixelKind.GRAY -> Triple(0x11, 1, 2)
            ClipPixelKind.MONO -> Triple(0x11, 1, 1); ClipPixelKind.ALPHA -> Triple(0x01, 0, 1)
        }
        val columns = (width + 255) / 256; val rows = (height + 255) / 256
        val parameter = bytes { name("Parameter"); listOf(width, height, columns, rows, mode, 1, channels, pixelBytes).forEach(::writeInt); repeat(12) { writeInt(0) } }
        val init = bytes { name("InitColor"); writeInt(20); writeInt(if (initialize) 1 else 0); writeInt(initColor.toInt()); writeInt(0); writeInt(channels) }
        val sizes = bytes { name("BlockSize"); writeInt(12); writeInt(columns * rows); writeInt(channels); repeat(columns * rows) { writeInt(104) } }
        return bytes { writeInt(16); writeInt(parameter.size); writeInt(init.size); writeInt(sizes.size); write(parameter); write(init); write(sizes) }
    }

    fun zlib(raw: ByteArray): ByteArray {
        val deflater = Deflater(1)
        deflater.setInput(raw); deflater.finish()
        val out = ByteArrayOutputStream(); val buffer = ByteArray(65_536)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end(); return out.toByteArray()
    }

    /** One block record; [raw] null writes an empty (104-byte) record. */
    fun record(index: Int, kind: ClipPixelKind, raw: ByteArray?): ByteArray {
        val z = raw?.let(::zlib)
        val body = bytes {
            name("BlockDataBeginChunk"); writeInt(index); writeInt(kind.blockBytes); writeInt(256); writeInt(256)
            writeInt(if (z == null) 0 else 1)
            if (z != null) { writeInt(z.size + 4); writeInt(Integer.reverseBytes(z.size)); write(z) }
            name("BlockDataEndChunk")
        }
        return bytes { writeInt(body.size + 4); write(body) }
    }

    /** The Adler-32 .clip stores for a data block: over the little-endian length and the zlib bytes. */
    fun checksum(record: ByteArray): Long {
        val n = Integer.reverseBytes(java.nio.ByteBuffer.wrap(record).getInt(70))
        return Adler32().apply { update(record, 70, 4 + n) }.value
    }

    /** Records for every block of a [columns] × [rows] grid, then BlockStatus and BlockCheckSum. */
    fun payload(kind: ClipPixelKind, blocks: Int, raws: Map<Int, ByteArray>): ByteArray {
        val records = (0 until blocks).map { record(it, kind, raws[it]) }
        return bytes {
            records.forEach(::write)
            name("BlockStatus"); writeInt(12); writeInt(blocks); writeInt(4); repeat(blocks) { writeInt(1) }
            name("BlockCheckSum"); writeInt(12); writeInt(blocks); writeInt(4)
            records.forEachIndexed { i, r -> writeInt(if (raws[i] == null) 0 else checksum(r).toInt()) }
        }
    }

    fun externalId(n: Int) = "extrnlid" + "%032X".format(n)

    /** A whole file; returns it with each external id's chunk offset (as `ExternalChunk.Offset`). */
    fun container(externals: List<Pair<String, ByteArray>>, sqlite: ByteArray): Pair<ByteArray, Map<String, Long>> {
        val offsets = mutableMapOf<String, Long>()
        val chunks = ByteArrayOutputStream()
        fun chunk(type: String, body: ByteArray) = bytes { writeBytes(type); writeLong(body.size.toLong()); write(body) }
        var position = 24L
        val head = chunk("CHNKHead", bytes { writeLong(256); writeLong(0); writeLong(16); write(ByteArray(16) { it.toByte() }) })
        chunks.write(head); position += head.size
        externals.forEach { (id, payload) ->
            val c = chunk("CHNKExta", bytes { writeLong(40); writeBytes(id); writeLong(payload.size.toLong()); write(payload) })
            offsets[id] = position; chunks.write(c); position += c.size
        }
        chunks.write(chunk("CHNKSQLi", sqlite)); chunks.write(chunk("CHNKFoot", ByteArray(0)))
        val body = chunks.toByteArray()
        return bytes { writeBytes("CSFCHUNK"); writeLong(24L + body.size); writeLong(24); write(body) } to offsets
    }

    /** A colour block whose every pixel is ([a], [r], [g], [b]) straight. */
    fun colorBlock(a: Int, r: Int, g: Int, b: Int): ByteArray = ByteArray(ClipPixelKind.COLOR.blockBytes).also { raw ->
        for (i in 0 until 65_536) { raw[i] = a.toByte(); raw[65_536 + i * 4] = b.toByte(); raw[65_536 + i * 4 + 1] = g.toByte(); raw[65_536 + i * 4 + 2] = r.toByte() }
    }

    fun write(dir: File, name: String, bytes: ByteArray): File = File(dir, name).apply { writeBytes(bytes) }
}

/** In-memory tables for importer tests. */
class FakeClipTables(private val tables: Map<String, List<Map<String, Any?>>>) : ClipTables {
    override fun columns(table: String): Set<String> = tables[table].orEmpty().flatMap { it.keys }.toSet()
    override fun rows(table: String, columns: Collection<String>, maxBlobBytes: Int): List<ClipRow> =
        tables[table].orEmpty().map { row -> ClipRow(row.filterKeys { it in columns }) }
}
