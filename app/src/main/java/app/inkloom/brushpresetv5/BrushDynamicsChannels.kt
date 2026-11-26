package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint

/** The pressure mapping a value follows: width, deposition (opacity) or flow. */
enum class PressureTarget { WIDTH, DEPOSITION, FLOW }

/**
 * One value's dynamics, by option id: the pressure switch, minimum and curve, plus the tilt and
 * speed switches that drive the same value. Null ids mean the schema has no such input for it.
 */
data class BrushDynamicsChannel(
    val valueId: String,
    val target: PressureTarget,
    val enabledId: String,
    val minimumId: String,
    val curveShapeId: String,
    val tiltId: String? = null,
    val velocityId: String? = null,
) {
    val inputIds: List<String> get() = listOfNotNull(enabledId, minimumId, curveShapeId, tiltId, velocityId)
}

/** A channel as one brush offers it right now. A null [tilt] or [velocity] isn't offered. */
data class BrushDynamicsValues(
    val channel: BrushDynamicsChannel,
    val pressure: Boolean,
    val minimum: Float,
    val minimumRange: ClosedFloatingPointRange<Float>,
    /** The stored curve: empty is linear. */
    val curve: List<BrushCurvePoint>,
    val tilt: Boolean?,
    val velocity: Boolean?,
) {
    val shape: PressureCurveShape get() = EditorCurves.shapeOf(curve)

    /** Whether any input changes the value, which the row's dynamics button shows. */
    val active: Boolean get() = pressure || tilt == true || velocity == true
}

/** Maps a row's value id (size, opacity, flow) to its dynamics fields, and edits them immutably. */
object BrushDynamicsChannels {
    val all: List<BrushDynamicsChannel> = listOf(
        BrushDynamicsChannel("size", PressureTarget.WIDTH, "pressureSizeEnabled", "pressureSizeMinimum",
            "pressureSizeCurveShape", tiltId = "tiltWidthEnabled", velocityId = "speedSizeEnabled"),
        BrushDynamicsChannel("opacity", PressureTarget.DEPOSITION, "pressureOpacityEnabled", "pressureOpacityMinimum",
            "pressureOpacityCurveShape", velocityId = "speedOpacityEnabled"),
        BrushDynamicsChannel("flow", PressureTarget.FLOW, "pressureFlowEnabled", "pressureFlowMinimum", "pressureFlowCurveShape"),
    )

    private val byValue = all.associateBy { it.valueId }

    fun channel(valueId: String): BrushDynamicsChannel? = byValue[valueId]

    /** Option ids the production program of [preset] can execute; computing it compiles the preset several times. */
    fun offeredIds(preset: BrushPresetV5): Set<String> =
        BrushOptionDescriptors.productionPanels(preset).flatMap { it.second }.mapTo(mutableSetOf()) { it.id }

    /**
     * The dynamics [valueId] has on [preset], or null when the brush's family or program has no
     * pressure for it. Tilt and speed appear only when [offered] includes them.
     */
    fun forPreset(valueId: String, preset: BrushPresetV5, offered: Set<String> = offeredIds(preset)): BrushDynamicsValues? {
        val channel = channel(valueId) ?: return null
        val enabled = BrushOptionDescriptors.option(channel.enabledId)
        if (!enabled.isAvailableFor(preset.identity.family) || channel.enabledId !in offered) return null
        val minimum = BrushOptionDescriptors.option(channel.minimumId)
        return BrushDynamicsValues(
            channel = channel,
            pressure = enabled.get(preset) >= .5f,
            minimum = minimum.get(preset),
            minimumRange = minimum.valueRange,
            curve = curveOf(preset.dynamics.pressure, channel.target),
            tilt = switchValue(channel.tiltId, preset, offered),
            velocity = switchValue(channel.velocityId, preset, offered),
        )
    }

    fun withPressure(preset: BrushPresetV5, channel: BrushDynamicsChannel, on: Boolean): BrushPresetV5 =
        BrushOptionDescriptors.option(channel.enabledId).apply(preset, if (on) 1f else 0f)

    fun withMinimum(preset: BrushPresetV5, channel: BrushDynamicsChannel, value: Float): BrushPresetV5 {
        val option = BrushOptionDescriptors.option(channel.minimumId)
        return option.apply(preset, value.coerceIn(option.valueRange.start, option.valueRange.endInclusive))
    }

    fun withShape(preset: BrushPresetV5, channel: BrushDynamicsChannel, shape: PressureCurveShape): BrushPresetV5 =
        BrushOptionDescriptors.option(channel.curveShapeId).apply(preset, shape.ordinal.toFloat())

    /** [preset] with the channel's curve set to [points] (stored form: the diagonal becomes linear). */
    fun withCurve(preset: BrushPresetV5, channel: BrushDynamicsChannel, points: List<BrushCurvePoint>): BrushPresetV5 {
        if (!BrushOptionDescriptors.option(channel.enabledId).isAvailableFor(preset.identity.family)) return preset
        val stored = PressureCurveEditing.stored(points)
        val pressure = preset.dynamics.pressure
        val next = when (channel.target) {
            PressureTarget.WIDTH -> pressure.copy(widthCurve = stored)
            PressureTarget.DEPOSITION -> pressure.copy(depositionCurve = stored)
            PressureTarget.FLOW -> pressure.copy(flowCurve = stored)
        }
        return preset.copy(dynamics = preset.dynamics.copy(pressure = next))
    }

    fun withTilt(preset: BrushPresetV5, channel: BrushDynamicsChannel, on: Boolean): BrushPresetV5 =
        withSwitch(preset, channel.tiltId, on)

    fun withVelocity(preset: BrushPresetV5, channel: BrushDynamicsChannel, on: Boolean): BrushPresetV5 =
        withSwitch(preset, channel.velocityId, on)

    fun curveOf(pressure: PressureMappings, target: PressureTarget): List<BrushCurvePoint> = when (target) {
        PressureTarget.WIDTH -> pressure.widthCurve
        PressureTarget.DEPOSITION -> pressure.depositionCurve
        PressureTarget.FLOW -> pressure.flowCurve
    }

    private fun switchValue(id: String?, preset: BrushPresetV5, offered: Set<String>): Boolean? {
        if (id == null || id !in offered) return null
        val option = BrushOptionDescriptors.byId(id) ?: return null
        return option.get(preset) >= .5f
    }

    private fun withSwitch(preset: BrushPresetV5, id: String?, on: Boolean): BrushPresetV5 {
        val option = id?.let(BrushOptionDescriptors::byId) ?: return preset
        return option.apply(preset, if (on) 1f else 0f)
    }
}
