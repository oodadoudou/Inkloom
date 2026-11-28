package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint

/** The pressure mapping a value follows: width, deposition (opacity) or flow. */
enum class PressureTarget { WIDTH, DEPOSITION, FLOW }

/** CSP's dynamics inputs besides pen pressure. */
enum class DynamicsInput { TILT, SPEED, RANDOM }

/** One input's switch and minimum option ids for a value. */
data class DynamicsInputIds(val input: DynamicsInput, val enabledId: String, val minimumId: String)

/** An input as one brush has it now. */
data class DynamicsInputValue(val ids: DynamicsInputIds, val on: Boolean, val minimum: Float)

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
    /** Tilt, Speed and Random, in the popup's order. */
    val inputs: List<DynamicsInputIds> = emptyList(),
) {
    val inputIds: List<String> get() = listOf(enabledId, minimumId, curveShapeId) + inputs.flatMap { listOf(it.enabledId, it.minimumId) }
}

/** A channel as one brush offers it right now. A null [tilt] or [velocity] isn't offered. */
data class BrushDynamicsValues(
    val channel: BrushDynamicsChannel,
    val pressure: Boolean,
    val minimum: Float,
    val minimumRange: ClosedFloatingPointRange<Float>,
    /** The stored curve: empty is linear. */
    val curve: List<BrushCurvePoint>,
    /** The inputs this brush's program can run, in the popup's order. */
    val inputs: List<DynamicsInputValue>,
) {
    val shape: PressureCurveShape get() = EditorCurves.shapeOf(curve)

    /** Whether any input changes the value, which the row's dynamics button shows. */
    val active: Boolean get() = pressure || inputs.any { it.on }
}

/** Maps a row's value id (size, opacity, flow) to its dynamics fields, and edits them immutably. */
object BrushDynamicsChannels {
    val all: List<BrushDynamicsChannel> = listOf(
        BrushDynamicsChannel("size", PressureTarget.WIDTH, "pressureSizeEnabled", "pressureSizeMinimum",
            "pressureSizeCurveShape", inputs("tiltWidth", "speedSize", "randomSize")),
        BrushDynamicsChannel("opacity", PressureTarget.DEPOSITION, "pressureOpacityEnabled", "pressureOpacityMinimum",
            "pressureOpacityCurveShape", inputs("tiltOpacity", "speedOpacity", "randomOpacity")),
        BrushDynamicsChannel("flow", PressureTarget.FLOW, "pressureFlowEnabled", "pressureFlowMinimum", "pressureFlowCurveShape",
            inputs("tiltFlow", "speedFlow", "randomFlow")),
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
            inputs = channel.inputs.mapNotNull { ids ->
                switchValue(ids.enabledId, preset, offered)?.let { on ->
                    DynamicsInputValue(ids, on, BrushOptionDescriptors.byId(ids.minimumId)?.get(preset) ?: 0f)
                }
            },
        )
    }

    fun withInput(preset: BrushPresetV5, ids: DynamicsInputIds, on: Boolean): BrushPresetV5 = withSwitch(preset, ids.enabledId, on)

    fun withInputMinimum(preset: BrushPresetV5, ids: DynamicsInputIds, value: Float): BrushPresetV5 =
        BrushOptionDescriptors.byId(ids.minimumId)?.apply(preset, value.coerceIn(0f, 1f)) ?: preset

    private fun inputs(tilt: String, speed: String, random: String) = listOf(
        DynamicsInputIds(DynamicsInput.TILT, "${tilt}Enabled", "${tilt}Minimum"),
        DynamicsInputIds(DynamicsInput.SPEED, "${speed}Enabled", "${speed}Minimum"),
        DynamicsInputIds(DynamicsInput.RANDOM, "${random}Enabled", "${random}Minimum"),
    )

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
