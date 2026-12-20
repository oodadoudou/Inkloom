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
    /** Post correction > Bezier curve. */
    val postCorrectionBezier: Boolean = false,
    /** Post correction > Adjust by speed. */
    val postCorrectionBySpeed: Boolean = false,
    /** Post correction > Adjust by scale: the correction's width in document pixels per screen pixel; 1 when off. */
    val postCorrectionScale: Float = 1f,
    /** Random for size, opacity and density: the minimum each sample may fall to; null is off. */
    val randomSizeMinimum: Float? = null,
    val randomOpacityMinimum: Float? = null,
    val randomFlowMinimum: Float? = null,
    val randomSeed: Int = 0,
    /** Tilt for opacity and density: the value while upright; null is off. */
    val tiltOpacityMinimum: Float? = null,
    val tiltFlowMinimum: Float? = null,
    /** Tilt's graphs for opacity and density, x from upright (0) to flat (1); empty is the increasing line. */
    val tiltOpacityCurve: List<app.inkloom.document.BrushCurvePoint> = emptyList(),
    val tiltFlowCurve: List<app.inkloom.document.BrushCurvePoint> = emptyList(),
    /** What tilt changes stays as set while the pen has reported no tilt. */
    val neutralWithoutTilt: Boolean = false,
    /** Speed for density. */
    val speedFlow: PressureResponse = PressureResponse.CONSTANT,
    /** Starting and ending targets: brush size, and the minimum of each other target (null is off). */
    val taperSize: Boolean = true,
    val taperOpacityMinimum: Float? = null,
    val taperDensityMinimum: Float? = null,
    val taperThicknessMinimum: Float? = null,
    val taperGapMinimum: Float? = null,
    val taperParticleSizeMinimum: Float? = null,
    val taperParticleDensityMinimum: Float? = null,
    val taperTextureDensityMinimum: Float? = null,
    val taperDual: app.inkloom.brushpresetv5.DualTaperTargets? = null,
    /** Starting and ending by speed. */
    val taperBySpeed: Boolean = false,
    /** Dynamics on thickness, gap, texture density, spray particles and colour jitter. */
    val channels: ChannelInputs = ChannelInputs(),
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
    val hasMotion: Boolean get() = speedSize.enabled || speedOpacity.enabled || directionSize.enabled || directionOpacity.enabled ||
        speedFlow.enabled || randomSizeMinimum != null || randomOpacityMinimum != null || randomFlowMinimum != null ||
        tiltOpacityMinimum != null || tiltFlowMinimum != null || neutralWithoutTilt || channels.active

    /** Post correction and stroke-share tapers can only be drawn once the whole stroke is known. */
    val replaysWholeStroke: Boolean get() =
        postCorrection > 0f || (taperMode == TaperLengthMode.FRACTION && hasTaper)

    /** A pixel-length end taper repaints only the tail at pen-up; Fade is known from the start. */
    val repaintsTail: Boolean get() = !replaysWholeStroke && taperEndLength > 0f && taperMode != TaperLengthMode.FADE

    val isActive: Boolean get() = hasTaper || hasMotion || postCorrection > 0f

    /** Starting and ending reaches gap, particles, texture density or the dual brush. */
    val tapersChannels: Boolean get() = taperGapMinimum != null || taperParticleSizeMinimum != null ||
        taperParticleDensityMinimum != null || taperTextureDensityMinimum != null || taperDual != null

    /** The value dynamics a brush has beyond size, opacity and density; each null is none. */
    data class ChannelInputs(
        val thickness: app.inkloom.brushpresetv5.InputDynamics? = null,
        val gap: app.inkloom.brushpresetv5.InputDynamics? = null,
        val textureDensity: app.inkloom.brushpresetv5.InputDynamics? = null,
        /** Spray particles: Tilt, Speed and Random only; their pen pressure is the paint op's. */
        val particleSize: app.inkloom.brushpresetv5.InputDynamics? = null,
        val particleDensity: app.inkloom.brushpresetv5.InputDynamics? = null,
        val hue: app.inkloom.brushpresetv5.InputDynamics? = null,
        val saturation: app.inkloom.brushpresetv5.InputDynamics? = null,
        val value: app.inkloom.brushpresetv5.InputDynamics? = null,
        val subColor: app.inkloom.brushpresetv5.InputDynamics? = null,
    ) {
        val active: Boolean get() = listOf(thickness, gap, textureDensity, particleSize, particleDensity, hue, saturation, value, subColor)
            .any { it?.active == true }

        companion object {
            fun from(preset: app.inkloom.brushpresetv5.BrushPresetV5): ChannelInputs {
                val d = preset.dynamics
                fun on(value: app.inkloom.brushpresetv5.InputDynamics?) = value?.takeIf { it.active }
                // Gap's dynamics act only while Gap is Fixed.
                val fixedGap = preset.spacing?.gap?.let { it == app.inkloom.document.BrushGap.FIXED } ?: true
                return ChannelInputs(on(d.thickness), on(d.gap)?.takeIf { fixedGap }, on(d.textureDensity),
                    on(d.particleSize?.copy(pressureEnabled = false)), on(d.particleDensity?.copy(pressureEnabled = false)),
                    on(d.hueJitter), on(d.saturationJitter), on(d.valueJitter), on(d.subColorJitter))
            }
        }
    }

    companion object {
        /** Reference-page pixels per millisecond that count as full pen speed. */
        const val FULL_SPEED_REFERENCE_PIXELS_PER_MS = 3f
        const val MINIMUM_CORRECTION_SCALE = .25f
        const val MAXIMUM_CORRECTION_SCALE = 4f

        /**
         * Post correction's width for [samples]: by speed, a stroke at full speed is corrected half
         * again as much and a slow one half as much; by scale, it follows the screen.
         */
        fun correctionScale(program: StrokeShapingProgram, samples: List<StrokeSample>): Float {
            var scale = program.postCorrectionScale
            if (program.postCorrectionBySpeed && samples.size > 1) {
                val elapsedMs = (samples.last().eventTimeNanos - samples.first().eventTimeNanos) / 1_000_000f
                if (elapsedMs > 0f) {
                    val speed = StrokeShaper.pathLength(samples) / elapsedMs / program.fullSpeedPixelsPerMs
                    scale *= (.5f + speed).coerceIn(.5f, 1.5f)
                }
            }
            return scale
        }

        /**
         * Null when the brush shapes nothing, so its strokes keep the plain paint path.
         * [documentPixelsPerReferencePixel] converts pixel taper lengths the way tip size is converted.
         */
        fun from(program: CompiledBrushProgramV5, documentPixelsPerReferencePixel: Float = 1f,
            /** Screen pixels per document pixel while drawing. */
            viewScale: Float = 1f,
            /** A finger or mouse stroke with Preferences' "lower pen pressure at the start and end" on. */
            fingerTaper: Boolean = false): StrokeShapingProgram? {
            val shaping = program.strokeShaping
            val motion = program.motion
            fun response(value: CompiledBrushProgramV5.CompiledResponse) =
                if (value.enabled) PressureResponse(true, value.minimum, value.curve.map { it.x to it.y })
                else PressureResponse.CONSTANT
            val lengthScale = if (shaping.taperMode != TaperLengthMode.FRACTION) documentPixelsPerReferencePixel.coerceAtLeast(0f) else 1f
            val targets = program.preset.stroke?.taperTargets ?: app.inkloom.brushpresetv5.TaperTargets()
            return StrokeShapingProgram(
                taperMode = shaping.taperMode,
                // Fade has no starting.
                taperStartLength = (shaping.taperStartLength * lengthScale).takeIf { shaping.taperStartEnabled && shaping.taperMode != TaperLengthMode.FADE } ?: 0f,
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
                postCorrectionBezier = shaping.postCorrectionBezier,
                postCorrectionBySpeed = program.preset.stroke?.postCorrectionBySpeed == true,
                postCorrectionScale = if (program.preset.stroke?.postCorrectionByScale == true && viewScale.isFinite() && viewScale > 0f)
                    (1f / viewScale).coerceIn(MINIMUM_CORRECTION_SCALE, MAXIMUM_CORRECTION_SCALE) else 1f,
                randomSizeMinimum = program.preset.dynamics.random?.takeIf { it.sizeEnabled }?.sizeMinimum?.coerceIn(0f, 1f),
                randomOpacityMinimum = program.preset.dynamics.random?.takeIf { it.opacityEnabled }?.opacityMinimum?.coerceIn(0f, 1f),
                randomFlowMinimum = program.preset.dynamics.random?.takeIf { it.flowEnabled }?.flowMinimum?.coerceIn(0f, 1f),
                randomSeed = program.renderSeed,
                tiltOpacityMinimum = program.preset.dynamics.tilt.takeIf { it.opacityEnabled }?.opacityMinimum?.coerceIn(0f, 1f),
                tiltFlowMinimum = program.preset.dynamics.tilt.takeIf { it.flowEnabled }?.flowMinimum?.coerceIn(0f, 1f),
                tiltOpacityCurve = program.preset.dynamics.tilt.opacityCurve,
                tiltFlowCurve = program.preset.dynamics.tilt.flowCurve,
                neutralWithoutTilt = program.preset.dynamics.tilt.let { it.neutralWithoutTilt && (it.widthEnabled || it.opacityEnabled || it.flowEnabled) },
                taperSize = targets.size,
                taperOpacityMinimum = targets.opacityMinimum.coerceIn(0f, 1f).takeIf { targets.opacity },
                taperDensityMinimum = targets.densityMinimum.coerceIn(0f, 1f).takeIf { targets.density },
                taperThicknessMinimum = targets.thicknessMinimum.coerceIn(0f, 1f).takeIf { targets.thickness },
                taperGapMinimum = targets.gapMinimum.coerceIn(0f, 1f).takeIf { targets.gap },
                taperParticleSizeMinimum = targets.particleSizeMinimum.coerceIn(0f, 1f).takeIf { targets.particleSize },
                taperParticleDensityMinimum = targets.particleDensityMinimum.coerceIn(0f, 1f).takeIf { targets.particleDensity },
                taperTextureDensityMinimum = targets.textureDensityMinimum.coerceIn(0f, 1f).takeIf { targets.textureDensity },
                taperDual = targets.dual?.takeIf { it.any && program.preset.dual != null },
                taperBySpeed = program.preset.stroke?.taperBySpeed == true,
                channels = ChannelInputs.from(program.preset),
                speedFlow = program.preset.dynamics.velocity?.takeIf { it.flowEnabled }
                    ?.let { PressureResponse(true, it.flowMinimum.coerceIn(0f, 1f), it.flowCurve.map { point -> point.x to point.y }) } ?: PressureResponse.CONSTANT,
            ).let { if (fingerTaper) withFingerTaper(it, program.pressure, documentPixelsPerReferencePixel) else it }
                .takeIf(StrokeShapingProgram::isActive)
        }

        /** Reference-page pixels over which a finger or mouse stroke's pressure rises and falls. */
        const val FINGER_TAPER_REFERENCE_PIXELS = 40f

        /**
         * Preferences > Tool "Lower pen pressure at the start and end of lines when drawing with a
         * finger or mouse": a finger has no pressure, so the stroke's ends get the pressure channels'
         * minimum and rise to full over [FINGER_TAPER_REFERENCE_PIXELS]. Only what the brush lets pressure
         * change (size, opacity) changes, and a brush's own Starting and ending is kept as it is.
         */
        fun withFingerTaper(program: StrokeShapingProgram, pressure: app.inkloom.brushpresetv5.CompiledBrushProgramV5.CompiledPressure,
                                     documentPixelsPerReferencePixel: Float): StrokeShapingProgram {
            if (program.hasTaper || !(pressure.widthEnabled || pressure.depositionEnabled)) return program
            val length = FINGER_TAPER_REFERENCE_PIXELS * documentPixelsPerReferencePixel.coerceAtLeast(.01f)
            val sizeMinimum = if (pressure.widthEnabled) pressure.widthMinimum.coerceIn(0f, 1f) else 1f
            return program.copy(
                taperMode = TaperLengthMode.LENGTH,
                taperStartLength = length, taperEndLength = length,
                taperStartMinimum = sizeMinimum, taperEndMinimum = sizeMinimum,
                taperSize = pressure.widthEnabled,
                taperOpacity = if (pressure.depositionEnabled) (1f - pressure.depositionMinimum).coerceIn(0f, 1f) else 0f,
                // The brush's own Starting and ending targets are for its own ends, which it has none of here.
                taperOpacityMinimum = null, taperDensityMinimum = null, taperThicknessMinimum = null, taperGapMinimum = null,
                taperParticleSizeMinimum = null, taperParticleDensityMinimum = null, taperTextureDensityMinimum = null, taperDual = null,
            )
        }
    }
}
