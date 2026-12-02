package app.inkloom.document

import kotlin.math.max

/** Geometry shared by the page-local cursor and the full-viewport low-latency cursor surface.
 * It deliberately models the deterministic footprint only: random per-dab scatter/rotation does
 * not have a single truthful outline. */
data class BrushCursorFootprint(
    val width: Float,
    val height: Float,
)

object BrushCursorGeometry {
    /** Mirrors StampPaintOp's resolved footprint: the source mask keeps its aspect ratio and the
     * authored V5 roundness compresses the local Y axis. */
    fun stampFootprint(
        diameter: Float,
        tipWidth: Int?,
        tipHeight: Int?,
        roundness: Float,
    ): BrushCursorFootprint {
        val safeDiameter = diameter.takeIf(Float::isFinite)?.coerceAtLeast(.1f) ?: .1f
        val width = tipWidth?.coerceAtLeast(1) ?: 1
        val height = tipHeight?.coerceAtLeast(1) ?: 1
        val aspect = width.toFloat() / height
        return BrushCursorFootprint(
            width = (if (aspect >= 1f) safeDiameter else safeDiameter * aspect).coerceAtLeast(.1f),
            height = (if (aspect <= 1f) safeDiameter else safeDiameter / aspect)
                .times(roundness.takeIf(Float::isFinite)?.coerceIn(.01f, 1f) ?: 1f)
                .coerceAtLeast(.1f),
        )
    }

    fun footprint(
        diameter: Float,
        tipWidth: Int?,
        tipHeight: Int?,
        thickness: Float,
        thicknessVertical: Boolean,
    ): BrushCursorFootprint {
        val safeDiameter = diameter.takeIf(Float::isFinite)?.coerceAtLeast(.1f) ?: .1f
        val width = tipWidth?.coerceAtLeast(1) ?: 1
        val height = tipHeight?.coerceAtLeast(1) ?: 1
        val scale = BrushTipTransform.scale(width, height, safeDiameter, thickness, thicknessVertical)
        return BrushCursorFootprint(
            width = (width * scale.x).coerceAtLeast(.1f),
            height = (height * scale.y).coerceAtLeast(.1f),
        )
    }

    /** Fixed brush-tip direction on the physical screen. Dynamic stylus/path direction is added
     * separately from the raw proxy packet so it never inherits stabilization delay. */
    fun fixedScreenRotation(
        brushRotationDegrees: Float,
        viewportRotationDegrees: Float,
        orientToScreen: Boolean,
    ): Float = normalizeDegrees(
        brushRotationDegrees.takeIf(Float::isFinite) ?: 0f,
        if (orientToScreen) 0f else viewportRotationDegrees.takeIf(Float::isFinite) ?: 0f,
    )

    fun normalizeDegrees(vararg values: Float): Float {
        var degrees = values.filter(Float::isFinite).sum()
        while (degrees >= 180f) degrees -= 360f
        while (degrees < -180f) degrees += 360f
        return degrees
    }

    fun hasMeaningfulDirection(deltaX: Float, deltaY: Float): Boolean =
        max(kotlin.math.abs(deltaX), kotlin.math.abs(deltaY)) >= DIRECTION_EPSILON_PX

    private const val DIRECTION_EPSILON_PX = .25f
}

/**
 * Keeps a cursor angle still under a still hand: a change within [deadZoneDegrees] of the shown angle is
 * ignored, a larger one is eased in by [smoothing] per packet. Angles wrap at ±180°.
 */
class CursorAngleFilter(private val deadZoneDegrees: Float = 4f, private val smoothing: Float = .35f) {
    var degrees: Float? = null
        private set

    fun reset() { degrees = null }

    fun update(target: Float): Float {
        if (!target.isFinite()) return degrees ?: 0f
        val current = degrees ?: return target.also { degrees = BrushCursorGeometry.normalizeDegrees(it) }
        val delta = BrushCursorGeometry.normalizeDegrees(target - current)
        if (kotlin.math.abs(delta) <= deadZoneDegrees) return current
        return BrushCursorGeometry.normalizeDegrees(current + delta * smoothing).also { degrees = it }
    }
}

/** A value (tilt) eased the same way: changes within [deadZone] are ignored, larger ones low-passed. */
class CursorValueFilter(private val deadZone: Float, private val smoothing: Float = .35f) {
    var value: Float? = null
        private set

    fun reset() { value = null }

    fun update(target: Float): Float {
        if (!target.isFinite()) return value ?: 0f
        val current = value ?: return target.also { value = it }
        if (kotlin.math.abs(target - current) <= deadZone) return current
        return (current + (target - current) * smoothing).also { value = it }
    }
}

/**
 * The stroke's direction for a "direction of line" brush cursor, only while drawing: measured from the
 * last point once the pen has gone [minimumDistance] screen pixels, then eased by an angle filter, so
 * tremor never turns the cursor. Before a stroke starts there is no direction and the tip shows at its
 * own angle, as CSP shows it.
 */
class StrokeDirectionTracker(private val minimumDistance: Float = 3f) {
    private var anchorX = Float.NaN
    private var anchorY = Float.NaN
    private val angle = CursorAngleFilter(deadZoneDegrees = 6f, smoothing = .4f)
    val degrees: Float? get() = angle.degrees

    fun reset() { anchorX = Float.NaN; anchorY = Float.NaN; angle.reset() }

    /** The point [x], [y] of a drawing contact; returns the direction so far, or null before any. */
    fun update(x: Float, y: Float): Float? {
        if (anchorX.isNaN()) { anchorX = x; anchorY = y; return angle.degrees }
        val dx = x - anchorX; val dy = y - anchorY
        if (kotlin.math.hypot(dx, dy) < minimumDistance) return angle.degrees
        anchorX = x; anchorY = y
        return angle.update(Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat())
    }

    companion object {
        /** The cursor's turn on top of the tip's own angle: the pen's orientation, the stroke's direction while drawing, or none. */
        fun dynamicRotation(followsStylus: Boolean, followsStroke: Boolean, drawing: Boolean, orientationDegrees: Float?, directionDegrees: Float?): Float = when {
            followsStylus -> orientationDegrees ?: 0f
            followsStroke && drawing -> directionDegrees ?: 0f
            else -> 0f
        }
    }
}
