package app.inkloom.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.Deflater

class SutMaterialLayerTest {
    private val block = SutMaterialLayer.BLOCK

    private fun attribute(width: Int, height: Int, mode: Int): ByteArray {
        val columns = (width + block - 1) / block
        fun section(name: String, vararg values: Int) = ByteArrayOutputStream().also { out -> DataOutputStream(out).apply {
            writeInt(name.length); writeChars(name); values.forEach(::writeInt) } }.toByteArray()
        val sections = listOf(section("Parameter", width, height, columns, (height + block - 1) / block, mode), section("InitColor", 0, 0, 0), section("BlockSize", 0))
        return ByteArrayOutputStream().also { out -> DataOutputStream(out).apply {
            writeInt(16); sections.forEach { writeInt(it.size) }; sections.forEach(::write) } }.toByteArray()
    }

    private fun blocks(expanded: Int, vararg tiles: ByteArray?): ByteArray = ByteArrayOutputStream().also { out ->
        tiles.forEachIndexed { index, tile ->
            val packed = tile?.let { raw -> ByteArray(raw.size + 1024).let { buffer -> Deflater().run { setInput(raw); finish(); buffer.copyOf(deflate(buffer)) } } }
            val size = 8 + 19 * 2 + 20 + (packed?.let { it.size + 8 } ?: 0)
            DataOutputStream(out).apply {
                writeInt(size); writeInt(19); writeChars("BlockDataBeginChunk")
                writeInt(index); writeInt(expanded); writeInt(block); writeInt(block); writeInt(if (packed == null) 0 else 1)
                packed?.let { writeInt(it.size + 4); writeInt(Integer.reverseBytes(it.size)); write(it) }
            }
        }
    }.toByteArray()

    @Test fun `a transparency image keeps its full size and the pixels of each block`() {
        val first = ByteArray(65_536).also { it[0] = 200.toByte(); it[block + 2] = 50 }
        val layer = SutMaterialLayer.of(attribute(300, 200, 0x01), blocks(65_536, first, null))!!
        assertEquals(300 to 200, layer.width to layer.height)
        val seen = mutableListOf<Pair<Int, Int>>()
        layer.forEachBlock { column, row, argb ->
            seen += column to row
            assertEquals(200, argb[0] ushr 24)
            assertEquals(50, argb[block + 2] ushr 24)
            assertEquals(0, argb[1])
        }
        assertEquals("an empty block is left out", listOf(0 to 0), seen)
    }

    @Test fun `a colour image reads its colours beside its transparency`() {
        val raw = ByteArray(327_680).also { it[0] = 255.toByte(); it[65_536] = 10; it[65_537] = 20; it[65_538] = 30 }
        SutMaterialLayer.of(attribute(256, 256, 0x21), blocks(327_680, raw))!!
            .forEachBlock { _, _, argb -> assertEquals(0xff1e140a.toInt(), argb[0]) }
    }

    @Test fun `sizes that do not fit and other files are not read`() {
        assertNull(SutMaterialLayer.of(attribute(300, 200, 0x11), blocks(65_536, ByteArray(65_536))))
        assertNull(SutMaterialLayer.of(attribute(9_000, 200, 0x01), blocks(65_536, ByteArray(65_536))))
        assertNull(SutMaterialLayer.read(ByteArray(64)))
    }
}
