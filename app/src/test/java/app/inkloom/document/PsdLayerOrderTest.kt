package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Standard PSD record order, built byte by byte as Photoshop and CSP write it: records bottom to
 * top, a group as divider, children, folder record. Also old Inkloom files and tolerant reading.
 */
class PsdLayerOrderTest {
    /** One fixture record: [rgb] fills its bounds; [blocks] are extra tagged blocks; [extraChannel] adds a spot channel. */
    private data class Fixture(val name: String, val section: Int = 0, val rgb: Int = 0, val left: Int = 0, val top: Int = 0, val size: Int = 0,
                               val blend: String = "norm", val flags: Int = 0, val blocks: List<Pair<String, ByteArray>> = emptyList(),
                               val extraChannel: Boolean = false)

    private fun DataOutputStream.code(value: String) = write(value.toByteArray(Charsets.US_ASCII))

    /** A PSD v1, 8-bit RGB, [width] × [height], raw channels, records in the order given. */
    private fun build(width: Int, height: Int, records: List<Fixture>): ByteArray {
        val info = ByteArrayOutputStream(); val data = DataOutputStream(info)
        data.writeShort(records.size)
        fun channelIds(r: Fixture) = if (r.size == 0) emptyList() else listOf(-1, 0, 1, 2) + if (r.extraChannel) listOf(3) else emptyList()
        records.forEach { r ->
            data.writeInt(r.top); data.writeInt(r.left); data.writeInt(r.top + r.size); data.writeInt(r.left + r.size)
            val ids = channelIds(r); data.writeShort(ids.size)
            ids.forEach { data.writeShort(it); data.writeInt(2 + r.size * r.size) }
            data.code("8BIM"); data.code(r.blend); data.writeByte(255); data.writeByte(0); data.writeByte(r.flags); data.writeByte(0)
            val extra = ByteArrayOutputStream(); val e = DataOutputStream(extra)
            e.writeInt(0); e.writeInt(0)
            val name = r.name.toByteArray(Charsets.US_ASCII); e.writeByte(name.size); e.write(name); repeat((4 - (name.size + 1) % 4) % 4) { e.writeByte(0) }
            val blocks = r.blocks + if (r.section != 0) listOf("lsct" to ByteArrayOutputStream().also { b ->
                DataOutputStream(b).run { writeInt(r.section); if (r.section != 3) { code("8BIM"); code(r.blend) } } }.toByteArray()) else emptyList()
            blocks.forEach { (key, payload) -> e.code("8BIM"); e.code(key); e.writeInt(payload.size); e.write(payload) }
            data.writeInt(extra.size()); data.write(extra.toByteArray())
        }
        records.forEach { r ->
            channelIds(r).forEach { id ->
                data.writeShort(0)
                val value = when (id) { -1 -> 255; 0 -> r.rgb ushr 16 and 255; 1 -> r.rgb ushr 8 and 255; 2 -> r.rgb and 255; else -> 7 }
                repeat(r.size * r.size) { data.writeByte(value) }
            }
        }
        if (info.size() % 2 != 0) data.writeByte(0)
        val out = ByteArrayOutputStream(); val file = DataOutputStream(out)
        file.code("8BPS"); file.writeShort(1); file.write(ByteArray(6)); file.writeShort(3); file.writeInt(height); file.writeInt(width)
        file.writeShort(8); file.writeShort(3); file.writeInt(0); file.writeInt(0)
        file.writeInt(4 + info.size() + 4); file.writeInt(info.size()); file.write(info.toByteArray()); file.writeInt(0)
        file.writeShort(0); repeat(3 * width * height) { file.writeByte(255) }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray): PsdRasterCodec.Image {
        val file = File.createTempFile("order", ".psd")
        try { file.writeBytes(bytes); return PsdRasterCodec.read(file) } finally { file.delete() }
    }

    @Test fun flatFilesReadBottomToTop() {
        val image = read(build(4, 4, listOf(Fixture("Base", rgb = 0xffffff, size = 4), Fixture("Top", rgb = 0xff0000, size = 1))))
        assertEquals(listOf("Base", "Top"), image.layers.map { it.name })
        assertEquals(0xffff0000.toInt(), image.layers[1].pixels[0])
        assertEquals(listOf("Base", "Top"), PsdLayerOrder.tree(image.layers).map { it.layer.name })
    }

