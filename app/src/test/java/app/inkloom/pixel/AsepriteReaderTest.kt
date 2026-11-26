package app.inkloom.pixel

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AsepriteReaderTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun le(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    private fun chunk(type: Int, body: ByteArray) = le(6) { putInt(6 + body.size); putShort(type.toShort()) } + body

    private fun name(text: String) = le(2) { putShort(text.length.toShort()) } + text.toByteArray()

    /** A layer chunk: [flags] 1 visible, [kind] 0 pixels or 1 group, at [level]. */
    private fun layer(text: String, kind: Int, level: Int, flags: Int = 1) =
        chunk(0x2004, le(16) { putShort(flags.toShort()); putShort(kind.toShort()); putShort(level.toShort()); putShort(0); putShort(0); putShort(0); put(255.toByte()) } + name(text))

    /** A raw RGBA cel of [w] × [h] at ([x], [y]) on layer [index]. */
    private fun cel(index: Int, x: Int, y: Int, w: Int, h: Int, argb: IntArray) = chunk(0x2005,
        le(16 + 4) {
            putShort(index.toShort()); putShort(x.toShort()); putShort(y.toShort()); put(255.toByte()); putShort(0); putShort(0); position(16)
            putShort(w.toShort()); putShort(h.toShort())
        } + ByteArray(w * h * 4).also { bytes ->
            argb.forEachIndexed { i, p -> bytes[i * 4] = (p ushr 16).toByte(); bytes[i * 4 + 1] = (p ushr 8).toByte(); bytes[i * 4 + 2] = p.toByte(); bytes[i * 4 + 3] = (p ushr 24).toByte() }
        })

    private fun linked(index: Int, to: Int) = chunk(0x2005, le(16 + 2) {
        putShort(index.toShort()); putShort(0); putShort(0); put(255.toByte()); putShort(1); putShort(0); position(16); putShort(to.toShort())
    })

    private fun file(width: Int, height: Int, frames: List<Pair<Int, List<ByteArray>>>): ByteArray {
        val out = ByteArrayOutputStream()
        val body = frames.map { (duration, chunks) ->
            val content = chunks.fold(ByteArray(0)) { a, b -> a + b }
            le(16) { putInt(16 + content.size); putShort(0xF1FA.toShort()); putShort(chunks.size.toShort()); putShort(duration.toShort()); position(12); putInt(chunks.size) } + content
        }.fold(ByteArray(0)) { a, b -> a + b }
        out.write(le(128) {
            putInt(128 + body.size); putShort(0xA5E0.toShort()); putShort(frames.size.toShort()); putShort(width.toShort()); putShort(height.toShort())
            putShort(32); putInt(1)
        })
        out.write(body)
        return out.toByteArray()
    }

    @Test fun framesLayersGroupsTimesAndLinkedCelsAreRead() {
        // A group holding one layer, two frames; frame 2 links back to frame 1's cel.
        val bytes = file(4, 2, listOf(
            100 to listOf(layer("Body", 1, 0), layer("Ink", 0, 1), cel(1, 1, 0, 2, 1, intArrayOf(red, blue))),
            200 to listOf(linked(1, 0)),
        ))
        val read = AsepriteReader.read(bytes)
        assertEquals(4, read.width); assertEquals(2, read.height)
        assertEquals(listOf("Body", "Ink"), read.layers.map { it.name })
        assertTrue(read.layers[0].group); assertEquals(1, read.layers[1].level)
        assertEquals(listOf(100, 200), read.frames.map { it.durationMs })
        val expected = intArrayOf(0, red, blue, 0, 0, 0, 0, 0)
        assertArrayEquals("the cel is placed at its offset", expected, read.frames[0].cels.getValue(1))
        assertArrayEquals("the linked cel shows the same pixels", expected, read.frames[1].cels.getValue(1))
        assertArrayEquals(expected, read.flatten(1))
    }

    @Test fun hiddenGroupsHideTheirLayersWhenFlattened() {
        val bytes = file(2, 1, listOf(100 to listOf(layer("Hidden", 1, 0, flags = 0), layer("Ink", 0, 1), cel(1, 0, 0, 2, 1, intArrayOf(red, red)))))
        val read = AsepriteReader.read(bytes)
        assertFalse(1 in read.visibleLayers())
        assertArrayEquals(intArrayOf(0, 0), read.flatten(0))
    }

    @Test fun otherFilesAndTruncatedFilesFailCleanly() {
        assertThrows(AsepriteReader.FormatError::class.java) { AsepriteReader.read(ByteArray(200)) }
        val bytes = file(2, 1, listOf(100 to listOf(layer("Ink", 0, 0), cel(0, 0, 0, 2, 1, intArrayOf(red, red)))))
        assertThrows(Exception::class.java) { AsepriteReader.read(bytes.copyOf(bytes.size - 5)) }
    }

    @Test fun writtenFilesReadBackWithTheirLayersFramesAndTimes() {
        val a = IntArray(12).also { it[5] = red }
        val b = IntArray(12).also { it[0] = blue; it[11] = blue }
        val out = ByteArrayOutputStream()
        AsepriteWriter.write(out, 4, 3, listOf("Line", "Fill"), listOf(
            AsepriteWriter.Frame(120, listOf(a, b)),
            AsepriteWriter.Frame(240, listOf(b, null)),
        ))
        val read = AsepriteReader.read(out.toByteArray())
        assertEquals(listOf("Line", "Fill"), read.layers.map { it.name })
        assertEquals(listOf(120, 240), read.frames.map { it.durationMs })
        assertArrayEquals(a, read.frames[0].cels.getValue(0))
        assertArrayEquals(b, read.frames[0].cels.getValue(1))
        assertArrayEquals(b, read.frames[1].cels.getValue(0))
        assertFalse("an empty cel is left out", 1 in read.frames[1].cels)
    }

    @Test fun tagsAndTheirDirectionsRoundTrip() {
        val f = IntArray(4).also { it[0] = red }
        val out = ByteArrayOutputStream()
        AsepriteWriter.write(out, 2, 2, listOf("Ink"), List(3) { AsepriteWriter.Frame(100, listOf(f)) },
            listOf(AsepriteReader.Tag("Walk", 0, 1, 2), AsepriteReader.Tag("Idle", 2, 2, 1)))
        assertEquals(listOf(AsepriteReader.Tag("Walk", 0, 1, 2), AsepriteReader.Tag("Idle", 2, 2, 1)), AsepriteReader.read(out.toByteArray()).tags)
    }

    @Test fun pixelShapeRoundTripsThroughTheHeader() {
        val out = ByteArrayOutputStream()
        AsepriteWriter.write(out, 2, 2, listOf("Ink"), listOf(AsepriteWriter.Frame(100, listOf(IntArray(4).also { it[0] = red }))), pixelAspect = 2f)
        assertEquals(2f, AsepriteReader.read(out.toByteArray()).pixelAspect)
        val tall = ByteArrayOutputStream()
        AsepriteWriter.write(tall, 2, 2, listOf("Ink"), listOf(AsepriteWriter.Frame(100, listOf(IntArray(4).also { it[0] = red }))), pixelAspect = .5f)
        assertEquals(.5f, AsepriteReader.read(tall.toByteArray()).pixelAspect)
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val d = java.util.zip.Deflater(); d.setInput(bytes); d.finish()
        val out = ByteArray(bytes.size + 64); val n = d.deflate(out); d.end(); return out.copyOf(n)
    }

    private fun rgba(vararg argb: Int) = ByteArray(argb.size * 4).also { bytes ->
        argb.forEachIndexed { i, p -> bytes[i * 4] = (p ushr 16).toByte(); bytes[i * 4 + 1] = (p ushr 8).toByte(); bytes[i * 4 + 2] = p.toByte(); bytes[i * 4 + 3] = (p ushr 24).toByte() }
    }

    @Test fun tilemapLayersOpenAsTheirTiles() {
        // A tileset of 2 × 2 tiles: tile 0 empty, tile 1 red on its left column.
        val tiles = deflate(rgba(0, 0, 0, 0, red, 0, red, 0))
        val tileset = chunk(0x2023, le(4 + 4 + 4 + 2 + 2 + 2 + 14) { putInt(0); putInt(2); putInt(2); putShort(2); putShort(2); putShort(1) } +
            name("Tiles") + le(4) { putInt(tiles.size) } + tiles)
        val layerChunk = chunk(0x2004, le(16) { putShort(1); putShort(2); putShort(0); putShort(0); putShort(0); putShort(0); put(255.toByte()) } +
            name("Map") + le(4) { putInt(0) })
        // Two tiles across: tile 1, then tile 1 flipped left-right.
        val ids = deflate(le(8) { putInt(1); putInt(1 or 0x20000000) })
        val celChunk = chunk(0x2005, le(16 + 2 + 2 + 2 + 4 * 4 + 10) {
            putShort(0); putShort(0); putShort(0); put(255.toByte()); putShort(3); putShort(0); position(16)
            putShort(2); putShort(1); putShort(32); putInt(0x1fffffff); putInt(0x20000000); putInt(0x40000000); putInt(0x80000000.toInt())
        } + ids)
        val read = AsepriteReader.read(file(4, 2, listOf(100 to listOf(tileset, layerChunk, celChunk))))
        assertArrayEquals(intArrayOf(red, 0, 0, red, red, 0, 0, red), read.frames[0].cels.getValue(0))
    }

    @Test fun tilemapLayersAreWrittenAndReadBackAsTheSamePixels() {
        // 4 × 2 of 2 × 2 tiles: a tile and its mirror image.
        val layer = intArrayOf(red, blue, blue, red,
                               red, red, red, red)
        val set = Tilesets.sync(app.inkloom.document.PageTileset(2), layer, 4, 2)
        val ids = requireNotNull(Tilesets.ids(set, layer, 4, 2))
        assertArrayEquals(intArrayOf(1, 1 or 0x20000000), ids)
        val out = ByteArrayOutputStream()
        AsepriteWriter.write(out, 4, 2, listOf("Map"), listOf(AsepriteWriter.Frame(100, listOf(layer))),
            tilemap = AsepriteWriter.Tilemap(2, Tilesets.tiles(set), 2, 1, mapOf(0 to ids)))
        val read = AsepriteReader.read(out.toByteArray())
        assertEquals(0, read.layers.single().tileset)
        assertArrayEquals(layer, read.frames[0].cels.getValue(0))
    }
}
