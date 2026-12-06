package app.inkloom.document.clip

import app.inkloom.document.AdjustmentCurvePoint
import app.inkloom.document.AdjustmentLevels
import app.inkloom.document.GradientColorStop
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Correction-layer BLOBs exactly as sample .clip files hold them (samples flags2, tags, channels). */
class ClipCorrectionTest {
    private fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Levels as .clip stores them: 32 entries, each defaulting to (0, 0x7FFF, 0xFFFF, 0, 0xFFFF). */
    private fun levelsBlob(changes: Map<Int, List<Int>>): ByteArray {
        val buffer = ByteBuffer.allocate(8 + 320).putInt(2).putInt(320)
        for (i in 0 until 32) (changes[i] ?: listOf(0, 0x7FFF, 0xFFFF, 0, 0xFFFF)).forEach { buffer.putShort(it.toShort()) }
        return buffer.array()
    }

    private fun curveBlob(changes: Map<Int, List<Pair<Int, Int>>>): ByteArray {
        val buffer = ByteBuffer.allocate(8 + 4160).putInt(3).putInt(4160)
        for (i in 0 until 32) {
            val points = changes[i] ?: listOf(0 to 0, 0xFFFF to 0xFFFF)
            buffer.putShort(points.size.toShort())
            for (k in 0 until 32) { val p = points.getOrNull(k); buffer.putShort((p?.first ?: 0).toShort()); buffer.putShort((p?.second ?: 0).toShort()) }
        }
        return buffer.array()
    }

