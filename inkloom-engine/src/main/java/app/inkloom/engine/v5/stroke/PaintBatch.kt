package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.coordinates.DocumentRect
import app.inkloom.engine.v5.input.InputSample
import app.inkloom.engine.v5.input.InputSampleBatch

data class StrokeSample(
    val inputSequence: Long,
    val point: DocumentPoint,
    val eventTimeNanos: Long,
    val pressure: Float,
    val tiltRadians: Float,
    val orientationRadians: Float,
    /** Size factor from taper and speed or direction dynamics; 1 leaves the dab as the brush made it. */
    val sizeScale: Float = 1f,
    /** Opacity factor from taper and speed or direction dynamics. */
    val opacityScale: Float = 1f,
    /** Thickness factor from Starting and ending (Thickness target) and Thickness dynamics; 1 leaves the tip's aspect. */
    val thicknessScale: Float = 1f,
    /** Factors from dynamics on gap, texture density, spray particles and colour jitter. */
    val channels: ChannelScales = ChannelScales.NONE,
    /** 1 for a pen report; for a sample in between, how far it lies from the report before to the one whose [inputSequence] it has. */
    val reportShare: Float = 1f,
) {
    /** The sample [amount] of the way to [end] on a straight line. */
    fun towards(end: StrokeSample, amount: Float): StrokeSample {
        val t = amount.coerceIn(0f, 1f)
        val share = if (reportShare >= 1f) 0f else reportShare
        return StrokeSample(
            inputSequence = end.inputSequence,
            point = DocumentPoint(point.x + (end.point.x - point.x) * t, point.y + (end.point.y - point.y) * t),
            eventTimeNanos = eventTimeNanos + ((end.eventTimeNanos - eventTimeNanos) * t).toLong(),
            pressure = pressure + (end.pressure - pressure) * t,
            tiltRadians = tiltRadians + (end.tiltRadians - tiltRadians) * t,
            orientationRadians = orientationRadians + (end.orientationRadians - orientationRadians) * t,
            sizeScale = sizeScale + (end.sizeScale - sizeScale) * t,
            opacityScale = opacityScale + (end.opacityScale - opacityScale) * t,
            thicknessScale = thicknessScale + (end.thicknessScale - thicknessScale) * t,
            channels = channels.lerp(end.channels, t),
            reportShare = share + (end.reportShare - share) * t,
        )
    }
}

/** Per-sample factors from dynamics on values other than size, opacity and thickness; 1 leaves each as the brush set it. */
data class ChannelScales(
    val gap: Float = 1f,
    val textureDensity: Float = 1f,
    val particleSize: Float = 1f,
    val particleDensity: Float = 1f,
    val hue: Float = 1f,
    val saturation: Float = 1f,
    val value: Float = 1f,
    val subColor: Float = 1f,
    /** Starting and ending on the dual brush alone: size, density, gap, thickness, particle size and density, texture density. */
    val dual: DualScales = DualScales.NONE,
) {
    fun lerp(to: ChannelScales, t: Float): ChannelScales = if (this == to) this else ChannelScales(
        gap + (to.gap - gap) * t, textureDensity + (to.textureDensity - textureDensity) * t,
        particleSize + (to.particleSize - particleSize) * t, particleDensity + (to.particleDensity - particleDensity) * t,
        hue + (to.hue - hue) * t, saturation + (to.saturation - saturation) * t, value + (to.value - value) * t,
        subColor + (to.subColor - subColor) * t, dual.lerp(to.dual, t),
    )

    /** [sample] as the dual brush draws it: its own Starting and ending on top of the shared factors. */
    fun forDual(sample: StrokeSample): StrokeSample = if (dual == DualScales.NONE) sample else sample.copy(
        sizeScale = sample.sizeScale * dual.size, opacityScale = sample.opacityScale * dual.density,
        thicknessScale = sample.thicknessScale * dual.thickness,
        channels = copy(gap = gap * dual.gap, particleSize = particleSize * dual.particleSize,
            particleDensity = particleDensity * dual.particleDensity, textureDensity = textureDensity * dual.textureDensity,
            dual = DualScales.NONE),
    )

    companion object {
        val NONE = ChannelScales()
    }
}

