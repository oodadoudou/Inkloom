package app.inkloom.engine.v5.stroke

import app.inkloom.brushpresetv5.TaperLengthMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Walks one stroke in order and sets each sample's size and opacity factors.
 *
 * Without [totalLength] (live drawing) only what is known so far applies: a pixel-length start
 * taper and speed or direction response. With it (pen-up repaint) both tapers apply. The same
 * samples always give the same factors, so a repaint matches what was drawn live.
 */
class StrokeShaper(private val program: StrokeShapingProgram, private val totalLength: Float = Float.NaN) {
    /** Arc length from pen-down to the last sample, in document pixels. */
    var distance: Float = 0f
        private set

    private var previousX = 0f
    private var previousY = 0f
    private var previousTime = 0L
    private var started = false
    private var speed = 0f
    private var speedKnown = false
    private var direction = 0f
    private var directionKnown = false

    private val startLength = taperLength(program.taperStartLength)
    private val endLength = taperLength(program.taperEndLength)

    fun next(sample: StrokeSample): StrokeSample {
        advance(sample)
        var size = 1f
        var opacity = 1f
        // A tap has no length to taper over; it stays a full dot.
        if (program.hasTaper && !(totalLength < DOT_LENGTH)) {
            val start = if (startLength > 0f) ease(distance / startLength) else 1f
            val end = if (endLength > 0f && totalLength.isFinite()) ease((totalLength - distance) / endLength) else 1f
            size = minOf(ramp(program.taperStartMinimum, start), ramp(program.taperEndMinimum, end))
            opacity = 1f - program.taperOpacity * (1f - minOf(start, end))
        }
        if (speedKnown) {
            val input = (speed / program.fullSpeedPixelsPerMs * program.speedScale).coerceIn(0f, 1f)
            size *= program.speedSize.evaluate(input)
            opacity *= program.speedOpacity.evaluate(input)
        }
        if (directionKnown) {
            size *= program.directionSize.evaluate(direction)
            opacity *= program.directionOpacity.evaluate(direction)
        }
        return if (size == sample.sizeScale && opacity == sample.opacityScale) sample
        else sample.copy(sizeScale = size, opacityScale = opacity)
    }

    private fun advance(sample: StrokeSample) {
        val x = sample.point.x
        val y = sample.point.y
        if (started) {
            val dx = x - previousX
            val dy = y - previousY
            val step = hypot(dx, dy)
            distance += step
            val elapsedMs = (sample.eventTimeNanos - previousTime) / 1_000_000f
            if (elapsedMs > 0f) {
                val instant = step / elapsedMs
                speed = if (speedKnown) speed + (instant - speed) * SPEED_SMOOTHING else instant
                speedKnown = true
            }
            if (step > MINIMUM_DIRECTION_STEP) {
                // Unsigned direction: left-to-right and right-to-left read the same.
                var angle = atan2(dy, dx)
                if (angle < 0f) angle += PI.toFloat()
                direction = (angle / PI.toFloat()).coerceIn(0f, 1f)
                directionKnown = true
            }
        }
        started = true
        previousX = x
        previousY = y
        previousTime = sample.eventTimeNanos
    }

    private fun taperLength(length: Float): Float = when {
        length <= 0f -> 0f
        program.taperMode == TaperLengthMode.LENGTH -> length
        totalLength.isFinite() -> length.coerceAtMost(1f) * totalLength
        else -> 0f
    }

    private fun ramp(minimum: Float, progress: Float) = minimum + (1f - minimum) * progress

    /** Rounds the taper's shoulder: quick at the tip, easing into full width. */
    private fun ease(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return p * (2f - p)
    }

    companion object {
        /** Strokes shorter than this, in document pixels, are dots and are not tapered. */
        const val DOT_LENGTH = 1f
        private const val SPEED_SMOOTHING = .35f
        private const val MINIMUM_DIRECTION_STEP = .5f

        /** Arc length of [samples] in document pixels. */
        fun pathLength(samples: List<StrokeSample>): Float {
            var total = 0f
            for (index in 1 until samples.size) {
                val a = samples[index - 1].point
                val b = samples[index].point
                total += hypot(b.x - a.x, b.y - a.y)
            }
            return total
        }
    }
}
