package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.brushpresetv5.TaperLengthMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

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
    private var previousSample: StrokeSample? = null
    /** The last two pen reports' numbers; samples in between take their Random between the two. */
    private var reportBefore = 0L
    private var report = 0L
    private var started = false
    private var speed = 0f
    private var speedKnown = false
    private var tiltKnown = !program.neutralWithoutTilt
    private var direction = 0f
    private var directionKnown = false
    private var motionSize = 1f
    private var motionOpacity = 1f

    private val startLength = taperLength(program.taperStartLength)
    private val endLength = taperLength(program.taperEndLength)
    private val taperStep = listOf(startLength, endLength).filter { it > 0f }.minOrNull()
        ?.let { (it / TAPER_STEPS_PER_LENGTH).coerceIn(MINIMUM_TAPER_STEP, MAXIMUM_TAPER_STEP) } ?: MAXIMUM_TAPER_STEP

    fun next(sample: StrokeSample): StrokeSample {
        advance(sample)
        updateMotion()
        val inputs = sampleInputs(sample)
        val size = taperSize(distance) * motionSize * inputs.first
        val opacity = taperOpacity(distance) * motionOpacity * inputs.second
        val thickness = taperThickness(distance) * channel(program.channels.thickness, sample, 10)
        val channels = channelScales(sample, distance)
        if (!tiltKnown) return sample.copy(tiltRadians = TiltResponse.NONE, sizeScale = size, opacityScale = opacity, thicknessScale = thickness, channels = channels)
        return if (size == sample.sizeScale && opacity == sample.opacityScale && thickness == sample.thicknessScale &&
            channels == sample.channels) sample
        else sample.copy(sizeScale = size, opacityScale = opacity, thicknessScale = thickness, channels = channels)
    }

    /**
     * [next] for [sample], led by in-between samples every few pixels wherever a taper changes
     * along the segment from the previous sample. Paint ops interpolate size and opacity
     * linearly between samples, so sparse input would otherwise cut across the taper's curve
     * and the corner where the two tapers meet, and draw another line than dense input.
     * Speed and direction still change only at input samples, as before.
     */
    fun nextSegment(sample: StrokeSample): List<StrokeSample> {
        val from = previousSample
        val fromDistance = distance
        val fromMotionSize = motionSize
        val fromMotionOpacity = motionOpacity
        val shaped = next(sample)
        val length = distance - fromDistance
        if (from == null || !program.hasTaper || length <= taperStep || !taperChanges(fromDistance, distance)) return listOf(shaped)
        val count = ceil(length / taperStep).toInt()
        return List(count) { index ->
            if (index == count - 1) shaped else {
                val t = (index + 1f) / count
                val at = fromDistance + length * t
                from.towards(if (tiltKnown) sample else shaped, t).let { between ->
                    val inputs = sampleInputs(between)
                    between.copy(
                        sizeScale = taperSize(at) * (fromMotionSize + (motionSize - fromMotionSize) * t) * inputs.first,
                        opacityScale = taperOpacity(at) * (fromMotionOpacity + (motionOpacity - fromMotionOpacity) * t) * inputs.second,
                        thicknessScale = taperThickness(at) * channel(program.channels.thickness, between, 10),
                        channels = channelScales(between, at),
                    )
                }
            }
        }
    }

    private fun taperChanges(from: Float, to: Float): Boolean =
        taperSize(from) != 1f || taperSize(to) != 1f || taperOpacity(from) != 1f || taperOpacity(to) != 1f ||
            (program.tapersChannels && tapers() && (taperBody(from) != 1f || taperBody(to) != 1f))

    private fun taperProgress(at: Float, length: Float, remaining: Boolean): Float = bySpeed(when {
        length <= 0f -> 1f
        !remaining -> ease(at / length)
        // Fade: from the start toward the minimum over the end length, then held there.
        program.taperMode == TaperLengthMode.FADE -> ease((length - at) / length)
        totalLength.isFinite() -> ease((totalLength - at) / length)
        else -> 1f
    })

    /** Starting and ending by speed: the slower the pen, the less the ends are shaped. */
    private fun bySpeed(progress: Float): Float {
        if (!program.taperBySpeed || !speedKnown) return progress
        val fast = (speed / program.fullSpeedPixelsPerMs * program.speedScale).coerceIn(0f, 1f)
        return 1f - (1f - progress) * fast
    }

    /** The shared progress of both ends: 0 at a tip, 1 in the body. */
    private fun taperBody(at: Float): Float =
        minOf(taperProgress(at, startLength, remaining = false), taperProgress(at, endLength, remaining = true))

    private fun taperThickness(at: Float): Float = program.taperThicknessMinimum?.takeIf { tapers() }?.let { ramp(it, taperBody(at)) } ?: 1f

    // A tap has no length to taper over; it stays a full dot.
    private fun tapers(): Boolean = program.hasTaper && !(totalLength < DOT_LENGTH)

    private fun taperSize(at: Float): Float = if (!tapers() || !program.taperSize) 1f else minOf(
        ramp(program.taperStartMinimum, taperProgress(at, startLength, remaining = false)),
        ramp(program.taperEndMinimum, taperProgress(at, endLength, remaining = true)),
    )

    private fun taperOpacity(at: Float): Float {
        if (!tapers()) return 1f
        val body = taperBody(at)
        return (1f - program.taperOpacity * (1f - body)) *
            (program.taperOpacityMinimum?.let { ramp(it, body) } ?: 1f) * (program.taperDensityMinimum?.let { ramp(it, body) } ?: 1f)
    }

    /**
     * The size and opacity factors this sample's own inputs give: Random (per sample, from its
     * sequence, so a repaint draws the same) and Tilt for opacity and density. Density (flow)
     * multiplies deposition as opacity does.
     */
    private fun sampleInputs(sample: StrokeSample): Pair<Float, Float> {
        fun random(channel: Int, minimum: Float?): Float = minimum?.let { it + (1f - it) * chance(sample, channel) } ?: 1f
        val tilt = (sample.tiltRadians / (PI.toFloat() / 2f)).coerceIn(0f, 1f)
        fun tilted(minimum: Float?, curve: List<app.inkloom.document.BrushCurvePoint>) =
            if (minimum == null || !tiltKnown) 1f else ramp(minimum, app.inkloom.document.BrushDynamics.curve(curve, tilt))
        val size = random(1, program.randomSizeMinimum)
        val opacity = random(2, program.randomOpacityMinimum) * random(3, program.randomFlowMinimum) *
            tilted(program.tiltOpacityMinimum, program.tiltOpacityCurve) * tilted(program.tiltFlowMinimum, program.tiltFlowCurve)
        return size to opacity
    }

    /**
     * One value's factor from its dynamics: each input on moves it between its minimum and full,
     * pressure and tilt (upright is the minimum) as the pen reads them, speed as it is so far (full
     * until known), Random per sample from its sequence.
     */
    private fun channel(dynamics: app.inkloom.brushpresetv5.InputDynamics?, sample: StrokeSample, salt: Int): Float {
        if (dynamics == null) return 1f
        var factor = 1f
        if (dynamics.pressureEnabled) factor *= ramp(dynamics.pressureMinimum.coerceIn(0f, 1f),
            app.inkloom.document.BrushDynamics.curve(dynamics.pressureCurve, sample.pressure.coerceIn(0f, 1f)))
        if (dynamics.tiltEnabled && tiltKnown) factor *= ramp(dynamics.tiltMinimum.coerceIn(0f, 1f),
            app.inkloom.document.BrushDynamics.curve(dynamics.tiltCurve, (sample.tiltRadians / (PI.toFloat() / 2f)).coerceIn(0f, 1f)))
        if (dynamics.speedEnabled && speedKnown) factor *= ramp(dynamics.speedMinimum.coerceIn(0f, 1f),
            app.inkloom.document.BrushDynamics.curve(dynamics.speedCurve, (speed / program.fullSpeedPixelsPerMs * program.speedScale).coerceIn(0f, 1f)))
        if (dynamics.randomEnabled) factor *= ramp(dynamics.randomMinimum.coerceIn(0f, 1f), chance(sample, salt))
        return factor
    }

    private fun channelScales(sample: StrokeSample, at: Float): ChannelScales {
        val c = program.channels
        val tapered = program.tapersChannels && tapers()
        if (!c.active && !tapered) return ChannelScales.NONE
        val body = if (tapered) taperBody(at) else 1f
        fun taper(minimum: Float?) = minimum?.let { ramp(it, body) } ?: 1f
        val dual = program.taperDual?.takeIf { tapered }?.let { d ->
            DualScales(taper(d.size), taper(d.density), taper(d.gap), taper(d.thickness), taper(d.particleSize),
                taper(d.particleDensity), taper(d.textureDensity))
        } ?: DualScales.NONE
        return ChannelScales(channel(c.gap, sample, 11) * taper(program.taperGapMinimum),
            channel(c.textureDensity, sample, 12) * taper(program.taperTextureDensityMinimum),
            channel(c.particleSize, sample, 13) * taper(program.taperParticleSizeMinimum),
            channel(c.particleDensity, sample, 14) * taper(program.taperParticleDensityMinimum), channel(c.hue, sample, 15),
            channel(c.saturation, sample, 16), channel(c.value, sample, 17), channel(c.subColor, sample, 18), dual)
    }

    private fun chance(sample: StrokeSample, channel: Int): Float {
        val own = unit(sample.inputSequence, channel)
        if (sample.reportShare >= 1f) return own
        val last = unit(if (sample.inputSequence == report) reportBefore else report, channel)
        return last + (own - last) * sample.reportShare
    }

    private fun unit(sequence: Long, channel: Int): Float {
        var value = sequence xor program.randomSeed.toLong().shl(32) xor (channel.toLong() * -7046029254386353131L)
        value = (value xor (value ushr 30)) * -4658895280553007687L
        value = (value xor (value ushr 27)) * -7723592293110705685L
        value = value xor (value ushr 31)
        return ((value ushr 40) and 0xffffff).toFloat() / 0xffffff
    }

    private fun updateMotion() {
        motionSize = 1f
        motionOpacity = 1f
        if (speedKnown) {
            val input = (speed / program.fullSpeedPixelsPerMs * program.speedScale).coerceIn(0f, 1f)
            motionSize *= program.speedSize.evaluate(input)
            motionOpacity *= program.speedOpacity.evaluate(input) * program.speedFlow.evaluate(input)
        }
        if (directionKnown) {
            motionSize *= program.directionSize.evaluate(direction)
            motionOpacity *= program.directionOpacity.evaluate(direction)
        }
    }

    private fun advance(sample: StrokeSample) {
        if (sample.tiltRadians > 0f) tiltKnown = true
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
                // Samples in between two pen reports together move it as far as the one report would.
                val last = previousSample?.reportShare?.takeIf { it < 1f } ?: 0f
                val part = sample.reportShare - last
                val response = if (part >= 1f) SPEED_SMOOTHING else 1f - (1f - SPEED_SMOOTHING).pow(part.coerceAtLeast(0f))
                speed = if (speedKnown) speed + (instant - speed) * response else instant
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
        if (sample.reportShare >= 1f && (!started || sample.inputSequence != report)) { reportBefore = report; report = sample.inputSequence }
        started = true
        previousX = x
        previousY = y
        previousTime = sample.eventTimeNanos
        previousSample = sample
    }

    private fun taperLength(length: Float): Float = when {
        length <= 0f -> 0f
        program.taperMode != TaperLengthMode.FRACTION -> length
        totalLength.isFinite() -> length.coerceAtMost(1f) * totalLength
        else -> 0f
    }

    private fun ramp(minimum: Float, progress: Float) = minimum + (1f - minimum) * progress

    /** Starting and ending curve, a quarter sine: measured on sample strokes with the Line tool (width .391 at a quarter, .712 at half). */
    private fun ease(progress: Float): Float = sin(progress.coerceIn(0f, 1f) * PI.toFloat() / 2f)

    companion object {
        /** Strokes shorter than this, in document pixels, are dots and are not tapered. */
        const val DOT_LENGTH = 1f
        private const val SPEED_SMOOTHING = .35f
        private const val MINIMUM_DIRECTION_STEP = .5f
        /** In-between samples inside a taper: at most this far apart, in document pixels. */
        private const val MAXIMUM_TAPER_STEP = 2f
        private const val MINIMUM_TAPER_STEP = .25f
        private const val TAPER_STEPS_PER_LENGTH = 16f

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