    @Test fun posterizeBinarizeAndInvert() {
        assertEquals(LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE, posterizeLevels = 5), ClipCorrection.decode(hex("000000070000000400000005")))
        assertEquals(LayerAdjustment(kind = LayerAdjustmentKind.THRESHOLD, threshold = 130 / 255f), ClipCorrection.decode(hex("000000080000000400000082")))
        assertEquals(LayerAdjustment(kind = LayerAdjustmentKind.INVERT), ClipCorrection.decode(hex("0000000600000000")))
    }

    @Test fun brightnessContrastAndHueSaturation() {
        val bc = requireNotNull(ClipCorrection.decode(hex("000000010000000800000003FFFFFFFE")))
        assertEquals(LayerAdjustmentKind.BRIGHTNESS_CONTRAST, bc.kind); assertEquals(.03f, bc.brightness, 1e-6f); assertEquals(-.02f, bc.contrast, 1e-6f)
        val hsl = requireNotNull(ClipCorrection.decode(hex("000000040000000C00000004FFFFFFFD00000002")))
        assertEquals(LayerAdjustmentKind.HUE_SATURATION, hsl.kind)
        assertEquals(4f, hsl.hueDegrees); assertEquals(-.03f, hsl.saturation, 1e-6f); assertEquals(.02f, hsl.luminosity, 1e-6f)
    }

    @Test fun levelsMasterAndBlueChannel() {
        // flags2: RGB black point 0x246D with the mid point following (0x9235); channels: blue output white 0xC652.
        val master = requireNotNull(ClipCorrection.decode(levelsBlob(mapOf(0 to listOf(0x246D, 0x9235, 0xFFFF, 0, 0xFFFF)))))
        assertEquals(LayerAdjustmentKind.LEVELS, master.kind)
        assertEquals(0x246D / 65535f, master.inputBlack, 1e-6f); assertEquals(1f, master.inputGamma, .01f); assertEquals(1f, master.inputWhite)
        assertEquals(AdjustmentLevels(), master.blueLevels.copy(inputGamma = 1f))
        val blue = requireNotNull(ClipCorrection.decode(levelsBlob(mapOf(3 to listOf(0, 0x7FFF, 0xFFFF, 0, 50770))))).blueLevels
        assertEquals(50770 / 65535f, blue.outputWhite, 1e-6f); assertEquals(1f, blue.inputGamma, .01f)
        // A mid point a quarter of the way up brightens: gamma 2.
        val bright = requireNotNull(ClipCorrection.decode(levelsBlob(mapOf(0 to listOf(0, 0x3FFF, 0xFFFF, 0, 0xFFFF)))))
        assertEquals(2f, bright.inputGamma, .01f)
    }

    @Test fun toneCurveMasterAndGreenChannel() {
        val master = requireNotNull(ClipCorrection.decode(curveBlob(mapOf(0 to listOf(0 to 0, 0x80F6 to 0xB128, 0xFFFF to 0xFFFF)))))
        assertEquals(LayerAdjustmentKind.CURVES, master.kind)
        assertEquals(3, master.curve.size); assertEquals(0x80F6 / 65535f, master.curve[1].input, 1e-6f); assertEquals(0xB128 / 65535f, master.curve[1].output, 1e-6f)
        assertEquals(listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f)), master.greenCurve)
        val green = requireNotNull(ClipCorrection.decode(curveBlob(mapOf(2 to listOf(0 to 0, 16507 to 9735, 0xFFFF to 0xFFFF))))).greenCurve
        assertEquals(16507 / 65535f, green[1].input, 1e-6f); assertEquals(9735 / 65535f, green[1].output, 1e-6f)
    }

    @Test fun colorBalanceRanges() {
        // flags2: midtones cyan–red 29, preserve luminosity on; tags: shadows yellow–blue 37, highlights magenta–green −25, preserve off.
        val mid = requireNotNull(ClipCorrection.decode(hex("0000000500000028000000010000000000000000000000000000001D0000000000000000000000000000000000000000")))
        assertEquals(LayerAdjustmentKind.COLOR_BALANCE, mid.kind); assertEquals(.145f, mid.midtonesRed, 1e-6f); assertEquals(0f, mid.shadowsBlue)
        val split = requireNotNull(ClipCorrection.decode(hex("00000005000000280000000000000000000000000000002500000000000000000000000000000000FFFFFFE700000000")))
        assertEquals(.185f, split.shadowsBlue, 1e-6f); assertEquals(-.125f, split.highlightsGreen, 1e-6f); assertEquals(0f, split.midtonesRed)
    }

    @Test fun gradientMapStops() {
        val plain = requireNotNull(ClipCorrection.decode(hex("000000090000005400000050000000180000001C00000002000000100000000100000003" +
            "000000000000000000000000FFFFFFFF000000000000000000000000" + "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF000000000000800000000000")))
        assertEquals(listOf(GradientColorStop(0f, 0xFF000000L), GradientColorStop(1f, 0xFFFFFFFFL)), plain.gradient)
        val green = requireNotNull(ClipCorrection.decode(hex("00000009000000C4000000C0000000180000001C00000006000000100000000100000003" +
            "737373737373737373737373FFFFFFFF000000000000000000000000" + "404040405555555556565656FFFFFFFF0000000000000C8D00000000" +
            "1F1F1F1F4F4F4F4F4F4F4F4FFFFFFFFF000000000000191900000000" + "6B6B6B6BD1D1D1D189898989FFFFFFFF000000000000404000000000" +
            "DBDBDBDBEFEFEFEFAFAFAFAFFFFFFFFF00000000000070F100000000" +
            "FEFEFEFEFFFFFFFFEBEBEBEBFFFFFFFF000000000000800000000000")))
        assertEquals(6, green.gradient.size)
        assertEquals(GradientColorStop(0f, 0xFF737373L), green.gradient[0])
        assertEquals(GradientColorStop(0x0C8D / 32768f, 0xFF405556L), green.gradient[1])
        assertEquals(GradientColorStop(1f, 0xFFFEFFEBL), green.gradient[5])
    }

    @Test fun unknownOrDamagedBlobsAreNull() {
        assertNull(ClipCorrection.decode(hex("0000000A00000000")))
        assertNull(ClipCorrection.decode(hex("0000000700000000")))
        assertNull(ClipCorrection.decode(hex("00000002000000140000")))
        assertNull(ClipCorrection.decode(hex("0000000100000004")))
        assertNull(ClipCorrection.decode(null))
    }

    @Test fun everyInkloomKindRoundTrips() {
        val samples = listOf(
            LayerAdjustment(kind = LayerAdjustmentKind.BRIGHTNESS_CONTRAST, brightness = .25f, contrast = -.4f),
            LayerAdjustment(kind = LayerAdjustmentKind.HUE_SATURATION, hueDegrees = -30f, saturation = .5f, luminosity = -.1f),
            LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE, posterizeLevels = 6),
            LayerAdjustment(kind = LayerAdjustmentKind.INVERT),
            LayerAdjustment(kind = LayerAdjustmentKind.THRESHOLD, threshold = 100 / 255f),
            LayerAdjustment(kind = LayerAdjustmentKind.COLOR_BALANCE, shadowsRed = .1f, midtonesGreen = -.2f, highlightsBlue = .35f),
            LayerAdjustment(kind = LayerAdjustmentKind.GRADIENT_MAP, gradient = listOf(GradientColorStop(0f, 0xFF102030L),
                GradientColorStop(.5f, 0x80FF8000L), GradientColorStop(1f, 0xFFF0F0E0L))),
        )
        samples.forEach { assertEquals(it, ClipCorrection.decode(ClipCorrection.encode(it))) }
        val levels = LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = .1f, inputGamma = 1.6f, inputWhite = .9f,
            outputBlack = .05f, outputWhite = .95f, redLevels = AdjustmentLevels(outputWhite = .8f))
        val back = requireNotNull(ClipCorrection.decode(ClipCorrection.encode(levels)))
        assertEquals(.1f, back.inputBlack, 1e-4f); assertEquals(1.6f, back.inputGamma, .01f); assertEquals(.95f, back.outputWhite, 1e-4f)
        assertEquals(.8f, back.redLevels.outputWhite, 1e-4f); assertEquals(1f, back.greenLevels.outputWhite, 1e-4f)
        val curves = LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curve = listOf(AdjustmentCurvePoint(0f, .1f), AdjustmentCurvePoint(.5f, .7f),
            AdjustmentCurvePoint(1f, 1f)), curveSmooth = true, redCurveSmooth = true, greenCurveSmooth = true, blueCurveSmooth = true)
        val curveBack = requireNotNull(ClipCorrection.decode(ClipCorrection.encode(curves)))
        assertEquals(.7f, curveBack.curve[1].output, 1e-4f); assertEquals(3, curveBack.curve.size)
        // The sample's own bytes encode back unchanged.
        val posterize = hex("000000070000000400000005")
        assertArrayEquals(posterize, ClipCorrection.encode(requireNotNull(ClipCorrection.decode(posterize))))
    }
}
