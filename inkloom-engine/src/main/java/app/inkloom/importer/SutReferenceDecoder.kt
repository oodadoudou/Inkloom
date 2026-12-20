package app.inkloom.importer

import app.inkloom.brushpresetv5.AntiOverflowScaling
import app.inkloom.brushpresetv5.AntiOverflowSettings
import app.inkloom.brushpresetv5.EraseSettings
import app.inkloom.brushpresetv5.VectorEraseKind

/**
 * Anti-overflow and Erase categories as a .sut Variant row stores them.
 *
 * Column names come from real .sut brushes. BrushVectorEraserType's codes are settled by the
 * default sub tools (EditImageTool.todb): Hard 0 (erase touched area), Vector 1 (up to intersection),
 * Rough 2 (whole line). FillExpandType follows the order the Tool property lists it in (Round,
 * Rectangle, To darkest pixel); every brush seen, the defaults included, carries 2.
 */
object SutReferenceDecoder {
    val COLUMNS = listOf(
        "BrushUseReferLayer", "FillReferVectorCenter", "FillColorMargin", "FillUseExpand", "FillExpandLength",
        "FillExpandLengthUnit", "FillExpandType", "BrushEraseAllLayer", "BrushUseVectorEraser", "BrushVectorEraserType",
    )

    /** [value] reads a column, or its default when the file has no such column. */
    fun antiOverflow(value: (String, Float) -> Float): AntiOverflowSettings? {
        val enabled = value("BrushUseReferLayer", 0f) > 0f
        val vectorPath = value("FillReferVectorCenter", 0f) > 0f
        val areaScaling = value("FillUseExpand", 0f) > 0f
        if (!enabled && !vectorPath && !areaScaling) return null
        val length = value("FillExpandLength", 1f)
        val pixels = if (value("FillExpandLengthUnit", 0f).toInt() == SutUnitConverter.MILLIMETERS) length * PIXELS_PER_MILLIMETER else length
        return AntiOverflowSettings(
            enabled = enabled,
            vectorPath = vectorPath,
            colorMargin = (value("FillColorMargin", 10f) / 100f).coerceIn(0f, 1f),
            areaScaling = areaScaling,
            areaScalingPixels = pixels.coerceIn(-AntiOverflowSettings.MAX_SCALING, AntiOverflowSettings.MAX_SCALING),
            scalingMode = when (value("FillExpandType", 0f).toInt()) {
                1 -> AntiOverflowScaling.RECTANGLE
                2 -> AntiOverflowScaling.DARKEST
                else -> AntiOverflowScaling.ROUND
            },
        )
    }

    fun erase(value: (String, Float) -> Float): EraseSettings? {
        val allLayers = value("BrushEraseAllLayer", 0f) > 0f
        val vector = if (value("BrushUseVectorEraser", 0f) <= 0f) null else when (value("BrushVectorEraserType", 0f).toInt()) {
            1 -> VectorEraseKind.UP_TO_INTERSECTION
            2 -> VectorEraseKind.WHOLE_LINE
            else -> VectorEraseKind.TOUCHED_AREA
        }
        return if (!allLayers && vector == null) null else EraseSettings(allLayers, vector)
    }

    /** Starting and ending, Gap and Brush size columns read beside the anti-overflow ones. */
    val STROKE_COLUMNS = listOf("BrushInOutBySpeed", "BrushAtLeast1Pixel", "BrushAdjustFlowByInterval", "BrushUseIn", "BrushUseOut")

    /**
     * Starting and ending target ids in .sut's BrushInOutTarget. The pop-up lists seven targets (Brush size,
     * Brush density, Gap, Thickness, Particle size, Particle density, Texture density) and the dual brush's seven
     * at [DUAL_TARGET] + the same id. The default tool database stores exactly these seven ids for both, in the
     * order of its effector columns (Size, Flow, Interval, Thickness, Spray size, Spray density) with Texture
     * density's older id first; only size and density are seen switched on in the default tools.
     */
    const val TARGET_SIZE = 1001
    const val TARGET_DENSITY = 1021
    const val TARGET_GAP = 1041
    const val TARGET_THICKNESS = 1051
    const val TARGET_PARTICLE_SIZE = 1132
    const val TARGET_PARTICLE_DENSITY = 1134
    const val TARGET_TEXTURE_DENSITY = 112
    const val DUAL_TARGET = 50000

