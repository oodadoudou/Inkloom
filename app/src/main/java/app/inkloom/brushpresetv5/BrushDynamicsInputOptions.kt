package app.inkloom.brushpresetv5

/** CSP's dynamics inputs besides pressure: Tilt, Speed and Random for size, opacity and density (flow). */
internal object BrushDynamicsInputOptions {
    private fun option(id: String, label: String, group: BrushOptionGroup, get: (BrushPresetV5) -> Float, set: (BrushPresetV5, Float) -> BrushPresetV5) =
        BrushOptionDescriptor(id, label, group, 0f..1f, 0f, null, get = get, set = set)

    private fun switch(on: Boolean) = if (on) 1f else 0f

    private fun random(preset: BrushPresetV5) = preset.dynamics.random ?: RandomMappings()
    private fun BrushPresetV5.withRandom(change: (RandomMappings) -> RandomMappings) =
        copy(dynamics = dynamics.copy(random = change(random(this))))
    private fun BrushPresetV5.withTilt(change: (TiltMappings) -> TiltMappings) = copy(dynamics = dynamics.copy(tilt = change(dynamics.tilt)))
    private fun velocity(preset: BrushPresetV5) = preset.dynamics.velocity ?: VelocityMappings()
    private fun BrushPresetV5.withVelocity(change: (VelocityMappings) -> VelocityMappings) =
        copy(dynamics = dynamics.copy(velocity = change(velocity(this))))

    /** Chinese labels for every option below. */
    val chinese: Map<String, String> = mapOf(
        "tiltWidthMinimum" to "倾斜大小最小值",
        "tiltWidthMaximum" to "倾斜大小最大值",
        "tiltOpacityEnabled" to "倾斜控制不透明度",
        "tiltOpacityMinimum" to "倾斜不透明度最小值",
        "tiltFlowEnabled" to "倾斜控制浓度",
        "tiltFlowMinimum" to "倾斜浓度最小值",
        "speedFlowEnabled" to "速度控制浓度",
        "speedFlowMinimum" to "速度浓度最小值",
        "randomSizeEnabled" to "随机控制大小",
        "randomSizeMinimum" to "随机大小最小值",
        "randomOpacityEnabled" to "随机控制不透明度",
        "randomOpacityMinimum" to "随机不透明度最小值",
        "randomFlowEnabled" to "随机控制浓度",
        "randomFlowMinimum" to "随机浓度最小值",
    )

    val all: List<BrushOptionDescriptor> = listOf(
        option("tiltWidthMinimum", "Tilt size minimum", BrushOptionGroup.TILT, { it.dynamics.tilt.widthMinimum.coerceIn(0f, 1f) },
            { p, v -> p.withTilt { it.copy(widthMinimum = v) } }),
        // CSP's tilt Maximum: laid flat, the size can grow past full (G pen 150 %).
        BrushOptionDescriptor("tiltWidthMaximum", "Tilt size maximum", BrushOptionGroup.TILT, 1f..5f, 1f, null,
            get = { it.dynamics.tilt.sizeMaximum.coerceIn(1f, 5f) }, set = { p, v -> p.withTilt { it.copy(sizeMaximum = v) } }),
        option("tiltOpacityEnabled", "Tilt → Opacity", BrushOptionGroup.TILT, { switch(it.dynamics.tilt.opacityEnabled) },
            { p, v -> p.withTilt { it.copy(opacityEnabled = v >= .5f) } }),
        option("tiltOpacityMinimum", "Tilt opacity minimum", BrushOptionGroup.TILT, { it.dynamics.tilt.opacityMinimum },
            { p, v -> p.withTilt { it.copy(opacityMinimum = v) } }),
        option("tiltFlowEnabled", "Tilt → Density", BrushOptionGroup.TILT, { switch(it.dynamics.tilt.flowEnabled) },
            { p, v -> p.withTilt { it.copy(flowEnabled = v >= .5f) } }),
        option("tiltFlowMinimum", "Tilt density minimum", BrushOptionGroup.TILT, { it.dynamics.tilt.flowMinimum },
            { p, v -> p.withTilt { it.copy(flowMinimum = v) } }),
        option("speedFlowEnabled", "Speed → Density", BrushOptionGroup.STROKE, { switch(velocity(it).flowEnabled) },
            { p, v -> p.withVelocity { it.copy(flowEnabled = v >= .5f) } }),
        option("speedFlowMinimum", "Speed density minimum", BrushOptionGroup.STROKE, { velocity(it).flowMinimum },
            { p, v -> p.withVelocity { it.copy(flowMinimum = v) } }),
        option("randomSizeEnabled", "Random → Size", BrushOptionGroup.PRESSURE, { switch(random(it).sizeEnabled) },
            { p, v -> p.withRandom { it.copy(sizeEnabled = v >= .5f) } }),
        option("randomSizeMinimum", "Random size minimum", BrushOptionGroup.PRESSURE, { random(it).sizeMinimum },
            { p, v -> p.withRandom { it.copy(sizeMinimum = v) } }),
        option("randomOpacityEnabled", "Random → Opacity", BrushOptionGroup.PRESSURE, { switch(random(it).opacityEnabled) },
            { p, v -> p.withRandom { it.copy(opacityEnabled = v >= .5f) } }),
        option("randomOpacityMinimum", "Random opacity minimum", BrushOptionGroup.PRESSURE, { random(it).opacityMinimum },
            { p, v -> p.withRandom { it.copy(opacityMinimum = v) } }),
        option("randomFlowEnabled", "Random → Density", BrushOptionGroup.PRESSURE, { switch(random(it).flowEnabled) },
            { p, v -> p.withRandom { it.copy(flowEnabled = v >= .5f) } }),
        option("randomFlowMinimum", "Random density minimum", BrushOptionGroup.PRESSURE, { random(it).flowMinimum },
            { p, v -> p.withRandom { it.copy(flowMinimum = v) } }),
    )

    /** Every input is offered; a minimum only while its switch is on, as the dynamics popup shows it. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> = all.filter { option ->
        !option.id.endsWith("Minimum") ||
            (BrushOptionDescriptors.byId(option.id.removeSuffix("Minimum") + "Enabled")?.get(preset) ?: 0f) >= .5f
    }
}