    @Test fun groupsOpenAtTheirDividerAndCloseAtTheFolderRecord() {
        val image = read(build(4, 4, listOf(
            Fixture("Paper", rgb = 0xffffff, size = 4),
            Fixture("</Layer set>", section = 3, flags = 0x18),
            Fixture("Line", rgb = 0, size = 2),
            Fixture("Inner", section = 3),
            Fixture("Tone", rgb = 0x808080, size = 1),
            Fixture("Screens", section = 2, blend = "mul "),
            Fixture("Folder", section = 1, blend = "pass", flags = 0x18),
            Fixture("Top", rgb = 0xff0000, size = 1))))
        assertFalse(PsdLayerOrder.isLegacyInkloom(image.layers, 4, 4))
        val tree = PsdLayerOrder.tree(image.layers)
        assertEquals(listOf("Paper", "Folder", "Top"), tree.map { it.layer.name })
        val folder = tree[1] as PsdLayerOrder.Node.Group
        assertEquals("pass", folder.layer.blend)
        assertEquals(listOf("Line", "Screens"), folder.children.map { it.layer.name })
        val inner = folder.children[1] as PsdLayerOrder.Node.Group
        assertEquals("mul ", inner.layer.blend); assertEquals(2, inner.layer.section)
        assertEquals(listOf("Tone"), inner.children.map { it.layer.name })
    }

    @Test fun oldInkloomFilesAreTurnedTheRightWayUp() {
        // Before the fix: top first, the folder record before its children, the divider after.
        val grouped = read(build(4, 4, listOf(Fixture("Folder", section = 1), Fixture("Line", size = 2), Fixture(PsdRasterCodec.GROUP_DIVIDER, section = 3),
            Fixture("Paper", rgb = 0xffffff, size = 4))))
        assertEquals(listOf("Paper", PsdRasterCodec.GROUP_DIVIDER, "Line", "Folder"), grouped.layers.map { it.name })
        assertEquals(listOf("Paper", "Folder"), PsdLayerOrder.tree(grouped.layers).map { it.layer.name })
        // A flat old file is known by its full-canvas Paper on top.
        val flat = read(build(4, 4, listOf(Fixture("Ink", size = 2), Fixture(PsdLayerOrder.PAPER, rgb = 0xffffff, size = 4))))
        assertEquals(listOf(PsdLayerOrder.PAPER, "Ink"), flat.layers.map { it.name })
    }

    @Test fun unbalancedGroupsFail() {
        assertThrows(IllegalArgumentException::class.java) { PsdLayerOrder.tree(listOf(PsdRasterCodec.Layer("open", section = 3))) }
    }

    @Test fun unknownBlocksAndSpotChannelsAreSkipped() {
        val effects = "lfx2" to ByteArray(10) { 1 }
        val lock = "lspf" to byteArrayOf(0x80.toByte(), 0, 0, 1)
        val image = read(build(2, 2, listOf(Fixture("Styled", rgb = 0x00ff00, size = 2, blocks = listOf(effects, lock), extraChannel = true, flags = 1))))
        val layer = image.layers.single()
        assertEquals(0xff00ff00.toInt(), layer.pixels[3])
        assertTrue(layer.locked); assertTrue(layer.alphaLock)
    }

    @Test fun cspGlowModesRoundTripThroughTsly() {
        val glow = read(build(2, 2, listOf(Fixture("Glow", size = 1, blend = "lddg", blocks = listOf("tsly" to byteArrayOf(0, 0, 0, 0))),
            Fixture("Add", size = 1, blend = "lddg")))).layers
        assertEquals(LayerBlendMode.ADD_GLOW, psdBlendMode(glow[0].blend, glow[0].transparencyShapes))
        assertEquals(LayerBlendMode.ADD, psdBlendMode(glow[1].blend, glow[1].transparencyShapes))
        assertEquals(LayerBlendMode.GLOW_DODGE, psdBlendMode("div ", transparencyShapes = false))
        assertEquals(LayerBlendMode.NORMAL, psdBlendMode("diss", transparencyShapes = true))
        assertEquals("div ", psdBlendKey(LayerBlendMode.GLOW_DODGE))
        assertTrue(LayerBlendMode.entries.all { runCatching { psdBlendKey(it) }.isSuccess })
    }

    @Test fun writerKeepsGroupBlendLocksAndGlowFlags() {
        val out = ByteArrayOutputStream()
        PsdStreamWriter(4, 4).use { psd ->
            psd.add(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3), null, null)
            psd.add(PsdRasterCodec.Layer("Glow", 0, 0, 1, 1, blend = "lddg", locked = true, transparencyShapes = false), { _, row -> row.fill(-1) }, null)
            psd.add(PsdRasterCodec.Layer("Folder", blend = "scrn", section = 2, clipped = true), null, null)
            psd.finish(out) { _, row -> row.fill(-1) }
        }
        val layers = read(out.toByteArray()).layers
        assertEquals(listOf(PsdRasterCodec.GROUP_DIVIDER, "Glow", "Folder"), layers.map { it.name })
        assertTrue(layers[1].locked); assertFalse(layers[1].transparencyShapes)
        assertEquals("scrn", layers[2].blend); assertTrue(layers[2].clipped); assertEquals(2, layers[2].section)
    }
}