    /**
     * [preset] with the .sut's Starting and ending targets ([targets]: id, on, minimum 0..1) and by
     * speed, At least 1 pixel and Adjust brush density by gap. Ends switched on in the file taper
     * whichever targets are on, not brush size alone.
     */
    fun strokeExtras(preset: app.inkloom.brushpresetv5.BrushPresetV5, value: (String, Float) -> Float,
                     targets: List<Triple<Int, Boolean, Float>>): app.inkloom.brushpresetv5.BrushPresetV5 {
        fun target(id: Int) = targets.firstOrNull { it.first == id }?.takeIf { it.second }
        val size = target(TARGET_SIZE)
        val density = target(TARGET_DENSITY)
        val gap = target(TARGET_GAP)
        val thickness = target(TARGET_THICKNESS)
        val particleSize = target(TARGET_PARTICLE_SIZE)
        val particleDensity = target(TARGET_PARTICLE_DENSITY)
        val textureDensity = target(TARGET_TEXTURE_DENSITY)
        fun dual(id: Int) = target(DUAL_TARGET + id)?.third
        val dualTargets = app.inkloom.brushpresetv5.DualTaperTargets(dual(TARGET_SIZE), dual(TARGET_DENSITY), dual(TARGET_GAP),
            dual(TARGET_THICKNESS), dual(TARGET_PARTICLE_SIZE), dual(TARGET_PARTICLE_DENSITY), dual(TARGET_TEXTURE_DENSITY))
        val anyTarget = listOf(size, density, gap, thickness, particleSize, particleDensity, textureDensity).any { it != null } || dualTargets.any
        val stroke = preset.stroke ?: app.inkloom.brushpresetv5.StrokeSettings()
        val fade = stroke.taperMode == app.inkloom.brushpresetv5.TaperLengthMode.FADE
        val nextStroke = stroke.copy(
            taperTargets = app.inkloom.brushpresetv5.TaperTargets(
                size = size != null || !anyTarget,
                density = density != null, densityMinimum = density?.third ?: 0f,
                thickness = thickness != null, thicknessMinimum = thickness?.third ?: 0f,
                gap = gap != null, gapMinimum = gap?.third ?: 0f,
                particleSize = particleSize != null, particleSizeMinimum = particleSize?.third ?: 0f,
                particleDensity = particleDensity != null, particleDensityMinimum = particleDensity?.third ?: 0f,
                textureDensity = textureDensity != null, textureDensityMinimum = textureDensity?.third ?: 0f,
                dual = dualTargets.takeIf { it.any },
            ),
            taperStartEnabled = if (targets.isEmpty()) stroke.taperStartEnabled else anyTarget && !fade && value("BrushUseIn", 0f) > 0f,
            taperEndEnabled = if (targets.isEmpty()) stroke.taperEndEnabled else anyTarget && value("BrushUseOut", 0f) > 0f,
            taperBySpeed = value("BrushInOutBySpeed", 0f) > 0f,
            atLeastOnePixel = value("BrushAtLeast1Pixel", 0f) > 0f,
        )
        val spacing = preset.spacing?.copy(adjustDensityByGap = value("BrushAdjustFlowByInterval", 0f) > 0f)
        return preset.copy(stroke = nextStroke, spacing = spacing ?: preset.spacing)
    }

    /** The .sut effector columns whose dynamics [valueDynamics] reads, in its order. */
    val VALUE_EFFECTORS = listOf("BrushThicknessEffector", "BrushIntervalEffector", "TextureDensityEffector", "BrushSpraySizeEffector",
        "BrushSprayDensityEffector", "BrushHueChangeEffector", "BrushSaturationChangeEffector", "BrushValueChangeEffector", "BrushSubColorEffector")

    /** One value's dynamics from its effector; null when no input is on. Colour jitter has no Random input. */
    fun inputDynamics(effector: SutEffector?, random: Boolean = true): app.inkloom.brushpresetv5.InputDynamics? = effector?.let {
        app.inkloom.brushpresetv5.InputDynamics(
            pressureEnabled = it.pressureEnabled, pressureMinimum = it.pressureMinimum.coerceIn(0f, 1f),
            tiltEnabled = it.tiltEnabled, tiltMinimum = it.tiltMinimum.coerceIn(0f, 1f),
            speedEnabled = it.velocityEnabled, speedMinimum = it.velocityMinimum.coerceIn(0f, 1f),
            pressureCurve = if (it.pressureEnabled) it.pressureCurve else emptyList(), tiltCurve = if (it.tiltEnabled) it.tiltCurve else emptyList(),
            speedCurve = if (it.velocityEnabled) it.velocityCurve else emptyList(),
            randomEnabled = random && it.randomEnabled, randomMinimum = it.randomMinimum.coerceIn(0f, 1f),
        )
    }?.takeIf { it.active }

    /** [preset] with the dynamics of thickness, gap, texture density, spray particles and colour jitter from [effectors] (by [VALUE_EFFECTORS]). */
    fun valueDynamics(preset: app.inkloom.brushpresetv5.BrushPresetV5, effectors: Map<String, SutEffector?>): app.inkloom.brushpresetv5.BrushPresetV5 {
        fun of(column: String, random: Boolean = true) = inputDynamics(effectors[column], random)
        return preset.copy(dynamics = preset.dynamics.copy(
            thickness = of("BrushThicknessEffector"), gap = of("BrushIntervalEffector"), textureDensity = of("TextureDensityEffector"),
            particleSize = of("BrushSpraySizeEffector"), particleDensity = of("BrushSprayDensityEffector"),
            hueJitter = of("BrushHueChangeEffector", random = false), saturationJitter = of("BrushSaturationChangeEffector", random = false),
            valueJitter = of("BrushValueChangeEffector", random = false), subColorJitter = of("BrushSubColorEffector", random = false),
        ))
    }

    private const val PIXELS_PER_MILLIMETER = 3.7795275f
}
