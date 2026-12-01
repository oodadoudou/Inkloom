package app.inkloom.ui

/** CSP's mouse wheel actions in Modifier Key Settings. */
internal enum class WheelAction { SCROLL, SCROLL_SIDEWAYS, ZOOM, ROTATE, NONE }

/** What the pen's tail switch (its eraser end) does: CSP's Eraser, Eyedropper, or the current tool. */
internal enum class TailSwitchAction { ERASER, EYEDROPPER, CURRENT_TOOL }

/**
 * CSP's Modifier Key Settings as the user changed them: actions for held keys in the common
 * settings ([common]) and per tool family ([tools]), each overriding [CanvasModifierMap]'s default;
 * the wheel by held key; and the tail switch. Stored as text in AppSettings.modifierKeySettings.
 */
internal data class ModifierKeySettings(
    val common: Map<CanvasModifiers, ModifierAction> = emptyMap(),
    val tools: Map<ToolFamily, Map<CanvasModifiers, ModifierAction>> = emptyMap(),
    val wheel: Map<CanvasModifiers, WheelAction> = emptyMap(),
    val tail: TailSwitchAction = TailSwitchAction.ERASER,
) {
    /** The action for [modifiers] on [family]: the user's own for the tool, the default for the tool, the user's common, the default common. */
    fun action(family: ToolFamily, modifiers: CanvasModifiers): ModifierAction =
        tools[family]?.get(modifiers) ?: CanvasModifierMap.tools[family]?.get(modifiers) ?: common[modifiers]
            ?: CanvasModifierMap.common[modifiers] ?: ModifierAction.NONE

    /** CSP's default wheel: scroll, Shift sideways, Ctrl zoom. */
    fun wheel(modifiers: CanvasModifiers): WheelAction = wheel[modifiers] ?: when {
        modifiers.ctrl -> WheelAction.ZOOM
        modifiers.shift -> WheelAction.SCROLL_SIDEWAYS
        else -> WheelAction.SCROLL
    }

    fun encode(): String = buildList {
        common.forEach { (keys, action) -> add("common|${key(keys)}=${action.name}") }
        tools.forEach { (family, map) -> map.forEach { (keys, action) -> add("${family.name}|${key(keys)}=${action.name}") } }
        wheel.forEach { (keys, action) -> add("wheel|${key(keys)}=${action.name}") }
        if (tail != TailSwitchAction.ERASER) add("tail=${tail.name}")
    }.joinToString(";")

    companion object {
        /** The held-key combinations the settings list, in CSP's order. */
        val combinations: List<CanvasModifiers> = listOf(
            CanvasModifiers(shift = true), CanvasModifiers(ctrl = true), CanvasModifiers(alt = true),
            CanvasModifiers(shift = true, ctrl = true), CanvasModifiers(shift = true, alt = true), CanvasModifiers(ctrl = true, alt = true),
            CanvasModifiers(space = true), CanvasModifiers(shift = true, space = true), CanvasModifiers(ctrl = true, space = true),
            CanvasModifiers(alt = true, space = true),
        )
        val wheelCombinations: List<CanvasModifiers> = listOf(CanvasModifiers(), CanvasModifiers(shift = true), CanvasModifiers(ctrl = true), CanvasModifiers(alt = true))

        fun key(keys: CanvasModifiers): String = listOfNotNull("shift".takeIf { keys.shift }, "ctrl".takeIf { keys.ctrl },
            "alt".takeIf { keys.alt }, "space".takeIf { keys.space }).joinToString("+").ifEmpty { "none" }

        private fun keys(text: String): CanvasModifiers? {
            val parts = text.split('+').toSet()
            if (parts.any { it !in setOf("shift", "ctrl", "alt", "space", "none") }) return null
            return CanvasModifiers("shift" in parts, "ctrl" in parts, "alt" in parts, "space" in parts)
        }

        fun decode(raw: String?): ModifierKeySettings {
            val common = HashMap<CanvasModifiers, ModifierAction>()
            val tools = HashMap<ToolFamily, HashMap<CanvasModifiers, ModifierAction>>()
            val wheel = HashMap<CanvasModifiers, WheelAction>()
            var tail = TailSwitchAction.ERASER
            raw.orEmpty().split(';').filter { it.isNotBlank() }.forEach { entry ->
                val name = entry.substringBefore('=')
                val value = entry.substringAfter('=', "")
                if (name == "tail") { tail = TailSwitchAction.entries.firstOrNull { it.name == value } ?: tail; return@forEach }
                val scope = name.substringBefore('|')
                val keys = keys(name.substringAfter('|', "")) ?: return@forEach
                when (scope) {
                    "wheel" -> WheelAction.entries.firstOrNull { it.name == value }?.let { wheel[keys] = it }
                    "common" -> ModifierAction.entries.firstOrNull { it.name == value }?.let { common[keys] = it }
                    else -> {
                        val family = ToolFamily.entries.firstOrNull { it.name == scope } ?: return@forEach
                        ModifierAction.entries.firstOrNull { it.name == value }?.let { tools.getOrPut(family) { HashMap() }[keys] = it }
                    }
                }
            }
            return ModifierKeySettings(common, tools, wheel, tail)
        }
    }
}
