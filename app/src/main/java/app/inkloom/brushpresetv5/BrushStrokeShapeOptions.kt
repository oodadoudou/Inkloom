package app.inkloom.brushpresetv5

/** Editor options for taper, post correction, speed-adjusted stabilization and speed dynamics. */
internal object BrushStrokeShapeOptions {
    val chinese = mutableMapOf<String, String>()
    private const val DEFAULT_TAPER_PIXELS = 40f
    private val PIXEL_LENGTH = 1f..400f
    private val SHARE_LENGTH = .01f..1f

    private fun stroke(
        id: String, en: String, zh: String, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (StrokeSettings) -> Float, set: (StrokeSettings, Float) -> StrokeSettings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, BrushOptionGroup.STROKE, range, default, null,
            { get(it.stroke ?: StrokeSettings()) }, { p, v -> p.copy(stroke = set(p.stroke ?: StrokeSettings(), v)) })
    }

    private fun speed(
        id: String, en: String, zh: String, default: Float,
        get: (VelocityMappings) -> Float, set: (VelocityMappings, Float) -> VelocityMappings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, BrushOptionGroup.PRESSURE, 0f..1f, default, null,
            { get(it.dynamics.velocity ?: VelocityMappings()) },
            { p, v -> p.copy(dynamics = p.dynamics.copy(velocity = set(p.dynamics.velocity ?: VelocityMappings(), v))) })
    }

    /** A pixel taper switched on with a share-sized length gets a visible default. */
    private fun visibleLength(stroke: StrokeSettings, length: Float) =
        if (stroke.taperMode == TaperLengthMode.LENGTH && length < PIXEL_LENGTH.start) DEFAULT_TAPER_PIXELS else length

    private fun lengths(range: ClosedFloatingPointRange<Float>) = listOf(
        stroke("taperStartLength", "Start length", "起笔长度", range, range.start,
            { it.taperStartLength }, { s, v -> s.copy(taperStartLength = v) }),
        stroke("taperEndLength", "End length", "收笔长度", range, range.start,
            { it.taperEndLength }, { s, v -> s.copy(taperEndLength = v) }),
    )

    private val switches = listOf(
        stroke("taperStartEnabled", "Taper Start", "起笔渐细", 0f..1f, 0f,
            { if (it.taperStartEnabled) 1f else 0f },
            { s, v -> s.copy(taperStartEnabled = v >= .5f, taperStartLength = visibleLength(s, s.taperStartLength)) }),
        stroke("taperEndEnabled", "Taper End", "收笔渐细", 0f..1f, 0f,
            { if (it.taperEndEnabled) 1f else 0f },
            { s, v -> s.copy(taperEndEnabled = v >= .5f, taperEndLength = visibleLength(s, s.taperEndLength)) }),
    )

    private val taperShape = listOf(
        stroke("taperTip", "Tip size", "笔尖大小", 0f..1f, 0f,
            { it.taperStartMinimum }, { s, v -> s.copy(taperStartMinimum = v, taperEndMinimum = v) }),
        stroke("taperOpacity", "Tip fade", "笔尖淡出", 0f..1f, 0f,
            { it.taperOpacity }, { s, v -> s.copy(taperOpacity = v) }),
    )

    private val bySpeed = stroke("smoothingBySpeedEnabled", "Adjust by speed", "根据速度调整", 0f..1f, 0f,
        { if (it.smoothingBySpeed) 1f else 0f }, { s, v -> s.copy(smoothingBySpeed = v >= .5f) })

    private val correction = listOf(
        stroke("postCorrection", "Post correction", "后期修正", 0f..1f, 0f,
            { it.postCorrection }, { s, v -> s.copy(postCorrection = v) }),
        stroke("postCorrectionSharpEnabled", "Keep corners", "保留尖角", 0f..1f, 0f,
            { if (it.postCorrectionSharpAngles) 1f else 0f }, { s, v -> s.copy(postCorrectionSharpAngles = v >= .5f) }),
    )

    private val speed = listOf(
        speed("speedSizeEnabled", "Speed → Size", "速度控制大小", 0f, { if (it.enabled) 1f else 0f }, { m, v -> m.copy(enabled = v >= .5f) }),
        speed("speedSizeMinimum", "Speed size minimum", "速度最小大小", 0f, { it.minimum }, { m, v -> m.copy(minimum = v) }),
        speed("speedOpacityEnabled", "Speed → Opacity", "速度控制不透明度", 0f,
            { if (it.opacityEnabled) 1f else 0f }, { m, v -> m.copy(opacityEnabled = v >= .5f) }),
        speed("speedOpacityMinimum", "Speed opacity minimum", "速度最低不透明度", 0f,
            { it.opacityMinimum }, { m, v -> m.copy(opacityMinimum = v) }),
    )

    val all: List<BrushOptionDescriptor> = listOf(bySpeed) + switches + lengths(SHARE_LENGTH) + taperShape + correction + speed

    /** Lengths read in reference pixels or as a share of the stroke, matching the preset's taper mode. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val stroke = preset.stroke ?: StrokeSettings()
        val taperOn = stroke.taperStartEnabled || stroke.taperEndEnabled
        val range = if (stroke.taperMode == TaperLengthMode.LENGTH) PIXEL_LENGTH else SHARE_LENGTH
        val lengthOptions = lengths(range).filter {
            (it.id == "taperStartLength" && stroke.taperStartEnabled) || (it.id == "taperEndLength" && stroke.taperEndEnabled)
        }
        val velocity = preset.dynamics.velocity ?: VelocityMappings()
        val hidden = buildSet {
            if (stroke.postCorrection <= 0f) add("postCorrectionSharpEnabled")
            if (stroke.smoothing <= 0f) add("smoothingBySpeedEnabled")
            if (!velocity.enabled) add("speedSizeMinimum")
            if (!velocity.opacityEnabled) add("speedOpacityMinimum")
        }
        return (listOf(bySpeed) + switches + lengthOptions + (if (taperOn) taperShape else emptyList()) + correction + speed)
            .filterNot { it.id in hidden }
    }
}