/** Append-only product. [samples] contains only samples not emitted by an earlier batch. */
data class PaintBatch(
    val transactionId: Long,
    val ordinal: Long,
    val samples: List<StrokeSample>,
    val dirtyBounds: DocumentRect?,
    val terminal: Boolean,
) {
    init {
        require(transactionId > 0L)
        require(ordinal >= 0L)
        // Samples in between two pen reports share the later one's number.
        require(samples.zipWithNext().all { (a, b) -> a.inputSequence < b.inputSequence || a.inputSequence == b.inputSequence && a.reportShare < b.reportShare })
    }

    companion object {
        fun empty(transactionId: Long, ordinal: Long, terminal: Boolean = false) =
            PaintBatch(transactionId, ordinal, emptyList(), null, terminal)
    }
}

interface StrokeSession {
    val transactionId: Long
    fun begin(sample: InputSample): PaintBatch
    fun append(samples: InputSampleBatch): PaintBatch
    fun finish(sample: InputSample? = null): PaintBatch
    fun cancel()
}

/**
 * Optional causal correction for an explicitly authored smoothing value. Unlike post-correction,
 * this session never revisits an emitted point and never rebuilds the trajectory at pen-up. A zero
 * value is represented by [DirectStrokeSession] so the default path remains byte-for-byte raw.
 */
class CausalStrokeSession(
    override val transactionId: Long,
    private val maximumRadius: Float,
    smoothing: Float,
    globalSmoothing: Float = 0f,
    globalMotion: app.inkloom.brushpresetv5.MotionFilteringSettings = app.inkloom.brushpresetv5.MotionFilteringSettings(),
    brushMotion: app.inkloom.brushpresetv5.MotionFilteringSettings = app.inkloom.brushpresetv5.MotionFilteringSettings(),
    smoothingBySpeed: app.inkloom.brushpresetv5.SpeedStabilizationMode? = null,
) : StrokeSession {
    init {
        require(transactionId > 0L)
        require(maximumRadius.isFinite() && maximumRadius >= 0f)
        require(smoothing.isFinite() && smoothing in 0f..1f)
        require(globalSmoothing.isFinite() && globalSmoothing in 0f..1f)
    }

    private val stabilizer = StrokeCoordinateStabilizer(globalSmoothing, smoothing, globalMotion, brushMotion, smoothingBySpeed)
    /** Professional realtime correction may soften jitter but must never trail the physical tip
     * by an unbounded distance. This document-space cap keeps even maximum smoothing within a
     * small, predictable tail instead of accumulating the error of an unconstrained EMA. */
    private var state = State.NEW
    private var ordinal = 0L
    private var lastSequence = -1L

    override fun begin(sample: InputSample): PaintBatch {
        check(state == State.NEW)
        check(sample.phase == app.inkloom.engine.v5.input.InputPhase.DOWN)
        state = State.ACTIVE
        return emit(listOf(sample), terminal = false)
    }

    override fun append(samples: InputSampleBatch): PaintBatch {
        check(state == State.ACTIVE)
        check(samples.samples.none { it.phase != app.inkloom.engine.v5.input.InputPhase.MOVE })
        return emit(samples.samples.filterNot(InputSample::predicted), terminal = false)
    }

    override fun finish(sample: InputSample?): PaintBatch {
        check(state == State.ACTIVE)
        check(sample == null || sample.phase == app.inkloom.engine.v5.input.InputPhase.UP)
        state = State.FINISHED
        return emit(listOfNotNull(sample), terminal = true)
    }

    override fun cancel() {
        check(state != State.FINISHED)
        state = State.CANCELED
    }

    private fun emit(inputs: List<InputSample>, terminal: Boolean): PaintBatch {
        require(inputs.all { it.sequence > lastSequence })
        inputs.lastOrNull()?.let { lastSequence = it.sequence }
        val output = inputs.map { input ->
            val point = stabilizer.apply(input.point, input.modelTimeNanos)
            StrokeSample(
                input.sequence,
                point,
                input.modelTimeNanos,
                input.pressure,
                input.tiltRadians,
                input.orientationRadians,
            )
        }
        val bounds = output.takeIf(List<StrokeSample>::isNotEmpty)?.let { values ->
            DocumentRect(
                values.minOf { it.point.x },
                values.minOf { it.point.y },
                values.maxOf { it.point.x },
                values.maxOf { it.point.y },
            ).outset(maximumRadius)
        }
        return PaintBatch(transactionId, ordinal++, output, bounds, terminal)
    }

    private enum class State { NEW, ACTIVE, FINISHED, CANCELED }
}

