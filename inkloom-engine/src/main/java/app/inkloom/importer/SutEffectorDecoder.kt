package app.inkloom.importer

import app.inkloom.document.BrushCurvePoint
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A .sut Effector blob: a 44-byte header (words: 44, format flags, source flags, pressure, tilt,
 * speed and random minimums in %, reserved, the pressure and tilt curve chunk lengths, the tilt
 * maximum in %), then the pressure curve and the tilt curve. CSP's speed input has no curve.
 */
data class SutEffector(
    val formatFlags: Int,
    val sourceFlags: Int,
    val pressureMinimum: Float,
    val tiltMinimum: Float,
    val velocityMinimum: Float,
    val randomMinimum: Float,
    val randomMinimumSigned: Float,
    /** Tilt's Maximum: the size (as a fraction) when the curve's output is full; G pen 1.5. */
    val tiltMaximum: Float,
    val pressureCurve: List<BrushCurvePoint>,
    /** CSP's Set tilt graph as stored: x from laid flat (0) to upright (1). */
    val rawTiltCurve: List<BrushCurvePoint>,
) {
    val pressureEnabled: Boolean get() = sourceFlags and PRESSURE != 0
    val tiltEnabled: Boolean get() = sourceFlags and TILT != 0
    val velocityEnabled: Boolean get() = sourceFlags and VELOCITY != 0
    val randomEnabled: Boolean get() = sourceFlags and RANDOM != 0

    /** The tilt graph with x as Inkloom reads tilt, from upright (0) to laid flat (1). */
    val tiltCurve: List<BrushCurvePoint> get() = flipTilt(rawTiltCurve)

    companion object {
        const val PRESSURE = 0x10
        const val TILT = 0x20
        const val VELOCITY = 0x40
        const val RANDOM = 0x80

        /** Turns a tilt graph between CSP's direction (flat to upright) and Inkloom's (upright to flat). */
        fun flipTilt(points: List<BrushCurvePoint>): List<BrushCurvePoint> =
            points.map { BrushCurvePoint(1f - it.x, it.y) }.sortedBy(BrushCurvePoint::x)
    }
}

object SutEffectorDecoder {
    private const val HEADER_BYTES = 44
    private const val CHUNK_HEADER = 12

    fun decode(blob: ByteArray?): SutEffector? {
        if (blob == null || blob.size < HEADER_BYTES) return null
        val buffer = ByteBuffer.wrap(blob).order(ByteOrder.BIG_ENDIAN)
        if (buffer.int != HEADER_BYTES) return null
        val formatFlags = buffer.int
        val sourceFlags = buffer.int
        val pressureMinimum = buffer.percent()
        val tiltMinimum = buffer.percent()
        val velocityMinimum = buffer.percent()
        val randomMinimumSigned = (buffer.int / 100f).coerceIn(-1f, 1f)
        val randomMinimum = randomMinimumSigned.coerceAtLeast(0f)
        buffer.int // reserved
        val pressureBytes = buffer.int
        val tiltBytes = buffer.int
        val tiltMaximum = (buffer.int / 100f).coerceIn(0f, 10f)
        buffer.position(HEADER_BYTES)
        // Each curve is there only when its length is; a tilt curve can come without a pressure curve.
        val pressureCurve = if (pressureBytes > 0) buffer.curve() else null
        val tiltCurve = if (tiltBytes > 0 && (pressureBytes <= 0 || pressureCurve != null)) buffer.curve() else null
        return SutEffector(formatFlags, sourceFlags, pressureMinimum, tiltMinimum, velocityMinimum, randomMinimum, randomMinimumSigned,
            tiltMaximum, pressureCurve.orEmpty(), tiltCurve.orEmpty())
    }

    private fun ByteBuffer.curve(): List<BrushCurvePoint>? {
        if (remaining() < CHUNK_HEADER) return null
        val marker = int
        val count = int
        val stride = int
        if (marker != CHUNK_HEADER || count !in 1..64 || stride != 16 || remaining() < count * stride) return null
        val points = buildList {
            repeat(count) {
                val x = double
                val y = double
                if (x.isFinite() && y.isFinite()) add(BrushCurvePoint(x.toFloat().coerceIn(0f, 1f), y.toFloat().coerceIn(0f, 1f)))
            }
        }
        return points.takeIf { it.size == count }?.sortedBy(BrushCurvePoint::x)
    }

    private fun ByteBuffer.percent(): Float = (int / 100f).coerceIn(0f, 1f)
}
