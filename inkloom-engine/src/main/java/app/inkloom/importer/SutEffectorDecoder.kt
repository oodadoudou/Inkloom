package app.inkloom.importer

import app.inkloom.document.BrushCurvePoint
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A .sut Effector blob: a header (words: its length, format flags, source flags, pressure, tilt,
 * speed and random minimums in %, reserved, the pressure and tilt curve chunk lengths, the tilt
 * maximum in %, the speed curve chunk length), then the pressure, tilt and speed curves.
 * The graphs are kept as the lines they draw ([SutEffector.drawn]). The header is 40 bytes long in old files (no tilt maximum), then 44, and 48 since speed has a curve.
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
    /** Set tilt graph as stored: x from laid flat (0) to upright (1). */
    val rawTiltCurve: List<BrushCurvePoint>,
    /** The speed graph, x from slow (0) to fast (1). Files without one draw less the faster the pen moves. */
    val velocityCurve: List<BrushCurvePoint> = LESS_WHEN_FAST,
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

        /**
         * The line a graph with control [points] draws. The points between the ends pull the line and
         * are not on it: it is made of quadratic curves, one per inner point, joined halfway between
         * neighbours (three points with the middle one in a corner give 25 % at 75 %). Returned as
         * points on the line.
         */
        fun drawn(points: List<BrushCurvePoint>): List<BrushCurvePoint> {
            if (points.size < 3) return points
            fun middle(a: BrushCurvePoint, b: BrushCurvePoint) = BrushCurvePoint((a.x + b.x) / 2f, (a.y + b.y) / 2f)
            return buildList {
                add(points.first())
                for (i in 1 until points.lastIndex) {
                    val from = if (i == 1) points.first() else middle(points[i - 1], points[i])
                    val to = if (i == points.lastIndex - 1) points.last() else middle(points[i], points[i + 1])
                    for (step in 1..STEPS_PER_CURVE) {
                        val t = step / STEPS_PER_CURVE.toFloat()
                        val a = (1f - t) * (1f - t); val b = 2f * t * (1f - t); val c = t * t
                        add(BrushCurvePoint(a * from.x + b * points[i].x + c * to.x, a * from.y + b * points[i].y + c * to.y))
                    }
                }
            }
        }

        private const val STEPS_PER_CURVE = 6

        /** The control points whose graph draws [line]; for a line that no graph drew, points close to it. */
        fun controls(line: List<BrushCurvePoint>): List<BrushCurvePoint> {
            if (line.size < 3) return line
            if (line.size > STEPS_PER_CURVE && (line.size - 1) % STEPS_PER_CURVE == 0) {
                val inner = (0 until line.lastIndex step STEPS_PER_CURVE).map { start ->
                    val from = line[start]; val half = line[start + STEPS_PER_CURVE / 2]; val to = line[start + STEPS_PER_CURVE]
                    BrushCurvePoint(2f * half.x - (from.x + to.x) / 2f, 2f * half.y - (from.y + to.y) / 2f)
                }
                val controls = listOf(line.first()) + inner + line.last()
                val again = drawn(controls)
                if (line.indices.all { kotlin.math.abs(again[it].x - line[it].x) < .001f && kotlin.math.abs(again[it].y - line[it].y) < .001f }) return controls
            }
            // Many points close together pull the line onto themselves.
            val steps = 32
            return (0..steps).map { step ->
                val x = line.first().x + (line.last().x - line.first().x) * step / steps
                BrushCurvePoint(x, app.inkloom.document.BrushDynamics.curve(line, x))
            }
        }

        /** The speed graph a brush starts with: full while the pen is slow, the minimum at full speed. */
        val LESS_WHEN_FAST = listOf(BrushCurvePoint(0f, 1f), BrushCurvePoint(1f, 0f))

        /** Turns a tilt graph between the .sut direction (flat to upright) and Inkloom's (upright to flat). */
        fun flipTilt(points: List<BrushCurvePoint>): List<BrushCurvePoint> =
            points.map { BrushCurvePoint(1f - it.x, it.y) }.sortedBy(BrushCurvePoint::x)
    }
}

object SutEffectorDecoder {
    private const val SHORT_HEADER_BYTES = 40
    private const val HEADER_BYTES = 44
    const val SPEED_HEADER_BYTES = 48
    private const val CHUNK_HEADER = 12

    fun decode(blob: ByteArray?): SutEffector? {
        if (blob == null || blob.size < SHORT_HEADER_BYTES) return null
        val buffer = ByteBuffer.wrap(blob).order(ByteOrder.BIG_ENDIAN)
        val headerBytes = buffer.int
        if (headerBytes !in SHORT_HEADER_BYTES..SPEED_HEADER_BYTES || headerBytes % 4 != 0 || blob.size < headerBytes) return null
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
        val tiltMaximum = if (headerBytes >= HEADER_BYTES) (buffer.int / 100f).coerceIn(0f, 10f) else 1f
        val speedBytes = if (headerBytes >= SPEED_HEADER_BYTES) buffer.int else 0
        buffer.position(headerBytes)
        // Each curve is there only when its length is; a tilt curve can come without a pressure curve.
        val pressureCurve = if (pressureBytes > 0) buffer.curve() else null
        val tiltCurve = if (tiltBytes > 0 && (pressureBytes <= 0 || pressureCurve != null)) buffer.curve() else null
        val speedStart = headerBytes + pressureBytes.coerceAtLeast(0) + tiltBytes.coerceAtLeast(0)
        val speedCurve = if (speedBytes > 0 && speedStart in headerBytes..blob.size) { buffer.position(speedStart); buffer.curve() } else null
        return SutEffector(formatFlags, sourceFlags, pressureMinimum, tiltMinimum, velocityMinimum, randomMinimum, randomMinimumSigned,
            tiltMaximum, pressureCurve.orEmpty(), tiltCurve.orEmpty(), speedCurve ?: SutEffector.LESS_WHEN_FAST)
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
        return points.takeIf { it.size == count }?.sortedBy(BrushCurvePoint::x)?.let(SutEffector::drawn)
    }

    private fun ByteBuffer.percent(): Float = (int / 100f).coerceIn(0f, 1f)
}
