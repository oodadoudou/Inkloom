package app.inkloom.document

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PSD adjustment layers (`curv`, `levl`) as sample files export their correction layers
 * (docs/clip-psd-format.md §8). The fixtures psd/sample_channels.psd and .psb are exports of
 * channels.clip: paper, an empty 圖層 1, a tone curve whose green channel goes through
 * (0.504, 0.297), and levels whose blue output white is 0xC652 (198 of 255).
 */
class PsdAdjustmentTest {
    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** The sample's `curv` block: green (64 → 38) on an otherwise identity curve set. */
    private val sampleCurves = hex("0000010000000f00020000000000ff00ff00020000000000ff00ff0003000000000026004000ff00ff00020000000000ff00ff000000")

    /** The sample's `levl` block: 29 records, blue output white 198, then its short extension. */
    private val sampleLevels = hex("0002" + (0 until 29).joinToString("") { if (it == 3) "0000" + "00ff" + "0000" + "00c6" + "0064" else "000000ff000000ff0064" } +
        "6c7300030021" + "000000ff000000ff0064".repeat(3) + "0000")

    @Test fun sampleCurvesDecode() {
        val adjustment = requireNotNull(PsdAdjustment.decode("curv", sampleCurves))
        assertEquals(LayerAdjustmentKind.CURVES, adjustment.kind)
        val identity = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f))
        assertEquals(identity, adjustment.curve); assertEquals(identity, adjustment.redCurve); assertEquals(identity, adjustment.blueCurve)
        assertEquals(listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(64 / 255f, 38 / 255f), AdjustmentCurvePoint(1f, 1f)), adjustment.greenCurve)
        assertTrue(adjustment.curveSmooth && adjustment.greenCurveSmooth)
    }

    @Test fun sampleLevelsDecode() {
        val adjustment = requireNotNull(PsdAdjustment.decode("levl", sampleLevels))
        assertEquals(LayerAdjustmentKind.LEVELS, adjustment.kind)
        assertEquals(0f, adjustment.inputBlack); assertEquals(1f, adjustment.inputGamma); assertEquals(1f, adjustment.outputWhite)
        assertEquals(AdjustmentLevels(), adjustment.redLevels); assertEquals(AdjustmentLevels(), adjustment.greenLevels)
        assertEquals(AdjustmentLevels(outputWhite = 198 / 255f), adjustment.blueLevels)
    }

    @Test fun encodingMatchesTheSampleBytes() {
        assertArrayEquals(sampleCurves, PsdAdjustment.encode(requireNotNull(PsdAdjustment.decode("curv", sampleCurves)))?.second)
        assertArrayEquals(sampleLevels, PsdAdjustment.encode(requireNotNull(PsdAdjustment.decode("levl", sampleLevels)))?.second)
        assertEquals("curv", PsdAdjustment.encode(LayerAdjustment(kind = LayerAdjustmentKind.CURVES))?.first)
        assertEquals("levl", PsdAdjustment.encode(LayerAdjustment(kind = LayerAdjustmentKind.LEVELS))?.first)
    }

    @Test fun valuesRoundTripAtPhotoshopPrecision() {
        val levels = LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = 20 / 255f, inputGamma = 1.5f, inputWhite = 230 / 255f,
            outputBlack = 10 / 255f, outputWhite = 240 / 255f, redLevels = AdjustmentLevels(inputGamma = .7f))
        assertEquals(levels, PsdAdjustment.decode("levl", requireNotNull(PsdAdjustment.encode(levels)).second))
        val curve = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(128 / 255f, 166 / 255f), AdjustmentCurvePoint(1f, 1f))
        val curves = LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curve = curve, redCurve = listOf(AdjustmentCurvePoint(0f, 1f), AdjustmentCurvePoint(128 / 255f, 89 / 255f), AdjustmentCurvePoint(1f, 0f)),
            curveSmooth = true, redCurveSmooth = true, greenCurveSmooth = true, blueCurveSmooth = true)
        val read = requireNotNull(PsdAdjustment.decode("curv", requireNotNull(PsdAdjustment.encode(curves)).second))
        assertEquals(curve, read.curve); assertEquals(curves.redCurve, read.redCurve)
    }

    @Test fun otherKindsAndDamagedBlocksAreNotAdjustments() {
        assertNull(PsdAdjustment.encode(LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE)))
        assertNull(PsdAdjustment.decode("post", byteArrayOf(0, 4, 0, 0)))
        assertNull(PsdAdjustment.decode("curv", sampleCurves.copyOf(12)))
        assertNull(PsdAdjustment.decode("levl", sampleLevels.copyOf(20)))
        assertNull(PsdAdjustment.decode("curv", ByteArray(0)))
    }

    @Test fun sampledPsdAndPsbExportsReadWithTheirAdjustments() = listOf("psd", "psb").forEach { extension ->
        val file = File.createTempFile("sample_channels", ".$extension")
        try {
            file.writeBytes(requireNotNull(PsdAdjustmentTest::class.java.getResourceAsStream("/psd/sample_channels.$extension")) { "fixture $extension missing" }.use { it.readBytes() })
            val image = PsdRasterCodec.read(file)
            assertEquals(1000, image.width); assertEquals(1000, image.height); assertEquals(350f, image.dpi, .01f)
            assertEquals(listOf("紙張", "圖層 1", "色調曲線 1", "色階 1"), image.layers.map { it.name })
            image.layers.forEach { assertTrue(it.visible); assertEquals(255, it.opacity); assertEquals("norm", it.blend); assertFalse(it.clipped || it.locked || it.alphaLock) }
            val paper = image.layers[0]
            assertEquals(1000, paper.width); assertTrue(paper.pixels.all { it == -1 }); assertNull(paper.adjustment)
            assertEquals(0, image.layers[1].width); assertNull(image.layers[1].adjustment)
            val curves = requireNotNull(image.layers[2].adjustment)
            assertEquals(AdjustmentCurvePoint(64 / 255f, 38 / 255f), curves.greenCurve[1])
            assertEquals(198 / 255f, requireNotNull(image.layers[3].adjustment).blueLevels.outputWhite)
            image.layers.drop(2).forEach { assertEquals(255, it.maskDefault); assertEquals(0, it.maskWidth) }
        } finally { file.delete() }
    }
}

