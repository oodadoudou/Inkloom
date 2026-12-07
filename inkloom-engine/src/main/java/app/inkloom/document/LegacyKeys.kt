package app.inkloom.document

object LegacyKeys {
    const val EFFECT_LINE_SHAPE = "csp"
    const val WET_MIX_MODE = "cspMode"
    const val COLOR_MIX_MODE = "cspColorMixMode"
    const val PIGMENT_MIXING_MODE = "cspPigmentMixingMode"
    const val BRIGHTNESS_CORRECTION = "cspBrightnessCorrection"

    private val commandPrefixes = listOf("csp." to "cmd.", "csp:" to "ext:")

    private val engineOptions = mapOf(
        "repair.colorMix" to "csp.colorMix",
        "repair.textureAndTips" to "csp.textureAndTips",
        "repair.dualTips" to "csp.dualTips",
        "repair.dynamics" to "csp.dynamics",
    )

    /** Built-in workspaces saved under an earlier name, to the name they have now. */
    private val workspaceNames = mapOf("SAI" to "TWO_COLUMN")

    fun workspace(name: String): String = workspaceNames[name] ?: name

    private val renamedOptions = engineOptions.entries.associate { (new, old) -> old to new }

    fun command(id: String): String =
        commandPrefixes.firstOrNull { id.startsWith(it.first) }?.let { (old, new) -> new + id.removePrefix(old) } ?: id

    fun option(values: Map<String, String>, key: String): String? = values[key] ?: engineOptions[key]?.let(values::get)

    fun options(values: Map<String, String>): Map<String, String> =
        if (values.keys.none(renamedOptions::containsKey)) values else values.mapKeys { (key, _) -> renamedOptions[key] ?: key }
}
