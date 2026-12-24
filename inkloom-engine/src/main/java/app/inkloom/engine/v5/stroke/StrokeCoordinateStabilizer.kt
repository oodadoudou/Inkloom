package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import kotlin.math.hypot
import kotlin.math.exp
import app.inkloom.brushpresetv5.MotionFilteringSettings

/** Per-contact state shared by paint, erasing and raster tools. Inputs are document pixels. */
class StrokeCoordinateStabilizer(global: Float, brush: Float,
    globalMotion: MotionFilteringSettings = MotionFilteringSettings(),
    brushMotion: MotionFilteringSettings = MotionFilteringSettings(),
    /** Adjust by speed for the brush's own stabilization, by its Stabilization mode; null is off. */
    brushBySpeed: app.inkloom.brushpresetv5.SpeedStabilizationMode? = null) {
    init {
        require(global.isFinite() && global in 0f..1f)
        require(brush.isFinite() && brush in 0f..1f)
    }
    private val levelFilter = globalMotion.level.takeIf { it > 0 }?.let(::LevelStabilizer)
    private val globalFilter = global.takeIf { it > 0f }?.let(::CoordinateFilter)
    private val brushFilter = brush.takeIf { it > 0f }?.let { CoordinateFilter(it, brushBySpeed) }
    private val globalMotionFilter = globalMotion.takeIf { it.amount > 0f }?.let(::MotionFilter)
    private val brushMotionFilter = brushMotion.takeIf { it.amount > 0f }?.let(::MotionFilter)
    fun apply(point: DocumentPoint, timeNanos: Long = 0L): DocumentPoint {
        val levelled = levelFilter?.apply(point, timeNanos) ?: point
        val globalStable = globalFilter?.apply(levelled, timeNanos) ?: levelled
        val globalFiltered = globalMotionFilter?.apply(globalStable) ?: globalStable
        val brushStable = brushFilter?.apply(globalFiltered, timeNanos) ?: globalFiltered
        return brushMotionFilter?.apply(brushStable) ?: brushStable
    }

    /** Arc-length response is independent of event timing; expression opens the response at turns.
     * No queued samples or pen-up replay: every output belongs to the current contact. */
    private class MotionFilter(private val settings: MotionFilteringSettings) {
        private var raw: DocumentPoint? = null
        private var output: DocumentPoint? = null
        private var directionX = 0f
        private var directionY = 0f
        fun apply(point: DocumentPoint): DocumentPoint {
            val previous = raw
            raw = point
            if (previous == null) { output = point; return point }
            val dx = point.x - previous.x; val dy = point.y - previous.y
            val distance = hypot(dx, dy)
            if (distance < 1e-6f) return requireNotNull(output)
            val ux = dx / distance; val uy = dy / distance
            val turn = ((1f - (ux * directionX + uy * directionY).coerceIn(-1f, 1f)) * .5f)
            val length = .25f + settings.amount * 6f
            val response = (1f - exp(-distance / length)).coerceIn(0f, 1f)
            val expressive = settings.expression * (1f - settings.amount * .5f) * turn
            val alpha = response + (1f - response) * expressive
            val prior = requireNotNull(output)
            var x = prior.x + (point.x - prior.x) * alpha
            var y = prior.y + (point.y - prior.y) * alpha
            val lag = hypot(x - point.x, y - point.y)
            if (lag > length) { x = point.x + (x - point.x) * length / lag; y = point.y + (y - point.y) * length / lag }
            directionX = ux; directionY = uy
            return DocumentPoint(x, y).also { output = it }
        }
    }

    private class CoordinateFilter(amount: Float, private val bySpeed: app.inkloom.brushpresetv5.SpeedStabilizationMode? = null) {
        private val response = (1f - amount * .85f).coerceIn(.15f, 1f)
        private val maximumLagPixels = .5f + amount * 3.5f
        private var previous: DocumentPoint? = null
        private var rawX = 0f
        private var rawY = 0f
        private var rawTime = 0L
        private var speed = 0f

        fun apply(point: DocumentPoint, timeNanos: Long = 0L): DocumentPoint {
            val prior = previous
            val fast = if (bySpeed != null && prior != null) speedEase(point, timeNanos) else 0f
            rawX = point.x; rawY = point.y; rawTime = timeNanos
            val filtered = if (prior == null) point else {
                val (alpha, maximumLag) = when (bySpeed) {
                    // Less when fast: the line catches up with a quick pen.
                    app.inkloom.brushpresetv5.SpeedStabilizationMode.LESS_WHEN_FAST ->
                        (response + (1f - response) * fast) to maximumLagPixels * (1f - fast)
                    // More when slow: a slow pen is held back more than the setting alone.
                    app.inkloom.brushpresetv5.SpeedStabilizationMode.MORE_WHEN_SLOW -> {
                        val slow = 1f - fast
                        (response * (1f - SLOW_BOOST * slow)).coerceAtLeast(MINIMUM_RESPONSE) to maximumLagPixels * (1f + 2f * slow)
                    }
                    null -> response to maximumLagPixels
                }
                val x = prior.x + (point.x - prior.x) * alpha
                val y = prior.y + (point.y - prior.y) * alpha
                val dx = x - point.x; val dy = y - point.y
                val lag = hypot(dx, dy)
                if (lag <= maximumLag || lag <= 1e-6f) DocumentPoint(x, y)
                else {
                    val scale = maximumLag / lag
                    DocumentPoint(point.x + dx * scale, point.y + dy * scale)
                }
            }
            previous = filtered
            return filtered
        }

        /** 0 for a slow pen (full stabilization) up to 1 at [FAST_PIXELS_PER_MS] (none). */
        private fun speedEase(point: DocumentPoint, timeNanos: Long): Float {
            val elapsedMs = (timeNanos - rawTime) / 1_000_000f
            if (elapsedMs > 0f) {
                val instant = hypot(point.x - rawX, point.y - rawY) / elapsedMs
                speed += (instant - speed) * .4f
            }
            return (speed / FAST_PIXELS_PER_MS).coerceIn(0f, 1f)
        }
    }

    companion object {
        /** How long a pen must rest for the line to reach it. */
        fun settleMillis(global: Float, brush: Float, globalMotion: MotionFilteringSettings): Long =
            StabilizerLevel.windowMillis(globalMotion.level).toLong() + if (global > 0f || brush > 0f) FILTER_SETTLE_MILLIS else 0L
        private const val FILTER_SETTLE_MILLIS = 400L
        private const val FAST_PIXELS_PER_MS = 3f
        private const val SLOW_BOOST = .6f
        private const val MINIMUM_RESPONSE = .05f
    }
}
