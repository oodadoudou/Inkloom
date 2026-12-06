package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground
import app.inkloom.document.PaperPattern
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The JVM-only parts of the writer, checked against the reader and the .clip template. */
class ClipBlockWriterTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun mipLevelsFollowTheStandardRule() {
        assertEquals(listOf(1000 to 1000, 500 to 500, 250 to 250, 125 to 125), ClipPyramid.levelSizes(1000, 1000))
        assertEquals(listOf(600 to 530, 300 to 265, 150 to 132, 75 to 66), ClipPyramid.levelSizes(600, 530))
        assertEquals(listOf(6000, 3000, 1500, 750, 375, 187, 93), ClipPyramid.levelSizes(6000, 4000).map { it.first })
        assertEquals(listOf(1 to 3, 1 to 1), ClipPyramid.levelSizes(1, 3))
    }

    @Test fun attributesParseBack() {
        val color = ClipOffscreenAttribute.parse(ClipAttributeWriter.attribute(300, 260, ClipPixelKind.COLOR, ClipAttributeWriter.Init.None))
        assertEquals(listOf(300, 260, 2, 2), listOf(color.width, color.height, color.columns, color.rows))
        assertEquals(ClipPixelKind.COLOR, color.kind); assertTrue(!color.initialize)
        val mask = ClipOffscreenAttribute.parse(ClipAttributeWriter.attribute(300, 260, ClipPixelKind.ALPHA, ClipAttributeWriter.Init.MaskShown))
        assertEquals(ClipPixelKind.ALPHA, mask.kind); assertTrue(mask.initialize); assertEquals(255, mask.initAlpha)
        val paper = ClipOffscreenAttribute.parse(ClipAttributeWriter.attribute(10, 10, ClipPixelKind.COLOR,
            ClipAttributeWriter.Init.Paper(ClipAttributeWriter.rgba(0xFFF4EBDDL))))
        assertEquals(0xFFF4EBDD.toInt(), paper.initArgb)
    }

    @Test fun blocksReadBackWithTheReaderAndCarryTheBlockChecksum() {
        val width = 300; val height = 260
        fun pixel(x: Int, y: Int) = if ((x + y) % 3 == 0) 0 else ClipPixels.premultiply((x * 7) % 256, x % 256, y % 256, 90)
        val levels = ClipPyramid(width, height, ClipPixelKind.COLOR, temp.root).encodeArgb { top, rows, w, out ->
            for (y in 0 until rows) for (x in 0 until w) out[y * w + x] = pixel(x, top + y)
        }
        val level = levels.first()
        val attribute = ClipOffscreenAttribute.parse(ClipAttributeWriter.attribute(width, height, ClipPixelKind.COLOR, ClipAttributeWriter.Init.None, level.blockSizes))
        val chunk = ClipExternalChunk("x", 0, 0, level.file.length())
        val argb = IntArray(65_536)
        var blocks = 0
        RandomAccessFile(level.file, "r").use { file ->
            ClipBlockReader(attribute).read(file, chunk) { column, row, raw ->
                blocks++
                ClipPixels.decodeArgb(ClipPixelKind.COLOR, requireNotNull(raw), argb)
                for (y in 0 until minOf(256, height - row * 256)) for (x in 0 until minOf(256, width - column * 256)) {
                    val e = pixel(column * 256 + x, row * 256 + y); val a = argb[y * 256 + x]
                    for (s in listOf(24, 16, 8, 0)) assertTrue("$x,$y", kotlin.math.abs((e ushr s and 255) - (a ushr s and 255)) <= 2)
                }
            }
        }
        assertEquals(4, blocks)
        // Checksums at the end of the payload equal the Adler-32 the reader fixtures compute per record.
        val bytes = level.file.readBytes()
        var offset = 0
        val expected = level.blockSizes.map { size -> ClipFixtures.checksum(bytes.copyOfRange(offset, offset + size)).toInt().also { offset += size } }
        val tail = ByteBuffer.wrap(bytes, bytes.size - 4 * expected.size, 4 * expected.size)
        assertEquals(expected, List(expected.size) { tail.getInt() })
        levels.forEach { it.file.delete() }
    }

    @Test fun theTemplatesOwnChecksumIsAdler32OfLengthAndZlib() {
        val template = File("src/main/assets/clip/blank_template.clip")
        val container = ClipContainer.open(template)
        // The empty raster layer's thumbnail: four blocks, block 2 stored.
        val chunk = requireNotNull(container.chunk("extrnlid2F80607814F94048BC58C3ADE021211E"))
        val payload = RandomAccessFile(template, "r").use { f -> ByteArray(chunk.dataSize.toInt()).also { f.seek(chunk.dataOffset); f.readFully(it) } }
        val data = ByteBuffer.wrap(payload)
        var p = 0; val sums = mutableListOf<Int>()
        repeat(4) { val size = data.getInt(p); val record = payload.copyOfRange(p, p + size)
            sums += if (size == ClipBlockReader.EMPTY_RECORD) 0 else ClipFixtures.checksum(record).toInt(); p += size }
        val stored = List(4) { data.getInt(payload.size - 16 + it * 4) }
        assertEquals(stored, sums)
        assertTrue(stored[2] != 0)
    }

    @Test fun planKeepsStructureAndCorrections() {
        val frame = InkLayer(id = "frame", name = "frame", role = LayerRole.FOLDER, frame = app.inkloom.document.FrameBorder(frames = emptyList()))
        val page = InkPage(width = 100f, height = 100f, background = PageBackground.Paper(0xFF336699, PaperPattern.GRID), layers = listOf(
            InkLayer(name = "Paper", role = LayerRole.BACKGROUND),
            InkLayer(name = "inside", parentId = "frame"),
            InkLayer(name = "outside", parentId = "frame", outsideFrame = true),
            frame,
            InkLayer(name = "glow", blendMode = LayerBlendMode.GLOW_DODGE),
        ))
        val plan = ClipExportPlanner.plan(page, 100, 100, 300f, includeBackground = true)
        assertEquals(listOf("Paper", "frame", "outside", "glow"), plan.layers.map { it.name })
        assertEquals(listOf("inside"), plan.layers[1].children.map { it.name })
        assertEquals(0xFF336699L, plan.paperArgb)
        assertEquals(10, plan.layers.last().composite)
        assertEquals(LayerBlendMode.entries.toSet(), ClipExportPlanner.COMPOSITE.keys)
        // Adjustment layers are kept as correction layers with their settings.
        val corrected = ClipExportPlanner.plan(page.copy(layers = page.layers + InkLayer(name = "curve", role = LayerRole.ADJUSTMENT,
            adjustment = LayerAdjustment(kind = LayerAdjustmentKind.INVERT))), 100, 100, 300f, true)
        assertEquals(LayerAdjustmentKind.INVERT, corrected.layers.last().adjustment?.kind)
        assertEquals(null, plan.layers.last().adjustment)
    }
}
