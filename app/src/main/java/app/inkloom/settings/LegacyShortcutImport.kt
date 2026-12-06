package app.inkloom.settings

import android.view.KeyEvent

/** Historical defaults are recognized once at the settings import boundary. */
object LegacyShortcutImport {
    /** The version of the defaults a stored or exported list was last brought up to; see [migrated]. */
    const val DEFAULTS_VERSION = 11

    private val formerSizeDown = ShortcutBinding(ShortcutAction.BRUSH_SIZE_DECREASE, ShortcutChord(KeyEvent.KEYCODE_RIGHT_BRACKET))
    private val formerSizeUp = ShortcutBinding(ShortcutAction.BRUSH_SIZE_INCREASE, ShortcutChord(KeyEvent.KEYCODE_LEFT_BRACKET))
    private val formerFigureOnU = ShortcutBinding(ShortcutAction.SHAPE_TOOL, ShortcutChord(KeyEvent.KEYCODE_U))
    private val formerBrushOnB = ShortcutBinding(ShortcutAction.BRUSH_GROUP, ShortcutChord(KeyEvent.KEYCODE_B))

    private val formerRulerBarKey = ShortcutBinding(ShortcutAction.TOGGLE_RULER, ShortcutChord(KeyEvent.KEYCODE_R, ctrl = true))

    /** Each of CSP's View keys (version 9) and what the same key did before. */
    private val formerSnapKeys: Map<ShortcutBinding, ShortcutBinding> by lazy {
        mapOf(
            DefaultShortcutResolver.rulerBarKey to formerRulerBarKey,
            DefaultShortcutResolver.snapKeys[0] to ShortcutBinding(ShortcutAction.TOGGLE_RULER, ShortcutChord(KeyEvent.KEYCODE_1, ctrl = true)),
            DefaultShortcutResolver.snapKeys[1] to ShortcutBinding(ShortcutAction.TOGGLE_ALIGNMENT_GUIDES, ShortcutChord(KeyEvent.KEYCODE_2, ctrl = true)),
            DefaultShortcutResolver.snapKeys[2] to ShortcutBinding(ShortcutAction.TOGGLE_GRID_SNAP, ShortcutChord(KeyEvent.KEYCODE_3, ctrl = true)),
        )
    }

    /** The defaults of versions 7 and 8, before Ctrl+R and Ctrl+1 / 2 / 3 became CSP's View keys. */
    internal val defaultsBeforeSnapKeys: List<ShortcutBinding> by lazy {
        DefaultShortcutResolver.defaultsVersion10.map { formerSnapKeys[it] ?: it }
    }

    /**
     * The defaults before the keys were made exactly CSP's (version 6): ] made the brush smaller
     * and [ larger, U only picked Figure, B only the Brush group, and D, 0 and Ctrl+B were free.
     */
    internal val defaultsBeforeExactKeys: List<ShortcutBinding> by lazy {
        defaultsBeforeSnapKeys.filterNot { it in DefaultShortcutResolver.exactKeyDefaults || it in DefaultShortcutResolver.densityKeyDefaults ||
            it in DefaultShortcutResolver.rulerKeyDefaults }.map { binding ->
            when (binding) {
                DefaultShortcutResolver.sizeDownKey -> formerSizeDown
                DefaultShortcutResolver.sizeUpKey -> formerSizeUp
                DefaultShortcutResolver.figureKey -> formerFigureOnU
                DefaultShortcutResolver.brushKey -> formerBrushOnB
                else -> binding
            }
        }
    }

    /** The defaults before / and K became shortcut entries. */
    internal val defaultsBeforeViewToolKeys: List<ShortcutBinding> by lazy {
        defaultsBeforeExactKeys.filterNot { it in DefaultShortcutResolver.viewToolKeyDefaults }
    }

    /** A list from an older version, stored or imported, brought up to today's defaults. */
    fun migrated(bindings: List<ShortcutBinding>, fromVersion: Int = 0): List<ShortcutBinding> {
        val defaults = migrateLegacyDefaults(bindings)
        // J for the Blend tool came before the first numbered version; a list saved since has had its chance at it.
        return withCommandKeys(if (fromVersion < FIRST_VERSION) withBlendKey(defaults) else defaults, fromVersion)
    }

