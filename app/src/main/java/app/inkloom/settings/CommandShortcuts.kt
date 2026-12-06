package app.inkloom.settings

/**
 * Key bindings by command id. A [ShortcutAction] command keeps its own binding, so old profiles,
 * defaults and hold triggers work unchanged; any other command binds through [ShortcutAction.COMMAND].
 */
object CommandShortcuts {
    /** The command [binding] runs. */
    fun commandOf(binding: ShortcutBinding): String = binding.command ?: binding.action.name

    fun bindingsFor(bindings: List<ShortcutBinding>, id: String): List<ShortcutBinding> = bindings.filter { commandOf(it) == id }

    fun defaultsFor(id: String): List<ShortcutBinding> = bindingsFor(DefaultShortcutResolver.defaultBindings, id)

    /** The binding of another command that [chord] would replace in the same device scope. */
    fun conflict(bindings: List<ShortcutBinding>, id: String, chord: ShortcutChord, deviceDescriptor: String? = null): ShortcutBinding? =
        bindings.firstOrNull { it.deviceDescriptor == deviceDescriptor && commandOf(it) != id && DefaultShortcutResolver.sameInput(it.chord, chord) }

    /** Binds [chord] to [id], replacing the command's other keys in that scope and any command already on [chord]. */
    fun bind(
        bindings: List<ShortcutBinding>,
        id: String,
        chord: ShortcutChord,
        trigger: ShortcutTrigger = ShortcutTrigger.PRESS,
        deviceDescriptor: String? = null,
        deviceName: String? = null,
    ): List<ShortcutBinding> {
        val action = CommandCatalog.shortcutAction(id)
        val binding = if (action != null) ShortcutBinding(action, chord, trigger, deviceDescriptor, deviceName)
            else ShortcutBinding(ShortcutAction.COMMAND, chord, ShortcutTrigger.PRESS, deviceDescriptor, deviceName, command = id)
        return bindings.filterNot { existing ->
            existing.deviceDescriptor == deviceDescriptor && (commandOf(existing) == id || DefaultShortcutResolver.sameInput(existing.chord, chord))
        } + binding
    }

    fun unbind(bindings: List<ShortcutBinding>, id: String): List<ShortcutBinding> = bindings.filterNot { commandOf(it) == id }

    /** Gives [id] its default keys back, taking them from whatever holds them now. */
    fun restoreDefaults(bindings: List<ShortcutBinding>, id: String): List<ShortcutBinding> {
        CommandCatalog.shortcutAction(id)?.let { return DefaultShortcutResolver.restoreActionDefaults(bindings, it) }
        val defaults = defaultsFor(id)
        return unbind(bindings, id).filterNot { existing ->
            defaults.any { default -> existing.deviceDescriptor == default.deviceDescriptor && DefaultShortcutResolver.sameInput(existing.chord, default.chord) }
        } + defaults
    }
}