/** No-correction reference session. The committed trajectory is byte-for-byte the emitted one. */
class DirectStrokeSession(
    override val transactionId: Long,
    private val maximumRadius: Float,
) : StrokeSession {
    init {
        require(transactionId > 0L)
        require(maximumRadius.isFinite() && maximumRadius >= 0f)
    }

    private var state = State.NEW
    private var ordinal = 0L
    private var lastSequence = -1L

    override fun begin(sample: InputSample): PaintBatch {
        check(state == State.NEW)
        check(sample.phase == app.inkloom.engine.v5.input.InputPhase.DOWN)
        state = State.ACTIVE
        return emit(listOf(sample), terminal = false)
    }

    override fun append(samples: InputSampleBatch): PaintBatch {
        check(state == State.ACTIVE)
        check(samples.samples.none { it.phase != app.inkloom.engine.v5.input.InputPhase.MOVE })
        return emit(samples.samples.filterNot(InputSample::predicted), terminal = false)
    }

    override fun finish(sample: InputSample?): PaintBatch {
        check(state == State.ACTIVE)
        check(sample == null || sample.phase == app.inkloom.engine.v5.input.InputPhase.UP)
        state = State.FINISHED
        return emit(listOfNotNull(sample), terminal = true)
    }

    override fun cancel() {
        check(state != State.FINISHED)
        state = State.CANCELED
    }

    private fun emit(inputs: List<InputSample>, terminal: Boolean): PaintBatch {
        require(inputs.all { it.sequence > lastSequence })
        inputs.lastOrNull()?.let { lastSequence = it.sequence }
        val output = inputs.map { input ->
            StrokeSample(
                input.sequence,
                input.point,
                input.modelTimeNanos,
                input.pressure,
                input.tiltRadians,
                input.orientationRadians,
            )
        }
        val bounds = output.takeIf(List<StrokeSample>::isNotEmpty)?.let { values ->
            DocumentRect(
                values.minOf { it.point.x },
                values.minOf { it.point.y },
                values.maxOf { it.point.x },
                values.maxOf { it.point.y },
            ).outset(maximumRadius)
        }
        return PaintBatch(transactionId, ordinal++, output, bounds, terminal)
    }

    private enum class State { NEW, ACTIVE, FINISHED, CANCELED }
}

/** Factors that reach only the dual brush; 1 leaves it as the shared factors make it. */
data class DualScales(
    val size: Float = 1f,
    val density: Float = 1f,
    val gap: Float = 1f,
    val thickness: Float = 1f,
    val particleSize: Float = 1f,
    val particleDensity: Float = 1f,
    val textureDensity: Float = 1f,
) {
    fun lerp(to: DualScales, t: Float): DualScales = if (this == to) this else DualScales(
        size + (to.size - size) * t, density + (to.density - density) * t, gap + (to.gap - gap) * t,
        thickness + (to.thickness - thickness) * t, particleSize + (to.particleSize - particleSize) * t,
        particleDensity + (to.particleDensity - particleDensity) * t, textureDensity + (to.textureDensity - textureDensity) * t,
    )

    companion object {
        val NONE = DualScales()
    }
}
