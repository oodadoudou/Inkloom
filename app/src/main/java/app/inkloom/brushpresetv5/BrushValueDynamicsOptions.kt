package app.inkloom.brushpresetv5

import app.inkloom.document.CspBrushGap

/**
 * CSP's dynamics on Thickness, Gap (Fixed only), Texture density, spray Particle size and density,
 * and Color jitter's hue, saturation, value and sub colour: each input a switch, and its minimum
 * while it is on, as the size, opacity and density inputs are.
 */
internal object BrushValueDynamicsOptions {
    val chinese = mutableMapOf<String, String>()

    private enum class Input(val key: String, val en: String, val zh: String) {
        PRESSURE("Pressure", "Pressure", "笔压"),
        TILT("Tilt", "Tilt", "倾斜"),
        SPEED("Speed", "Speed", "速度"),
        RANDOM("Random", "Random", "随机"),
    }

    private class Value(
        val key: String, val en: String, val zh: String, val group: BrushOptionGroup, val inputs: List<Input>,
        val get: (DynamicsSettings) -> InputDynamics?, val set: (DynamicsSettings, InputDynamics) -> DynamicsSettings,
        val offered: (BrushPresetV5) -> Boolean,
    )

    private fun stampOrWet(preset: BrushPresetV5) = CompiledBrushProgramV5.compile(preset).backend in
        setOf(RenderBackend.ASSET_STAMP, RenderBackend.PROCEDURAL_STAMP, RenderBackend.WET_PAINT)

    private val all4 = Input.entries.toList()
    private val values = listOf(
        Value("thickness", "Thickness", "厚度", BrushOptionGroup.TIP, all4, { it.thickness }, { d, v -> d.copy(thickness = v) }, ::stampOrWet),
        // CSP: Gap's dynamics act only while Gap is Fixed.
        Value("gap", "Gap", "间隔", BrushOptionGroup.SPACING, all4, { it.gap }, { d, v -> d.copy(gap = v) },
            { stampOrWet(it) && (it.spacing?.gap ?: CspBrushGap.FIXED) == CspBrushGap.FIXED }),
        Value("textureDensity", "Texture density", "纹理浓度", BrushOptionGroup.PAPER, all4, { it.textureDensity },
            { d, v -> d.copy(textureDensity = v) }, { it.textureGrain != null && stampOrWet(it) }),
        // Particle pressure is the spray's own setting; these are its other inputs.
        Value("particleSize", "Particle size", "粒子大小", BrushOptionGroup.SPRAY, all4.drop(1), { it.particleSize },
            { d, v -> d.copy(particleSize = v) }, { it.stamp?.spray != null }),
        Value("particleDensity", "Particle density", "粒子密度", BrushOptionGroup.SPRAY, all4.drop(1), { it.particleDensity },
            { d, v -> d.copy(particleDensity = v) }, { it.stamp?.spray != null }),
        Value("hueJitter", "Hue", "色相", BrushOptionGroup.COLOR_JITTER, all4.dropLast(1), { it.hueJitter },
            { d, v -> d.copy(hueJitter = v) }, { it.stamp?.colorJitter != null }),
        Value("saturationJitter", "Saturation", "饱和度", BrushOptionGroup.COLOR_JITTER, all4.dropLast(1), { it.saturationJitter },
            { d, v -> d.copy(saturationJitter = v) }, { it.stamp?.colorJitter != null }),
        Value("valueJitter", "Value", "明度", BrushOptionGroup.COLOR_JITTER, all4.dropLast(1), { it.valueJitter },
            { d, v -> d.copy(valueJitter = v) }, { it.stamp?.colorJitter != null }),
        Value("subColorJitter", "Sub color", "辅助色", BrushOptionGroup.COLOR_JITTER, all4.dropLast(1), { it.subColorJitter },
            { d, v -> d.copy(subColorJitter = v) }, { it.stamp?.colorJitter != null }),
    )

    private fun InputDynamics.enabled(input: Input) = when (input) {
        Input.PRESSURE -> pressureEnabled; Input.TILT -> tiltEnabled; Input.SPEED -> speedEnabled; Input.RANDOM -> randomEnabled
    }
    private fun InputDynamics.minimum(input: Input) = when (input) {
        Input.PRESSURE -> pressureMinimum; Input.TILT -> tiltMinimum; Input.SPEED -> speedMinimum; Input.RANDOM -> randomMinimum
    }
    private fun InputDynamics.withEnabled(input: Input, on: Boolean) = when (input) {
        Input.PRESSURE -> copy(pressureEnabled = on); Input.TILT -> copy(tiltEnabled = on)
        Input.SPEED -> copy(speedEnabled = on); Input.RANDOM -> copy(randomEnabled = on)
    }
    private fun InputDynamics.withMinimum(input: Input, value: Float) = when (input) {
        Input.PRESSURE -> copy(pressureMinimum = value); Input.TILT -> copy(tiltMinimum = value)
        Input.SPEED -> copy(speedMinimum = value); Input.RANDOM -> copy(randomMinimum = value)
    }

    private fun option(value: Value, input: Input, minimum: Boolean): BrushOptionDescriptor {
        val id = value.key + input.key + if (minimum) "Minimum" else "Enabled"
        chinese[id] = if (minimum) "${value.zh}${input.zh}最小值" else "${input.zh}控制${value.zh}"
        val label = if (minimum) "${value.en} ${input.en.lowercase()} minimum" else "${input.en} → ${value.en}"
        fun current(preset: BrushPresetV5) = value.get(preset.dynamics) ?: InputDynamics()
        return BrushOptionDescriptor(id, label, value.group, 0f..1f, 0f, null,
            get = { p -> if (minimum) current(p).minimum(input) else if (current(p).enabled(input)) 1f else 0f },
            set = { p, v ->
                val next = if (minimum) current(p).withMinimum(input, v.coerceIn(0f, 1f)) else current(p).withEnabled(input, v >= .5f)
                p.copy(dynamics = value.set(p.dynamics, next))
            })
    }

    private val rows: List<Pair<Value, List<Pair<Input, Pair<BrushOptionDescriptor, BrushOptionDescriptor>>>>> = values.map { value ->
        value to value.inputs.map { input -> input to (option(value, input, false) to option(value, input, true)) }
    }

    val all: List<BrushOptionDescriptor> = rows.flatMap { (_, inputs) -> inputs.flatMap { (_, pair) -> listOf(pair.first, pair.second) } }

    /** The rows a brush shows: each value it has, a minimum only while its input is on. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> = rows.filter { (value, _) -> value.offered(preset) }
        .flatMap { (value, inputs) ->
            val current = value.get(preset.dynamics) ?: InputDynamics()
            inputs.flatMap { (input, pair) -> if (current.enabled(input)) listOf(pair.first, pair.second) else listOf(pair.first) }
        }
}
