package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * PSD adjustment-layer blocks to and from Inkloom adjustments, laid out as CSP PRO 1.5 exports
 * its correction layers (docs/clip-psd-format.md §8):
 *
 * - `curv`: a filler byte, version 1, a channel bit map (0x0F: RGB, red, green, blue), then per
 *   channel a point count and (output, input) pairs, 0..255; CSP ends with three zero bytes.
 * - `levl`: version 2, 29 records of input floor, input ceiling, output floor, output ceiling
 *   (0..255) and gamma × 100; record 0 RGB, 1 red, 2 green, 3 blue; CSP then writes a short
 *   extension (`ls`, 3, 33, three neutral records, two zero bytes), kept byte for byte.
 *
 * Other kinds are not adjustments here: their layers import as they are stored.
 */
object PsdAdjustment {
    const val CURVES = "curv"
    const val LEVELS = "levl"
    val KEYS = setOf(CURVES, LEVELS)

    private const val CHANNELS = 4
    private const val LEVEL_RECORDS = 29
    private const val MAX_POINTS = 19
    private val IDENTITY = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f))
    private val NEUTRAL_LEVEL = byteArrayOf(0, 0, 0, -1, 0, 0, 0, -1, 0, 100)
    private val CSP_LEVELS_TAIL = byteArrayOf(0x6c, 0x73, 0, 3, 0, 0x21) + NEUTRAL_LEVEL + NEUTRAL_LEVEL + NEUTRAL_LEVEL + byteArrayOf(0, 0)

    /** The adjustment block [key] holds, or null for another key or a damaged block. */
    fun decode(key: String, payload: ByteArray): LayerAdjustment? = try {
        val data = ByteBuffer.wrap(payload)
        when (key) {
            CURVES -> curves(data)
            LEVELS -> levels(data)
            else -> null
        }
    } catch (_: BufferUnderflowException) {
        null
    }

    /** The block key and payload CSP writes for [adjustment]; null for kinds PSD export cannot carry. */
    fun encode(adjustment: LayerAdjustment): Pair<String, ByteArray>? = when (adjustment.kind) {
        LayerAdjustmentKind.CURVES -> CURVES to encodeCurves(adjustment)
        LayerAdjustmentKind.LEVELS -> LEVELS to encodeLevels(adjustment)
        else -> null
    }

    private fun curves(data: ByteBuffer): LayerAdjustment? {
        data.get()
        if ((data.short.toInt() and 0xFFFF) !in setOf(1, 4)) return null
        val map = data.int
        val curves = MutableList(CHANNELS) { IDENTITY }
        for (channel in 0 until 32) {
            if (map and (1 shl channel) == 0) continue
            val count = data.short.toInt() and 0xFFFF
            if (count !in 2..MAX_POINTS) return null
            val points = List(count) {
                val output = data.short.toInt() and 0xFFFF; val input = data.short.toInt() and 0xFFFF
                AdjustmentCurvePoint(input.coerceIn(0, 255) / 255f, output.coerceIn(0, 255) / 255f)
            }.sortedBy { it.input }
            if (channel < CHANNELS) curves[channel] = points else break
        }
        return LayerAdjustment(kind = LayerAdjustmentKind.CURVES, curve = curves[0], redCurve = curves[1], greenCurve = curves[2], blueCurve = curves[3],
            curveSmooth = true, redCurveSmooth = true, greenCurveSmooth = true, blueCurveSmooth = true)
    }

    private fun encodeCurves(adjustment: LayerAdjustment): ByteArray = bytes {
        writeByte(0); writeShort(1); writeInt((1 shl CHANNELS) - 1)
        listOf(adjustment.curve, adjustment.redCurve, adjustment.greenCurve, adjustment.blueCurve).forEach { curve ->
            val points = curve.filter { it.input.isFinite() && it.output.isFinite() }.sortedBy { it.input }.take(MAX_POINTS).takeIf { it.size >= 2 } ?: IDENTITY
            writeShort(points.size)
            points.forEach { writeShort(byte(it.output)); writeShort(byte(it.input)) }
        }
        write(ByteArray(3))
    }

    private fun levels(data: ByteBuffer): LayerAdjustment? {
        if (data.remaining() < 2 + LEVEL_RECORDS * 10 || data.short.toInt() != 2) return null
        val records = List(CHANNELS) {
            fun next() = (data.short.toInt() and 0xFFFF).coerceIn(0, 255) / 255f
            val inputBlack = next(); val inputWhite = next(); val outputBlack = next(); val outputWhite = next()
            val gamma = (data.short.toInt() and 0xFFFF).coerceIn(10, 999) / 100f
            AdjustmentLevels(inputBlack, gamma, inputWhite, outputBlack, outputWhite)
        }
        val master = records[0]
        return LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, inputBlack = master.inputBlack, inputGamma = master.inputGamma,
            inputWhite = master.inputWhite, outputBlack = master.outputBlack, outputWhite = master.outputWhite,
            redLevels = records[1], greenLevels = records[2], blueLevels = records[3])
    }

    private fun encodeLevels(adjustment: LayerAdjustment): ByteArray = bytes {
        writeShort(2)
        val master = AdjustmentLevels(adjustment.inputBlack, adjustment.inputGamma, adjustment.inputWhite, adjustment.outputBlack, adjustment.outputWhite)
        val records = listOf(master, adjustment.redLevels, adjustment.greenLevels, adjustment.blueLevels)
        for (index in 0 until LEVEL_RECORDS) {
            val levels = records.getOrNull(index) ?: AdjustmentLevels()
            val black = byte(levels.inputBlack, 0f); val white = byte(levels.inputWhite, 1f).coerceAtLeast(black)
            listOf(black, white, byte(levels.outputBlack, 0f), byte(levels.outputWhite, 1f)).forEach(::writeShort)
            val gamma = levels.inputGamma.takeIf { it.isFinite() } ?: 1f
            writeShort((gamma * 100f).roundToInt().coerceIn(10, 999))
        }
        write(CSP_LEVELS_TAIL)
    }

    private fun byte(value: Float, fallback: Float = 0f): Int = ((value.takeIf { it.isFinite() } ?: fallback).coerceIn(0f, 1f) * 255f).roundToInt()

    private fun bytes(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { out -> DataOutputStream(out).use(block) }.toByteArray()
}
