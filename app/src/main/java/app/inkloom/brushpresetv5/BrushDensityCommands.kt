package app.inkloom.brushpresetv5

import app.inkloom.settings.CommandCatalog

/**
 * CSP's Reduce / Increase brush density (Ctrl+Shift+O / P) and particle density (Ctrl+Shift+K / L):
 * one step on the brush's Flow and on its spray's Particle density, as a drag of those bars would.
 */
object BrushDensityCommands {
    val ids: Set<String> = setOf(CommandCatalog.BRUSH_DENSITY_DOWN, CommandCatalog.BRUSH_DENSITY_UP,
        CommandCatalog.PARTICLE_DENSITY_DOWN, CommandCatalog.PARTICLE_DENSITY_UP)

    private const val FLOW_STEP = .05f
    private const val PARTICLE_STEP = 5f

    /** The preset after [id]'s step, or null when the brush has nothing that command changes. */
    fun stepped(id: String, preset: BrushPresetV5): BrushPresetV5? = when (id) {
        CommandCatalog.BRUSH_DENSITY_DOWN -> step(preset, "flow", -FLOW_STEP)
        CommandCatalog.BRUSH_DENSITY_UP -> step(preset, "flow", FLOW_STEP)
        CommandCatalog.PARTICLE_DENSITY_DOWN -> preset.stamp?.spray?.let { step(preset, "sprayDensity", -PARTICLE_STEP) }
        CommandCatalog.PARTICLE_DENSITY_UP -> preset.stamp?.spray?.let { step(preset, "sprayDensity", PARTICLE_STEP) }
        else -> null
    }

    private fun step(preset: BrushPresetV5, optionId: String, delta: Float): BrushPresetV5? {
        val option = BrushOptionDescriptors.byId(optionId) ?: return null
        val next = (option.get(preset) + delta).coerceIn(option.valueRange.start, option.valueRange.endInclusive)
        return option.apply(preset, next).takeIf { it != preset }
    }
}
