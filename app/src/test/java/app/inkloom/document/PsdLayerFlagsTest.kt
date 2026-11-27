package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lock flags, colour labels (`lclr`) and open/closed groups written to PSD and read back. */
class PsdLayerFlagsTest {
    private fun roundTrip(block: (PsdStreamWriter) -> Unit): PsdRasterCodec.Image {
        val out = ByteArrayOutputStream()
        PsdStreamWriter(8, 8).use { psd -> block(psd); psd.finish(out, PsdRows.Argb8 { _, row -> row.fill(-1) }) }
        val file = File.createTempFile("flags", ".psd")
        try { file.writeBytes(out.toByteArray()); return PsdRasterCodec.read(file) } finally { file.delete() }
    }

    private val pixels: (Int, IntArray) -> Unit = { _, row -> row.fill(0xff102030.toInt()) }

    @Test fun locksLabelsAndGroupStateSurvive() {
        val image = roundTrip { psd ->
            psd.add(PsdRasterCodec.Layer("lock", 0, 0, 2, 2, locked = true, colorLabel = 1), pixels, null)
            psd.add(PsdRasterCodec.Layer("alpha", 0, 0, 2, 2, alphaLock = true, colorLabel = 7), pixels, null)
            psd.add(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3), null, null)
            psd.add(PsdRasterCodec.Layer("inner", 0, 0, 2, 2), pixels, null)
            psd.add(PsdRasterCodec.Layer("closed", section = 2, colorLabel = 5), null, null)
            psd.add(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3), null, null)
            psd.add(PsdRasterCodec.Layer("open", section = 1, locked = true), null, null)
        }
        val byName = image.layers.associateBy { it.name }
        byName.getValue("lock").let { assertTrue(it.locked); assertFalse(it.alphaLock); assertEquals(1, it.colorLabel) }
        byName.getValue("alpha").let { assertFalse(it.locked); assertTrue(it.alphaLock); assertEquals(7, it.colorLabel) }
        byName.getValue("closed").let { assertEquals(2, it.section); assertEquals(5, it.colorLabel) }
        byName.getValue("open").let { assertEquals(1, it.section); assertTrue(it.locked); assertEquals(0, it.colorLabel) }
        assertEquals(0, byName.getValue("inner").colorLabel)
    }

    @Test fun labelIndicesFollowPhotoshop() {
        assertEquals(listOf(LayerPaletteColor.NONE, LayerPaletteColor.RED, LayerPaletteColor.ORANGE, LayerPaletteColor.YELLOW,
            LayerPaletteColor.GREEN, LayerPaletteColor.BLUE, LayerPaletteColor.VIOLET, LayerPaletteColor.GRAY), (0..7).map(PsdRasterCodec::label))
        LayerPaletteColor.entries.forEach { assertEquals(it, PsdRasterCodec.label(PsdRasterCodec.labelIndex(it))) }
        assertEquals(LayerPaletteColor.NONE, PsdRasterCodec.label(12))
    }
}