/** Adjustment layers written as the samples hold them: no pixels, five empty channels, a 0 × 0 white mask, then the block. */
class PsdAdjustmentWriteTest {
    private fun write(large: Boolean, block: (PsdStreamWriter) -> Unit): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        PsdStreamWriter(8, 8, format = PsdFormat(large, 8, PsdColorMode.RGB)).use { psd -> block(psd); psd.finish(out, PsdRows.Argb8 { _, row -> row.fill(-1) }) }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray): PsdRasterCodec.Image {
        val file = File.createTempFile("adjust", ".psd")
        try { file.writeBytes(bytes); return PsdRasterCodec.read(file) } finally { file.delete() }
    }

    private val levels = LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = 20 / 255f, inputGamma = 1.4f, blueLevels = AdjustmentLevels(outputWhite = 198 / 255f))
    private val curves = LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curveSmooth = true, redCurveSmooth = true, greenCurveSmooth = true, blueCurveSmooth = true,
        greenCurve = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(64 / 255f, 38 / 255f), AdjustmentCurvePoint(1f, 1f)))

    @Test fun adjustmentsRoundTripInPsdAndPsb() = listOf(false, true).forEach { large ->
        val image = read(write(large) { psd ->
            psd.add(PsdRasterCodec.Layer("base", 0, 0, 2, 2), { _, row -> row.fill(0xff336699.toInt()) }, null)
            psd.add(PsdRasterCodec.Layer("色階 1", adjustment = levels, clipped = true, visible = false), null, null)
            psd.add(PsdRasterCodec.Layer("色調曲線 1", adjustment = curves, maskTop = 0, maskLeft = 0, maskWidth = 8, maskHeight = 8), null) { y, row -> row.fill(if (y < 4) 0 else -1) }
        })
        assertEquals(listOf("base", "色階 1", "色調曲線 1"), image.layers.map { it.name })
        image.layers[1].let { assertEquals(levels, it.adjustment); assertTrue(it.clipped); assertFalse(it.visible); assertEquals(0, it.width); assertEquals(255, it.maskDefault); assertEquals(0, it.maskWidth) }
        image.layers[2].let { assertEquals(curves, it.adjustment); assertEquals(8, it.maskWidth); assertEquals(0, it.mask!![0].toInt()); assertEquals(-1, it.mask!![63].toInt()) }
    }

    @Test fun recordLayoutMatchesTheFormat() {
        val bytes = write(true) { psd -> psd.add(PsdRasterCodec.Layer("c", adjustment = curves), null, null) }
        val data = java.nio.ByteBuffer.wrap(bytes)
        val at = (0 until bytes.size - 4).first { bytes[it] == 'c'.code.toByte() && bytes[it - 1] == 1.toByte() } // the Pascal name
        // Back from the name: blending ranges (0), the 20-byte mask: rect 0, default 255, flags 0.
        assertEquals(0, data.getInt(at - 5)); assertEquals(20, data.getInt(at - 29))
        (0 until 4).forEach { assertEquals(0, data.getInt(at - 25 + it * 4)) }
        assertEquals(255, bytes[at - 9].toInt() and 255); assertEquals(0, bytes[at - 8].toInt())
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.indexOf("8BIMcurv") in at until text.indexOf("8BIMluni"))
        // Five channels (-1, 0, 1, 2, -2) of two bytes each: rect 0 → 16 bytes of zero, then the count.
        val record = (0 until at).last { data.getShort(it) == 5.toShort() && (0 until 16).all { k -> bytes[it - 16 + k] == 0.toByte() } }
        assertEquals(listOf(-1, 0, 1, 2, -2), (0 until 5).map { data.getShort(record + 2 + it * 10).toInt() })
        (0 until 5).forEach { assertEquals(2L, data.getLong(record + 4 + it * 10)) }
    }

    @Test fun otherKindsAreRefused() {
        val error = runCatching { write(false) { psd -> psd.add(PsdRasterCodec.Layer("p", adjustment = LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE)), null, null) } }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
