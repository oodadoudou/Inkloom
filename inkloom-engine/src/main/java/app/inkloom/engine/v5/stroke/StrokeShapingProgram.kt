package app.inkloom.engine.v5.stroke

import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.engine.v5.material.PressureResponse

/**
 * Immutable per-stroke shaping resolved from a compiled brush: start and end taper, size and
 * opacity response to pen speed and stroke direction, and pen-up post correction.
 * Taper lengths are document pixels in [TaperLengthMode.LENGTH] and shares of the stroke in
 * [TaperLengthMode.FRACTION]; a zero length switches that end off.
 */
data class StrokeShapingProgram(
    val taperMode: TaperLengthMode = TaperLengthMode.LENGTH,
    val taperStartLength: Float = 0f,
    val taperEndLength: Float = 0f,
    val taperStartMinimum: Float = 0f,
    val taperEndMinimum: Float = 0f,
    val taperOpacity: Float = 0f,
    val speedScale: Float = 1f,
    /** Document pixels per millisecond that count as full speed before [speedScale]. */
    val fullSpeedPixelsPerMs: Float = FULL_SPEED_REFERENCE_PIXELS_PER_MS,
    val speedSize: PressureResponse = PressureResponse.CONSTANT,
    val speedOpacity: PressureResponse = PressureResponse.CONSTANT,
    val directionSize: PressureResponse = PressureResponse.CONSTANT,
    val directionOpacity: PressureResponse = PressureResponse.CONSTANT,
    val postCorrection: Float = 0f,
    val postCorrectionSharpAngles: Boolean = false,
) {
    init {
        require(taperStartLength.isFinite() && taperStartLength >= 0f)
        require(taperEndLength.isFinite() && taperEndLength >= 0f)
        require(taperStartMinimum in 0f..1f && taperEndMinimum in 0f..1f)
        require(taperOpacity in 0f..1f)
        require(speedScale.isFinite() && speedScale >= 0f)
        require(fullSpeedPixelsPerMs.isFinite() && fullSpeedPixelsPerMs > 0f)
        require(postCorrection in 0f..1f)
    }

    val hasTaper: Boolean get() = taperStartLength > 0f || taperEndLength > 0f
    val hasMotion: Boolean get() = speedSize.enabled || speedOpacity.enabled || directionSize.enabled || directionOpacity.enabled

    /** Post correction and stroke-share tapers can only be drawn once the whole stroke is known. */
    val replaysWholeStroke: Boolean get() =
        postCorrection > 0f || (taperMode == TaperLengthMode.FRACTION && hasTaper)

    /** A pixel-length end taper repaints only the tail at pen-up. */
    val repaintsTail: Boolean get() = !replaysWholeStroke && taperEndLength > 0f

    val isActive: Boolean get() = hasTaper || hasMotion || postCorrection > 0f

    companion object {
        /** Reference-page pixels per millisecond that count as full pen speed. */
        const val FULL_SPEED_REFERENCE_PIXELS_PER_MS = 3f

        /**
         * Null when the brush shapes nothing, so its strokes keep the plain paint path.
         * [documentPixelsPerReferencePixel] converts pixel taper lengths the way tip size is converted.
         */
        fun from(program: CompiledBrushProgramV5, documentPixelsPerReferencePixel: Float = 1f): StrokeShapingProgram? {
            val shaping = program.strokeShaping
            val motion = program.motion
            fun response(value: CompiledBrushProgramV5.CompiledResponse) =
                if (value.enabled) PressureResponse(true, value.minimum, value.curve.map { it.x to it.y })
                else PressureResponse.CONSTANT
            val lengthScale = if (shaping.taperMode == TaperLengthMode.LENGTH) documentPixelsPerReferencePixel.coerceAtLeast(0f) else 1f
            return StrokeShapingProgram(
                taperMode = shaping.taperMode,
                taperStartLength = (shaping.taperStartLength * lengthScale).takeIf { shaping.taperStartEnabled } ?: 0f,
                taperEndLength = (shaping.taperEndLength * lengthScale).takeIf { shaping.taperEndEnabled } ?: 0f,
                taperStartMinimum = shaping.taperStartMinimum.coerceIn(0f, 1f),
                taperEndMinimum = shaping.taperEndMinimum.coerceIn(0f, 1f),
                taperOpacity = shaping.taperOpacity.coerceIn(0f, 1f),
                speedScale = motion.speedScale.coerceIn(0f, 10f),
                fullSpeedPixelsPerMs = FULL_SPEED_REFERENCE_PIXELS_PER_MS * documentPixelsPerReferencePixel.coerceAtLeast(.01f),
                speedSize = response(motion.speedSize),
                speedOpacity = response(motion.speedOpacity),
                directionSize = response(motion.directionSize),
                directionOpacity = response(motion.directionOpacity),
                postCorrection = shaping.postCorrection.coerceIn(0f, 1f),
                postCorrectionSharpAngles = shaping.postCorrectionSharpAngles,
            ).takeIf(StrokeShapingProgram::isActive)
        }
    }
}
