package app.inkloom.brushpresetv5

/**
 * CSP's Tool property commands that have no menu item (its shortcut file's tool… ids): each one
 * steps, sets or switches one of the brush's own options, as a tap or drag on that row would.
 */
object BrushOptionCommands {
    sealed interface Change {
        val option: String
        /** One step of [delta] on the option, clamped to its range. */
        data class Step(override val option: String, val delta: Float) : Change
        /** The option set to [value]. */
        data class Set(override val option: String, val value: Float) : Change
        /** An on / off option switched. */
        data class Toggle(override val option: String) : Change
    }

    private const val PREFIX = app.inkloom.settings.ExtraCommandCatalog.PREFIX

    /** CSP's command id (as in its shortcut file) to the option change it makes. */
    val changes: Map<String, Change> = buildMap {
        put("toolpressuretosize", Change.Toggle("pressureSizeEnabled"))
        put("toolpressuretoflow", Change.Toggle("pressureFlowEnabled"))
        put("toolbrushhardnessminus", Change.Step("hardness", -.1f))
        put("toolbrushhardnessplus", Change.Step("hardness", .1f))
        put("toolbrushflowminus", Change.Step("flow", -.1f))
        put("toolbrushflowplus", Change.Step("flow", .1f))
        for (percent in 10..100 step 10) put("toolbrushflow$percent", Change.Set("flow", percent / 100f))
        put("toolbrushthicknessminus", Change.Step("aspect", -.1f))
        put("toolbrushthicknessplus", Change.Step("aspect", .1f))
        put("toolbrushrotationcounterclockwise", Change.Step("rotation", -15f))
        put("toolbrushrotationclockwise", Change.Step("rotation", 15f))
        put("toolbrushspraysizeminus", Change.Step("sprayParticleSize", -10f))
        put("toolbrushspraysizeplus", Change.Step("sprayParticleSize", 10f))
        put("toolbrushmixcolorminus", Change.Step("paintAmount", -.1f))
        put("toolbrushmixcolorplus", Change.Step("paintAmount", .1f))
        put("toolbrushmixalphaminus", Change.Step("paintDensity", -.1f))
        put("toolbrushmixalphaplus", Change.Step("paintDensity", .1f))
        put("toolbrushmixcolorextensionminus", Change.Step("colorStretch", -.1f))
        put("toolbrushmixcolorextensionplus", Change.Step("colorStretch", .1f))
        put("toolbrushusewatercolor", Change.Toggle("colorMixMode"))
        put("toolbrushusewateredge", Change.Toggle("waterEdgeEnabled"))
        put("toolflickerreductionminus", Change.Step("smoothing", -.1f))
        put("toolflickerreductionplus", Change.Step("smoothing", .1f))
        put("toolbrushuserevision", Change.Toggle("postCorrectionEnabled"))
        put("toolbrushrevisionminus", Change.Step("postCorrection", -.1f))
        put("toolbrushrevisionplus", Change.Step("postCorrection", .1f))
        put("toolbrushusevectormagnet", Change.Toggle("vectorMagnetEnabled"))
        put("toolbrushvectormagnetminus", Change.Step("vectorMagnetStrength", -.1f))
        put("toolbrushvectormagnetplus", Change.Step("vectorMagnetStrength", .1f))
        put("toolinouttosize", Change.Toggle("taperSizeEnabled"))
        put("toolinouttoflow", Change.Toggle("taperDensityEnabled"))
        put("toolusein", Change.Toggle("taperStartEnabled"))
        put("tooluseout", Change.Toggle("taperEndEnabled"))
    }

    /** The command id Inkloom registers for CSP's [commandKey]. */
    fun id(commandKey: String): String = PREFIX + commandKey

    private val byId: Map<String, Change> = changes.mapKeys { id(it.key) }

    fun change(id: String): Change? = byId[id]

    /** The preset after [change], or null when the brush has no such option or it already has that value. */
    fun applied(change: Change, preset: BrushPresetV5): BrushPresetV5? = runCatching {
        val option = BrushOptionDescriptors.byId(change.option) ?: return null
        val range = option.valueRange
        val now = option.get(preset)
        val next = when (change) {
            is Change.Step -> now + change.delta
            is Change.Set -> change.value
            is Change.Toggle -> if (now >= .5f) 0f else 1f
        }.coerceIn(range.start, range.endInclusive)
        option.apply(preset, next).takeIf { it != preset }
    }.getOrNull()

    /** Whether [change]'s option is on (switches) or at [Change.Set]'s value, for a checked menu row. */
    fun checked(change: Change, preset: BrushPresetV5): Boolean = runCatching {
        val option = BrushOptionDescriptors.byId(change.option) ?: return false
        when (change) {
            is Change.Toggle -> option.get(preset) >= .5f
            is Change.Set -> kotlin.math.abs(option.get(preset) - change.value) < .005f
            is Change.Step -> false
        }
    }.getOrDefault(false)
}
