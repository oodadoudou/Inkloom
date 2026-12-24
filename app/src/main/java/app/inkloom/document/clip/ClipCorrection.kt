package app.inkloom.document.clip

import app.inkloom.document.AdjustmentCurvePoint
import app.inkloom.document.AdjustmentLevels
import app.inkloom.document.GradientColorStop
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * .clip correction layers (`Layer.FilterLayerInfo`, docs/clip-psd-format.md §3.6) to and from
 * Inkloom adjustments. The BLOB is big-endian: kind, payload length, payload. Layouts measured
 * on sample .clip files (flags2, tags and channels in §8):
 *
 * - 1 brightness/contrast: two i32, −100..100 each.
 * - 2 levels: 32 entries of five u16 (input black, mid point, input white, output black, output
 *   white; 0..65535); entry 0 is RGB, 1 red, 2 green, 3 blue; the mid point is absolute.
 * - 3 tone curve: 32 blocks of a u16 point count and 32 (input, output) u16 pairs; block 0 RGB,
 *   1 red, 2 green, 3 blue. A smooth curve runs through the points.
 * - 4 hue/saturation/luminosity: three i32 (−180..180, −100..100, −100..100).
 * - 5 colour balance: preserve-luminosity flag, then shadows, midtones and highlights as
 *   (cyan–red, magenta–green, yellow–blue) i32 triples, −100..100.
 * - 6 invert: empty. 7 posterize: one i32 level count. 8 binarize: one i32 threshold 1..255.
 * - 9 gradient map: a u32 byte count, a 24-byte header (header size 24, stop size 28, stop
 *   count, 16, 1, 3), then stops of R, G, B, A (the byte repeated through a u32), 0, position
 *   (0..32768) and a colour source word (0 = the stop's own colour).
 *
 * Inkloom's ranges are fractions: brightness, contrast, saturation and luminosity map 100 to 1,
 * colour balance maps 100 to 0.5 (its slider's end). The formulas are Inkloom's own, so the look
 * may differ slightly; the numbers round-trip exactly.
 */
object ClipCorrection {
    const val BRIGHTNESS_CONTRAST = 1
    const val LEVELS = 2
    const val TONE_CURVE = 3
    const val HUE_SATURATION = 4
    const val COLOR_BALANCE = 5
    const val INVERT = 6
    const val POSTERIZE = 7
    const val BINARIZE = 8
    const val GRADIENT_MAP = 9

    private const val CHANNELS = 32
    private const val CURVE_POINTS = 32
    private const val LEVEL_ENTRY = 10
    private const val CURVE_BLOCK = 2 + CURVE_POINTS * 4
    private const val U16 = 65_535f
    private const val GRADIENT_ONE = 32_768f
    private const val GRADIENT_HEADER = 24
    private const val GRADIENT_STOP = 28
    private const val MAX_STOPS = 256

    /** The adjustment a BLOB describes, or null for an unknown kind or a damaged payload. */
    fun decode(info: ByteArray?): LayerAdjustment? {
        if (info == null || info.size < 8) return null
        val data = ByteBuffer.wrap(info).order(ByteOrder.BIG_ENDIAN)
        val kind = data.getInt(0)
        val length = data.getInt(4)
        if (length < 0 || length > info.size - 8) return null
        val payload = ByteBuffer.wrap(info, 8, length).slice().order(ByteOrder.BIG_ENDIAN)
        return try {
            when (kind) {
                BRIGHTNESS_CONTRAST -> LayerAdjustment(kind = LayerAdjustmentKind.BRIGHTNESS_CONTRAST,
                    brightness = percent(payload.int, 100), contrast = percent(payload.int, 100).coerceIn(-.95f, .95f))
                LEVELS -> levels(payload)
                TONE_CURVE -> curves(payload)
                HUE_SATURATION -> LayerAdjustment(kind = LayerAdjustmentKind.HUE_SATURATION,
                    hueDegrees = payload.int.coerceIn(-180, 180).toFloat(), saturation = percent(payload.int, 100), luminosity = percent(payload.int, 100))
                COLOR_BALANCE -> colorBalance(payload)
                INVERT -> LayerAdjustment(kind = LayerAdjustmentKind.INVERT)
                POSTERIZE -> LayerAdjustment(kind = LayerAdjustmentKind.POSTERIZE, posterizeLevels = payload.int.coerceIn(2, 20))
                BINARIZE -> LayerAdjustment(kind = LayerAdjustmentKind.THRESHOLD, threshold = payload.int.coerceIn(1, 255) / 255f)
                GRADIENT_MAP -> gradient(payload)
                else -> null
            }
        } catch (_: BufferUnderflowException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    /** The BLOB .clip stores for [adjustment]. */
    fun encode(adjustment: LayerAdjustment): ByteArray {
        val (kind, payload) = when (adjustment.kind) {
            LayerAdjustmentKind.BRIGHTNESS_CONTRAST -> BRIGHTNESS_CONTRAST to ints(scaled(adjustment.brightness, 100), scaled(adjustment.contrast, 100))
            LayerAdjustmentKind.HUE_SATURATION -> HUE_SATURATION to ints(finite(adjustment.hueDegrees).roundToInt().coerceIn(-180, 180),
                scaled(adjustment.saturation, 100), scaled(adjustment.luminosity, 100))
            // The format has no vibrance: the nearest it holds is a saturation of half the amount, a middling colour's share.
            LayerAdjustmentKind.VIBRANCE -> HUE_SATURATION to ints(0,
                scaled(((1f + finite(adjustment.vibrance) / 2f) * (1f + finite(adjustment.saturation)) - 1f).coerceIn(-1f, 1f), 100), 0)
            LayerAdjustmentKind.LEVELS -> LEVELS to encodeLevels(adjustment)
            LayerAdjustmentKind.CURVES -> TONE_CURVE to encodeCurves(adjustment)
            LayerAdjustmentKind.COLOR_BALANCE -> COLOR_BALANCE to encodeColorBalance(adjustment)
            LayerAdjustmentKind.GRADIENT_MAP -> GRADIENT_MAP to encodeGradient(adjustment.gradient)
            LayerAdjustmentKind.POSTERIZE -> POSTERIZE to ints(adjustment.posterizeLevels.coerceIn(2, 20))
            LayerAdjustmentKind.INVERT -> INVERT to ByteArray(0)
            LayerAdjustmentKind.THRESHOLD -> BINARIZE to ints((finite(adjustment.threshold) * 255f).roundToInt().coerceIn(1, 255))
        }
        return bytes { writeInt(kind); writeInt(payload.size); write(payload) }
    }

    private fun levels(payload: ByteBuffer): LayerAdjustment {
        fun entry(index: Int): AdjustmentLevels {
            val at = index * LEVEL_ENTRY
            fun u16(offset: Int) = (payload.getShort(at + offset).toInt() and 0xFFFF) / U16
            val black = u16(0); val mid = u16(2); val white = u16(4)
            val span = white - black
            val relative = if (span > 0f) ((mid - black) / span).coerceIn(.001f, .999f) else .5f
            return AdjustmentLevels(inputBlack = black, inputGamma = (ln(relative) / ln(.5f)).coerceIn(.05f, 10f),
                inputWhite = white, outputBlack = u16(6), outputWhite = u16(8))
        }
        val master = entry(0)
        return LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = master.inputBlack, inputGamma = master.inputGamma,
            inputWhite = master.inputWhite, outputBlack = master.outputBlack, outputWhite = master.outputWhite,
            redLevels = entry(1), greenLevels = entry(2), blueLevels = entry(3))
    }

    private fun encodeLevels(adjustment: LayerAdjustment): ByteArray {
        val master = AdjustmentLevels(adjustment.inputBlack, adjustment.inputGamma, adjustment.inputWhite, adjustment.outputBlack, adjustment.outputWhite)
        val entries = listOf(master, adjustment.redLevels, adjustment.greenLevels, adjustment.blueLevels)
        return bytes {
            for (index in 0 until CHANNELS) {
                val levels = entries.getOrNull(index) ?: AdjustmentLevels()
                val black = unit(levels.inputBlack); val white = unit(levels.inputWhite, 1f).coerceAtLeast(black)
                val gamma = finite(levels.inputGamma, 1f).coerceIn(.05f, 10f)
                val mid = black + .5f.pow(gamma) * (white - black)
                listOf(black, mid, white, unit(levels.outputBlack), unit(levels.outputWhite, 1f)).forEach { writeShort(u16(it)) }
            }
        }
    }

    private fun curves(payload: ByteBuffer): LayerAdjustment {
        fun block(index: Int): List<AdjustmentCurvePoint> {
            val at = index * CURVE_BLOCK
            val count = payload.getShort(at).toInt() and 0xFFFF
            if (count !in 2..CURVE_POINTS) return IDENTITY
            return List(count) { k ->
                AdjustmentCurvePoint((payload.getShort(at + 2 + k * 4).toInt() and 0xFFFF) / U16,
                    (payload.getShort(at + 4 + k * 4).toInt() and 0xFFFF) / U16)
            }.sortedBy { it.input }
        }
        return LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curve = block(0), redCurve = block(1), greenCurve = block(2), blueCurve = block(3),
            curveSmooth = true, redCurveSmooth = true, greenCurveSmooth = true, blueCurveSmooth = true)
    }

    private fun encodeCurves(adjustment: LayerAdjustment): ByteArray {
        val curves = listOf(adjustment.curve, adjustment.redCurve, adjustment.greenCurve, adjustment.blueCurve)
        return bytes {
            for (index in 0 until CHANNELS) {
                val points = curves.getOrNull(index)?.filter { it.input.isFinite() && it.output.isFinite() }
                    ?.sortedBy { it.input }?.take(CURVE_POINTS)?.takeIf { it.size >= 2 } ?: IDENTITY
                writeShort(points.size)
                for (k in 0 until CURVE_POINTS) {
                    val point = points.getOrNull(k)
                    writeShort(if (point == null) 0 else u16(unit(point.input))); writeShort(if (point == null) 0 else u16(unit(point.output)))
                }
            }
        }
    }

    private fun colorBalance(payload: ByteBuffer): LayerAdjustment {
        payload.int // preserve luminosity: Inkloom has no such switch
        fun next() = percent(payload.int, 200)
        return LayerAdjustment(kind = LayerAdjustmentKind.COLOR_BALANCE,
            shadowsRed = next(), shadowsGreen = next(), shadowsBlue = next(),
            midtonesRed = next(), midtonesGreen = next(), midtonesBlue = next(),
            highlightsRed = next(), highlightsGreen = next(), highlightsBlue = next())
    }

    private fun encodeColorBalance(a: LayerAdjustment): ByteArray = ints(0,
        scaled(a.shadowsRed, 200), scaled(a.shadowsGreen, 200), scaled(a.shadowsBlue, 200),
        scaled(a.midtonesRed, 200), scaled(a.midtonesGreen, 200), scaled(a.midtonesBlue, 200),
        scaled(a.highlightsRed, 200), scaled(a.highlightsGreen, 200), scaled(a.highlightsBlue, 200))

    private fun gradient(payload: ByteBuffer): LayerAdjustment? {
        val headerSize = payload.getInt(4); val stopSize = payload.getInt(8); val count = payload.getInt(12)
        if (headerSize < 16 || stopSize < 24 || count !in 1..MAX_STOPS) return null
        val stops = List(count) { k ->
            val at = 4 + headerSize + k * stopSize
            fun byte(offset: Int) = (payload.getInt(at + offset).toLong() ushr 24) and 0xFF
            val argb = (byte(12) shl 24) or (byte(0) shl 16) or (byte(4) shl 8) or byte(8)
            GradientColorStop((payload.getInt(at + 20) / GRADIENT_ONE).coerceIn(0f, 1f), argb)
        }.sortedBy { it.position }
        return LayerAdjustment(kind = LayerAdjustmentKind.GRADIENT_MAP, gradient = stops)
    }

    private fun encodeGradient(raw: List<GradientColorStop>): ByteArray {
        val stops = raw.filter { it.position.isFinite() }.sortedBy { it.position }.take(MAX_STOPS)
            .ifEmpty { listOf(GradientColorStop(0f, 0xFF000000L), GradientColorStop(1f, 0xFFFFFFFFL)) }
        return bytes {
            writeInt(GRADIENT_HEADER + stops.size * GRADIENT_STOP)
            listOf(GRADIENT_HEADER, GRADIENT_STOP, stops.size, 16, 1, 3).forEach(::writeInt)
            stops.forEach { stop ->
                fun channel(shift: Int) = ((stop.colorArgb ushr shift) and 0xFF).toInt() * 0x01010101
                writeInt(channel(16)); writeInt(channel(8)); writeInt(channel(0)); writeInt(channel(24))
                writeInt(0); writeInt((stop.position.coerceIn(0f, 1f) * GRADIENT_ONE).roundToInt()); writeInt(0)
            }
        }
    }

    private val IDENTITY = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f))

    private fun percent(value: Int, full: Int): Float = value.coerceIn(-full, full).toFloat() / full
    private fun finite(value: Float, fallback: Float = 0f) = if (value.isFinite()) value else fallback
    private fun scaled(value: Float, full: Int): Int = (finite(value) * full).roundToInt().coerceIn(-100, 100)
    private fun unit(value: Float, fallback: Float = 0f) = finite(value, fallback).coerceIn(0f, 1f)
    private fun u16(value: Float): Int = (value * U16).roundToInt().coerceIn(0, 65_535)
    private fun ints(vararg values: Int): ByteArray = bytes { values.forEach(::writeInt) }
    private fun bytes(block: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()
}
