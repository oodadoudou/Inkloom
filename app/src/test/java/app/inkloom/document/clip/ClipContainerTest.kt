package app.inkloom.document.clip

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.Adler32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClipContainerTest {
    @get:Rule val temp = TemporaryFolder()

    private fun sample(): File = File(temp.root, "template_empty.clip").apply {
        writeBytes(requireNotNull(ClipContainerTest::class.java.getResourceAsStream("/clip/template_empty.clip")) { "fixture missing" }.use { it.readBytes() })
    }

    @Test fun indexesChunksAndExtractsTheDatabase() {
        val db = "SQLite format 3\u0000".toByteArray() + ByteArray(100) { it.toByte() }
        val payload = ClipFixtures.payload(ClipPixelKind.COLOR, 1, emptyMap())
        val (bytes, offsets) = ClipFixtures.container(listOf(ClipFixtures.externalId(1) to payload), db)
        val file = ClipFixtures.write(temp.root, "a.clip", bytes)
        assertTrue(ClipContainer.isClip(file))
        val container = ClipContainer.open(file)
        val chunk = requireNotNull(container.chunk(ClipFixtures.externalId(1), offsets.getValue(ClipFixtures.externalId(1))))
        assertEquals(payload.size.toLong(), chunk.dataSize)
        val out = File(temp.root, "db"); container.extractDatabase(out)
        assertArrayEquals(db, out.readBytes())
    }

    @Test fun rejectsFilesThatAreNotClipOrAreDamaged() {
        val (bytes, _) = ClipFixtures.container(emptyList(), ByteArray(16))
        fun failsWith(content: ByteArray) {
            val file = ClipFixtures.write(temp.root, "x.clip", content)
            val failure = assertThrows(ClipImportException::class.java) { ClipContainer.open(file) }
            assertTrue(failure.chinese.isNotBlank())
        }
        failsWith("PK\u0003\u0004 not a clip at all, just bytes".toByteArray())
        failsWith(bytes.copyOf(bytes.size - 5)) // truncated: declared size no longer matches
        failsWith(bytes.copyOf().also { ByteBuffer.wrap(it).putLong(32, Long.MAX_VALUE / 2) }) // CHNKHead length past the end
        failsWith(bytes.copyOf().also { ByteBuffer.wrap(it).putLong(16, 3) }) // first chunk inside the header
        assertFalse(ClipContainer.isClip(ClipFixtures.write(temp.root, "y.png", byteArrayOf(-119, 80, 78, 71))))
    }

    @Test fun inconsistentDatabaseOffsetIsRejected() {
        val (bytes, offsets) = ClipFixtures.container(listOf(ClipFixtures.externalId(2) to ByteArray(0)), ByteArray(8))
        val container = ClipContainer.open(ClipFixtures.write(temp.root, "o.clip", bytes))
        assertThrows(ClipImportException::class.java) { container.chunk(ClipFixtures.externalId(2), offsets.getValue(ClipFixtures.externalId(2)) + 1) }
        assertNull(container.chunk(ClipFixtures.externalId(3)))
    }

    @Test fun parsesOffscreenAttributes() {
        val a = ClipOffscreenAttribute.parse(ClipFixtures.attribute(1000, 700, ClipPixelKind.COLOR, initialize = true, initColor = 0xFF8040FFL))
        assertEquals(1000, a.width); assertEquals(700, a.height); assertEquals(4, a.columns); assertEquals(3, a.rows)
        assertEquals(ClipPixelKind.COLOR, a.kind); assertTrue(a.initialize)
        assertEquals(0xFFFF8040.toInt(), a.initArgb)
        assertEquals(ClipPixelKind.GRAY, ClipOffscreenAttribute.parse(ClipFixtures.attribute(10, 10, ClipPixelKind.GRAY)).kind)
        assertEquals(ClipPixelKind.MONO, ClipOffscreenAttribute.parse(ClipFixtures.attribute(10, 10, ClipPixelKind.MONO)).kind)
        assertEquals(ClipPixelKind.ALPHA, ClipOffscreenAttribute.parse(ClipFixtures.attribute(10, 10, ClipPixelKind.ALPHA)).kind)
        // A grid that does not match the size, and absurd sizes, are refused.
        val bad = ClipFixtures.attribute(1000, 700, ClipPixelKind.COLOR).also { ByteBuffer.wrap(it).putInt(16 + 22 + 8, 9) }
        assertThrows(ClipImportException::class.java) { ClipOffscreenAttribute.parse(bad) }
        assertThrows(ClipImportException::class.java) { ClipOffscreenAttribute.parse(ClipFixtures.attribute(100_000, 10, ClipPixelKind.COLOR)) }
        assertThrows(ClipImportException::class.java) { ClipOffscreenAttribute.parse(ByteArray(8)) }
    }

    @Test fun decodesStraightColourToPremultipliedAndTheOtherKinds() {
        val out = IntArray(65_536)
        assertTrue(ClipPixels.decodeArgb(ClipPixelKind.COLOR, ClipFixtures.colorBlock(128, 255, 0, 100), out))
        assertEquals((128 shl 24) or (128 shl 16) or (0 shl 8) or 50, out[0])
        assertFalse(ClipPixels.decodeArgb(ClipPixelKind.COLOR, ClipFixtures.colorBlock(0, 255, 255, 255), out))
        assertEquals(0, out[1234])
        val gray = ByteArray(ClipPixelKind.GRAY.blockBytes).also { it.fill(255.toByte(), 0, 65_536); it.fill(64, 65_536, it.size) }
        ClipPixels.decodeArgb(ClipPixelKind.GRAY, gray, out); assertEquals(0xFF404040.toInt(), out[77])
        // Mono: first pixel opaque white, second opaque black, the rest transparent.
        val mono = ByteArray(ClipPixelKind.MONO.blockBytes).also { it[0] = 0xC0.toByte(); it[8192] = 0x80.toByte() }
        ClipPixels.decodeArgb(ClipPixelKind.MONO, mono, out)
        assertEquals(-1, out[0]); assertEquals(0xFF000000.toInt(), out[1]); assertEquals(0, out[2])
        val alpha = ByteArray(65_536) { (it and 255).toByte() }
        val plane = ByteArray(65_536); ClipPixels.decodeAlpha(ClipPixelKind.ALPHA, alpha, plane)
        assertEquals(200.toByte(), plane[200])
    }

    @Test fun walksBlockRecordsAndRejectsDamagedOnes() {
        val attribute = ClipOffscreenAttribute.parse(ClipFixtures.attribute(300, 260, ClipPixelKind.COLOR))
        val payload = ClipFixtures.payload(ClipPixelKind.COLOR, 4, mapOf(3 to ClipFixtures.colorBlock(255, 10, 20, 30)))
        val id = ClipFixtures.externalId(5)
        val (bytes, _) = ClipFixtures.container(listOf(id to payload), ByteArray(4))
        val file = ClipFixtures.write(temp.root, "b.clip", bytes)
        val chunk = requireNotNull(ClipContainer.open(file).chunk(id))
        val seen = mutableListOf<Triple<Int, Int, Boolean>>()
        RandomAccessFile(file, "r").use { raf -> ClipBlockReader(attribute).read(raf, chunk) { c, r, raw -> seen += Triple(c, r, raw != null) } }
        assertEquals(listOf(Triple(0, 0, false), Triple(1, 0, false), Triple(0, 1, false), Triple(1, 1, true)), seen)
        // Corrupt the zlib stream of the last record.
        val broken = bytes.copyOf().also { it[(chunk.dataOffset + 104 * 3 + 80).toInt()] = 0x7F; it[(chunk.dataOffset + 104 * 3 + 81).toInt()] = 0x7F }
        val brokenFile = ClipFixtures.write(temp.root, "c.clip", broken)
        assertThrows(ClipImportException::class.java) {
            RandomAccessFile(brokenFile, "r").use { raf -> ClipBlockReader(attribute).read(raf, chunk) { _, _, _ -> } }
        }
    }

    // --- The user's own CSP PRO sample: an empty 1000 × 1000 canvas with paper and Layer 1. ---

    /** `Offscreen.Attribute` of the raster layer's 100 % level (MainId 8), as stored in the sample's database. */
    private val rasterAttribute = hex(
        "00000010000000660000002a00000062000000090050006100720061006d0065007400650072000003e8000003e80000000400000004000000210000" +
        "000100000004000000050001000000000004000004000000000100000100000100000000010000000100000000080000000800000000000000000000" +
        "00090049006e006900740043006f006c006f00720000001400000000000000000000000000000004000000090042006c006f0063006b00530069007a" +
        "00650000000c000000100000000400000068000000680000006800000068000000680000006800000068000000680000006800000068000000680000" +
        "006800000068000000680000006800000068")

    @Test fun readsTheCspSampleContainer() {
        val container = ClipContainer.open(sample())
        assertEquals(229_376L, container.sqliteLength)
        assertEquals(0x1AFFL + 16, container.sqliteOffset) // CHNKHead names the chunk header at 0x1AFF
        val head = ByteArray(16)
        RandomAccessFile(container.file, "r").use { it.seek(container.sqliteOffset); it.readFully(head) }
        assertEquals("SQLite format 3\u0000", String(head, Charsets.US_ASCII))
        // ExternalChunk.Offset values stored in the sample's database.
        val stored = mapOf("extrnlidE0E712D191AC4DBC99B66D54F713B147" to 80L, "extrnlid3C58C4EE313647C48A6D650D2360577D" to 680L,
            "extrnlidA7CF3233CC0943CD84BF9502F27986E2" to 2906L, "extrnlid2F80607814F94048BC58C3ADE021211E" to 4850L)
        assertEquals(stored.keys, container.externalChunks.keys)
        stored.forEach { (id, offset) -> assertNotNull(container.chunk(id, offset)) }
        // The empty raster layer: 16 records, all without data.
        val attribute = ClipOffscreenAttribute.parse(rasterAttribute)
        assertEquals(1000, attribute.width); assertEquals(ClipPixelKind.COLOR, attribute.kind); assertFalse(attribute.initialize)
        var empty = 0
        RandomAccessFile(container.file, "r").use { raf ->
            ClipBlockReader(attribute).read(raf, requireNotNull(container.chunk("extrnlidA7CF3233CC0943CD84BF9502F27986E2"))) { _, _, raw -> if (raw == null) empty++ }
        }
        assertEquals(16, empty)
    }

    @Test fun cspBlockChecksumIsAdler32OfTheLengthAndZlibBytes() {
        // The paper thumbnail (512 × 512, 2 × 2 blocks): block 2 holds opaque white.
        val container = ClipContainer.open(sample())
        val chunk = requireNotNull(container.chunk("extrnlid3C58C4EE313647C48A6D650D2360577D"))
        val payload = ByteArray(chunk.dataSize.toInt())
        RandomAccessFile(container.file, "r").use { it.seek(chunk.dataOffset); it.readFully(payload) }
        val data = ByteBuffer.wrap(payload)
        var p = 0
        val computed = mutableListOf<Long>()
        repeat(4) {
            val size = data.getInt(p)
            val has = data.getInt(p + 62)
            computed += if (has == 0) 0L else {
                val n = Integer.reverseBytes(data.getInt(p + 70))
                Adler32().apply { update(payload, p + 70, 4 + n) }.value
            }
            p += size
        }
        // BlockStatus, then BlockCheckSum: name, 12, count, 4, values.
        p += 4 + 11 * 2 + 12 + 4 * 4
        assertEquals(13, data.getInt(p)); p += 4 + 13 * 2 + 12
        val stored = List(4) { (data.getInt(p + it * 4).toLong() and 0xFFFFFFFFL) }
        assertEquals(stored, computed)
        assertTrue(stored[2] != 0L)
        val attribute = ClipOffscreenAttribute(512, 512, 2, 2, ClipPixelKind.COLOR, false, 0)
        val argb = IntArray(65_536)
        RandomAccessFile(container.file, "r").use { raf ->
            ClipBlockReader(attribute).read(raf, chunk) { c, r, raw -> if (raw != null) { assertEquals(0 to 1, c to r); ClipPixels.decodeArgb(attribute.kind, raw, argb) } }
        }
        assertEquals(-1, argb[0])
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