    /** The first numbered defaults version; lists saved before it carry 0. */
    private const val FIRST_VERSION = 5

    private val formerSelectionOnO = ShortcutBinding(ShortcutAction.SELECT_TOOL, ShortcutChord(KeyEvent.KEYCODE_O))
    private val selectionOnM = ShortcutBinding(ShortcutAction.SELECT_TOOL, ShortcutChord(KeyEvent.KEYCODE_M))

    /** The defaults before CSP's command keys joined them and O moved from Selection to Object; every former list is derived from these. */
    internal val defaultsBeforeCommandKeys: List<ShortcutBinding> by lazy {
        defaultsBeforeViewToolKeys.filterNot { it in DefaultShortcutResolver.commandKeyDefaults || it == formerRulerBarKey }
            .map { if (it == DefaultShortcutResolver.objectToolKey) formerSelectionOnO else it }
    }

    /** The defaults before J joined them for CSP's Blend tool. */
    private val defaultsBeforeBlend: List<ShortcutBinding> by lazy {
        defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.BLEND_TOOL }
    }

    private val canvasSnapActionsAddedAfterPreviousDefaults = setOf(
        ShortcutAction.TOGGLE_RULER,
        ShortcutAction.TOGGLE_ALIGNMENT_GUIDES,
        ShortcutAction.TOGGLE_GRID_SNAP,
    )

    private val defaultsBeforeCanvasSnapCommands: List<ShortcutBinding> by lazy {
        defaultsBeforeBlend.filterNot { it.action in canvasSnapActionsAddedAfterPreviousDefaults }
    }

    private val commonActionsAddedAfterPreviousDefaults = setOf(
        ShortcutAction.SELECT_ALL,
        ShortcutAction.DESELECT,
        ShortcutAction.SELECT_LAYER_ABOVE,
        ShortcutAction.SELECT_LAYER_BELOW,
        ShortcutAction.ROTATE_VIEW_LEFT,
        ShortcutAction.ROTATE_VIEW_RIGHT,
    )

    private val commonAliasesAddedAfterPreviousDefaults = setOf(
        ShortcutBinding(ShortcutAction.FIT_PAGE, ShortcutChord(KeyEvent.KEYCODE_AT, ctrl = true)),
    )

    private val defaultsBeforeCommonCommands: List<ShortcutBinding> by lazy {
        defaultsBeforeCanvasSnapCommands.filterNot { it.action in commonActionsAddedAfterPreviousDefaults || it in commonAliasesAddedAfterPreviousDefaults }
    }

    private val standardAliases: Set<ShortcutBinding> by lazy {
        setOf(
            ShortcutBinding(ShortcutAction.ZOOM_OUT, ShortcutChord(KeyEvent.KEYCODE_MINUS, ctrl = true)),
            ShortcutBinding(ShortcutAction.ZOOM_IN, ShortcutChord(KeyEvent.KEYCODE_SEMICOLON, ctrl = true)),
            ShortcutBinding(ShortcutAction.CUT_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F2)),
            ShortcutBinding(ShortcutAction.COPY_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F3)),
            ShortcutBinding(ShortcutAction.PASTE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F4)),
            ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_DEL)),
            ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_FORWARD_DEL, ctrl = true)),
            ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_DEL, ctrl = true)),
        )
    }

    private val defaultsBeforeStandardAliases: List<ShortcutBinding> by lazy {
        defaultsBeforeCommonCommands.filterNot { it in standardAliases }
    }

    private val toolCommandsAddedAfterClipboardDefaults = setOf(
        ShortcutAction.SHAPE_TOOL,
        ShortcutAction.TEXT_TOOL,
        ShortcutAction.HAND_TOOL,
        ShortcutAction.ROTATE_VIEW_TOOL,
    )

    private val defaultsBeforeEyedropper: List<ShortcutBinding> by lazy {
        defaultsBeforeStandardAliases.filterNot { it.action == ShortcutAction.EYEDROPPER_TOOL }
    }

    private val defaultsBeforeActualSize: List<ShortcutBinding> by lazy {
        defaultsBeforeEyedropper.filterNot { it.action == ShortcutAction.ACTUAL_SIZE }
    }

    private val clipboardDefaultsBeforeToolCommands: List<ShortcutBinding> by lazy {
        defaultsBeforeActualSize.filterNot { it.action in toolCommandsAddedAfterClipboardDefaults }
    }

    private val commandsAddedAfterInitialDefaults = setOf(
        ShortcutAction.NEW_LAYER,
        ShortcutAction.MERGE_LAYER_DOWN,
        ShortcutAction.ZOOM_OUT,
        ShortcutAction.ZOOM_IN,
    )

    private val clipboardCommandsAddedAfterWorkspaceDefaults = setOf(
        ShortcutAction.CUT_SELECTION,
        ShortcutAction.COPY_SELECTION,
        ShortcutAction.PASTE_SELECTION,
        ShortcutAction.DELETE_SELECTION,
    )

    private val workspaceDefaultsBeforeClipboard: List<ShortcutBinding> by lazy {
        clipboardDefaultsBeforeToolCommands.filterNot { it.action in clipboardCommandsAddedAfterWorkspaceDefaults }
    }

    private val previousDefaultBindings: List<ShortcutBinding> by lazy {
        workspaceDefaultsBeforeClipboard.filterNot { it.action in commandsAddedAfterInitialDefaults }
    }

    private val legacyReversedBrushSizeDefaults: List<ShortcutBinding> by lazy {
        previousDefaultBindings.map { binding ->
            when (binding.action) {
                ShortcutAction.BRUSH_SIZE_DECREASE -> binding.copy(chord = ShortcutChord(KeyEvent.KEYCODE_LEFT_BRACKET))
                ShortcutAction.BRUSH_SIZE_INCREASE -> binding.copy(chord = ShortcutChord(KeyEvent.KEYCODE_RIGHT_BRACKET))
                else -> binding
            }
        }
    }

    private val celCommandsAddedAfterPreviousDefaults = setOf(
        ShortcutAction.PREVIOUS_CEL,
        ShortcutAction.NEXT_CEL,
        ShortcutAction.NEW_CEL,
    )

    /** Every former default list; each older one is also recognised as saved before the cel commands existed. */
    private val formerDefaults: List<List<ShortcutBinding>> by lazy {
        val older = listOf(defaultsBeforeCanvasSnapCommands, defaultsBeforeCommonCommands, defaultsBeforeStandardAliases, defaultsBeforeEyedropper,
            defaultsBeforeActualSize, clipboardDefaultsBeforeToolCommands, workspaceDefaultsBeforeClipboard, legacyReversedBrushSizeDefaults, previousDefaultBindings)
        listOf(defaultsBeforeBlend, defaultsBeforeBlend.filterNot { it.action in celCommandsAddedAfterPreviousDefaults }) + older +
            older.map { list -> list.filterNot { it.action in celCommandsAddedAfterPreviousDefaults } }
    }

    /** Each former list as saved before the Zoom tool hold existed. */
    private val formerDefaultsBeforeZoomTool: List<List<ShortcutBinding>> by lazy {
        (formerDefaults + listOf(defaultsBeforeBlend)).map { list -> list.filterNot { it.action == ShortcutAction.ZOOM_VIEW_TOOL } }
    }

    /** Each former list as saved before Alt+Space held the Zoom tool too. */
    private val formerDefaultsBeforeZoomOutHold: List<List<ShortcutBinding>> by lazy {
        formerDefaults.map { list -> list.filterNot { it.action == ShortcutAction.ZOOM_VIEW_TOOL && it.chord.alt } }
    }

    /** A former default list, with or without the Blend tool's J, becomes today's defaults; a customized list is kept. */
    fun migrateLegacyDefaults(bindings: List<ShortcutBinding>): List<ShortcutBinding> {
        val core = bindings.filterNot { it.action == ShortcutAction.BLEND_TOOL && it in DefaultShortcutResolver.defaultBindings }
        val recent = listOf(defaultsBeforeViewToolKeys, defaultsBeforeExactKeys, defaultsBeforeSnapKeys,
            defaultsBeforeSnapKeys.filterNot { it in DefaultShortcutResolver.rulerKeyDefaults }).map { list -> list.filterNot { it.action == ShortcutAction.BLEND_TOOL } }
        return if (core in formerDefaults || core in formerDefaultsBeforeZoomTool || core in formerDefaultsBeforeZoomOutHold || core in recent)
            DefaultShortcutResolver.defaultBindings else bindings
    }

    /**
     * A customized list keeps every key it has and gains each of CSP's command keys whose key is
     * free. O moves from Selection to Object only where O and M both still pick Selection, which
     * is the old default and not a choice; in the same way [ and ], U and B change only where
     * they are still what the defaults used to be.
     */
    fun withCommandKeys(bindings: List<ShortcutBinding>, fromVersion: Int = 0): List<ShortcutBinding> {
        if (bindings == DefaultShortcutResolver.defaultBindings) return bindings
        val moved = if (formerSelectionOnO in bindings && selectionOnM in bindings)
            bindings.map { if (it == formerSelectionOnO) DefaultShortcutResolver.objectToolKey else it } else bindings
        // [ and ] swap only where both are still the old defaults; a pair the user set differently stays. U and B likewise.
        val swap = formerSizeDown in moved && formerSizeUp in moved
        val exact = moved.map { binding ->
            when {
                swap && binding == formerSizeDown -> DefaultShortcutResolver.sizeDownKey
                swap && binding == formerSizeUp -> DefaultShortcutResolver.sizeUpKey
                binding == formerFigureOnU -> DefaultShortcutResolver.figureKey
                binding == formerBrushOnB -> DefaultShortcutResolver.brushKey
                // A View key still doing what it did before version 9 becomes CSP's; one the user set stays.
                else -> formerSnapKeys.entries.firstOrNull { it.value == binding }?.key ?: binding
            }
        }
        // Only the keys added after the version the list was saved at: one the user deleted since stays deleted.
        val (saveAs, commands) = DefaultShortcutResolver.commandKeyDefaults.partition { it.command == CommandCatalog.SAVE_AS }
        val added = listOf(FIRST_VERSION to commands, FIRST_VERSION to DefaultShortcutResolver.viewToolKeyDefaults,
            6 to DefaultShortcutResolver.exactKeyDefaults, 8 to DefaultShortcutResolver.rulerKeyDefaults, 9 to DefaultShortcutResolver.snapKeys, 10 to saveAs)
            .filter { (version, _) -> version > fromVersion }.flatMap { it.second }
        return added.fold(withVersion11Keys(exact)) { list, default ->
            val taken = list.any { it.deviceDescriptor == null && DefaultShortcutResolver.sameInput(it.chord, default.chord) }
            if (taken) list else list + default
        }
    }

    /**
     * Version 11's keys where the version 10 ones are still there: [ and ] together, , and . together,
     * X, and the four density keys only when all four are still set (a list that kept some chose them).
     */
    private fun withVersion11Keys(bindings: List<ShortcutBinding>): List<ShortcutBinding> {
        val keys = DefaultShortcutResolver.version11Keys
        val pairs = listOf(keys.keys.take(2), keys.keys.drop(3).take(2))
        val density = DefaultShortcutResolver.densityKeyDefaults
        val moving = buildSet {
            pairs.filter { pair -> pair.all(bindings::contains) }.forEach(::addAll)
            keys.keys.elementAt(2).takeIf(bindings::contains)?.let(::add)
            if (density.all(bindings::contains)) addAll(density)
        }
        return bindings.mapNotNull { if (it in moving) keys[it] else it }
    }

    /** A customized list gains CSP's J for the Blend tool unless J, alone, or the Blend tool is already bound. */
    fun withBlendKey(bindings: List<ShortcutBinding>): List<ShortcutBinding> {
        val blend = DefaultShortcutResolver.defaultBindings.first { it.action == ShortcutAction.BLEND_TOOL }
        val taken = bindings.any { it.action == ShortcutAction.BLEND_TOOL || DefaultShortcutResolver.sameInput(it.chord, blend.chord) }
        return if (taken) bindings else bindings + blend
    }

}
