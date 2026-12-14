package app.inkloom.engine.v5.surface

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The tile mask against a plain page-sized alpha array: every write, compose, fill and invert, and
 * undo and redo through all of them, give the same alpha, while tiles holding one alpha share one
 * array and a composed copy shares the source's arrays instead of copying them.
 */
class MaskTileSharingTest {
    private val width = 300
    private val height = 200
    private val tile = 64

    private fun compose(destination: Int, source: Int, mode: MaskComposeMode): Int = when (mode) {
        MaskComposeMode.REPLACE -> source
        MaskComposeMode.ADD -> source + ((destination * (255 - source) + 127) / 255)
        MaskComposeMode.SUBTRACT -> (destination * (255 - source) + 127) / 255
        MaskComposeMode.INTERSECT -> (destination * source + 127) / 255
    }

    private fun MaskTileSurface.alpha(): IntArray =
        snapshot().copyAlpha(PixelRect(0, 0, width, height)).let { bytes -> IntArray(bytes.size) { bytes[it].toInt() and 0xff } }

    private fun randomRect(random: Random): PixelRect {
        val left = random.nextInt(width); val top = random.nextInt(height)
        return PixelRect(left, top, random.nextInt(left + 1, width + 1), random.nextInt(top + 1, height + 1))
    }

    /** Incoming alpha that is noise, one value, or a solid block with a ragged edge. */
    private fun incoming(random: Random, rect: PixelRect): ByteArray {
        val size = rect.width * rect.height
        return when (random.nextInt(4)) {
            0 -> ByteArray(size) { random.nextInt(256).toByte() }
            1 -> ByteArray(size) { 255.toByte() }
            2 -> ByteArray(size) { 0 }
            else -> ByteArray(size) { index -> if (index % rect.width < rect.width - 3) 255.toByte() else random.nextInt(256).toByte() }
        }
    }

    @Test fun randomEditsUndoAndRedoMatchAPlainAlphaArray() {
        val random = Random(20261214)
        val surface = MaskTileSurface(width, height, tile)
        var model = IntArray(width * height)
        val states = mutableListOf(model.copyOf())
        val records = mutableListOf<MaskTileTransactionRecord>()
        repeat(300) { step ->
            val write = surface.beginWrite("step $step")
            val mode = MaskComposeMode.entries[random.nextInt(4)]
            when (random.nextInt(6)) {
                0 -> {
                    val x = random.nextInt(width); val y = random.nextInt(height); val alpha = random.nextInt(256)
                    write.setAlpha(x, y, alpha); model[y * width + x] = alpha
                }
                1, 2 -> {
                    val rect = randomRect(random); val alpha = incoming(random, rect)
                    write.composeAlpha(rect, alpha, mode = mode)
                    for (y in rect.top until rect.bottom) for (x in rect.left until rect.right)
                        model[y * width + x] = compose(model[y * width + x], alpha[(y - rect.top) * rect.width + x - rect.left].toInt() and 0xff, mode)
                }
                3 -> {
                    // Another selection, its default either way, composed in.
                    val other = MaskTileSurface(width, height, tile, initialDefaultAlpha = if (random.nextBoolean()) 0 else 255)
                    val otherModel = IntArray(width * height) { other.defaultAlpha }
                    other.beginWrite("other").run {
                        repeat(3) {
                            val rect = randomRect(random); val alpha = incoming(random, rect)
                            replaceAlpha(rect, alpha)
                            for (y in rect.top until rect.bottom) for (x in rect.left until rect.right)
                                otherModel[y * width + x] = alpha[(y - rect.top) * rect.width + x - rect.left].toInt() and 0xff
                        }
                        commit().close()
                    }
                    write.composeSurface(other.snapshot(), mode)
                    model = IntArray(model.size) { compose(model[it], otherModel[it], mode) }
                }
                4 -> { val alpha = listOf(0, 255, random.nextInt(256))[random.nextInt(3)]; write.fill(alpha); model.fill(alpha) }
                else -> { write.invert(); model = IntArray(model.size) { 255 - model[it] } }
            }
            records += write.commit()
            states += model.copyOf()
            assertArrayEquals("step $step", model, surface.alpha())
        }
        records.indices.reversed().forEach { index ->
            surface.apply(records[index], MaskTileSurface.HistoryDirection.UNDO)
            assertArrayEquals("undo $index", states[index], surface.alpha())
        }
        records.indices.forEach { index ->
            surface.apply(records[index], MaskTileSurface.HistoryDirection.REDO)
            assertArrayEquals("redo $index", states[index + 1], surface.alpha())
        }
    }

    @Test fun tilesHoldingOneAlphaShareOneArrayAndCostNothing() {
        val surface = MaskTileSurface(256, 256, tile)
        surface.beginWrite("solid with an edge").run {
            replaceAlpha(PixelRect(0, 0, 256, 256), ByteArray(256 * 256) { index -> if (index % 256 < 200) 255.toByte() else 0 })
            commit().close()
        }
        val snapshot = surface.snapshot()
        assertEquals(255, snapshot.uniformAlphaAt(PixelTileKey(0, 0)))
        assertSame(UniformMaskTiles.of(tile, 255), snapshot.tileAlpha(PixelTileKey(0, 0)))
        assertEquals(255, snapshot.uniformAlphaAt(PixelTileKey(2, 3)))
        assertTrue("the edge column varies", snapshot.uniformAlphaAt(PixelTileKey(3, 0)) < 0)
        // Only the column of tiles the edge crosses (x 192..255, edge at 200) has alpha of its own.
        assertEquals(4L * tile * tile, surface.retainedByteSize)
        surface.beginWrite("invert").run { invert(); commit().close() }
        assertSame(UniformMaskTiles.of(tile, 0), surface.snapshot().tileAlpha(PixelTileKey(0, 0)))
        assertEquals(4L * tile * tile, surface.retainedByteSize)
    }

    @Test fun aComposedCopySharesTheSourcesArraysAndAnUnchangedReplaceRecordsNothing() {
        val source = MaskTileSurface(width, height, tile)
        source.beginWrite("source").run {
            replaceAlpha(PixelRect(10, 10, 250, 170), ByteArray(240 * 160) { index -> (index * 7 % 256).toByte() })
            commit().close()
        }
        val copy = MaskTileSurface(width, height, tile)
        copy.beginWrite("copy").run { clear(); composeSurface(source.snapshot(), MaskComposeMode.ADD); commit().close() }
        val key = PixelTileKey(1, 1)
        assertSame(source.snapshot().tileAlpha(key), copy.snapshot().tileAlpha(key))
        val record = copy.beginWrite("same again").run { clear(); composeSurface(source.snapshot(), MaskComposeMode.ADD); commit() }
        assertEquals("replacing a selection with itself changes no tile", 0, record.changedTileCount)
    }
}
