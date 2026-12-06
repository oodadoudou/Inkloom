package app.inkloom.settings

import android.view.KeyEvent
import app.inkloom.document.LayerAdjustmentKind

enum class ShortcutAction {
    PEN_OR_PENCIL_GROUP,
    PEN_GROUP,
    PENCIL_GROUP,
    BRUSH_GROUP,
    TOGGLE_ERASER,
    /** CSP's Blend tool (J), with the blend brush it last used. */
    BLEND_TOOL,
    HIGHLIGHTER_TOOL,
    SELECT_TOOL,
    HAND_TOOL,
    ROTATE_VIEW_TOOL,
    /** CSP's Zoom tool, held: drag to zoom about the contact. */
    ZOOM_VIEW_TOOL,
    EYEDROPPER_TOOL,
    SHAPE_TOOL,
    TEXT_TOOL,
    NOTE_TOOL,
    LINK_TOOL,
    IMAGE_TOOL,
    LASER_TOOL,
    BRUSH_SIZE_DECREASE,
    BRUSH_SIZE_INCREASE,
    OPACITY_DECREASE,
    OPACITY_INCREASE,
    PREVIOUS_BRUSH,
    NEXT_BRUSH,
    CUT_SELECTION,
    COPY_SELECTION,
    PASTE_SELECTION,
    PASTE_SELECTION_AT_VIEW,
    DELETE_SELECTION,
    SELECT_ALL,
    DESELECT,
    UNDO,
    REDO,
    NEW_LAYER,
    MERGE_LAYER_DOWN,
    SELECT_LAYER_ABOVE,
    SELECT_LAYER_BELOW,
    ZOOM_OUT,
    ZOOM_IN,
    ROTATE_VIEW_LEFT,
    ROTATE_VIEW_RIGHT,
    FIT_PAGE,
    ACTUAL_SIZE,
    FIT_WIDTH,
    RESET_VIEW_ROTATION,
    FLIP_VIEW_HORIZONTAL,
    OBTAIN_SCREEN_COLOR,
    TOGGLE_RULER,
    TOGGLE_GRID_SNAP,
    TOGGLE_ALIGNMENT_GUIDES,
    PREVIOUS_PAGE,
    NEXT_PAGE,
    PAGE_BACK,
    PAGE_FORWARD,
    TOGGLE_BRUSH_PANEL,
    TOGGLE_LAYER_PANEL,
    TOGGLE_PANELS,
    SAVE_CHECKPOINT,
    QUICK_SLOT_1,
    QUICK_SLOT_2,
    QUICK_SLOT_3,
    QUICK_SLOT_4,
    QUICK_SLOT_5,
    QUICK_SLOT_6,
    QUICK_SLOT_7,
    QUICK_SLOT_8,
    /** CSP's Animation › Show previous cel / Show next cel / New animation cel. */
    PREVIOUS_CEL,
    NEXT_CEL,
    NEW_CEL,
    /** A binding for a registered command that has no action of its own; [ShortcutBinding.command] names it. */
    COMMAND,
}

enum class ShortcutCategory {
    QUICK_ACCESS, TOOLS, BRUSH_GROUPS, BRUSH_ADJUSTMENTS, EDITING, CANVAS, PAGES, LAYERS, ANIMATION, PANELS,
    /** CSP's "Pop-up palettes": a palette shown for now at the pen. */
    POPUP_PALETTES,
    FILE, FILTERS, AUTO_ACTIONS,
}

fun ShortcutAction.category(): ShortcutCategory = when (this) {
    ShortcutAction.PEN_OR_PENCIL_GROUP, ShortcutAction.PEN_GROUP, ShortcutAction.PENCIL_GROUP, ShortcutAction.BRUSH_GROUP,
    ShortcutAction.PREVIOUS_BRUSH, ShortcutAction.NEXT_BRUSH -> ShortcutCategory.BRUSH_GROUPS
    ShortcutAction.TOGGLE_ERASER, ShortcutAction.BLEND_TOOL, ShortcutAction.HIGHLIGHTER_TOOL, ShortcutAction.SELECT_TOOL, ShortcutAction.HAND_TOOL,
    ShortcutAction.ROTATE_VIEW_TOOL, ShortcutAction.ZOOM_VIEW_TOOL, ShortcutAction.EYEDROPPER_TOOL, ShortcutAction.SHAPE_TOOL, ShortcutAction.TEXT_TOOL,
    ShortcutAction.NOTE_TOOL, ShortcutAction.LINK_TOOL, ShortcutAction.IMAGE_TOOL,
    ShortcutAction.LASER_TOOL -> ShortcutCategory.TOOLS
    ShortcutAction.BRUSH_SIZE_DECREASE, ShortcutAction.BRUSH_SIZE_INCREASE, ShortcutAction.OPACITY_DECREASE,
    ShortcutAction.OPACITY_INCREASE -> ShortcutCategory.BRUSH_ADJUSTMENTS
    ShortcutAction.CUT_SELECTION, ShortcutAction.COPY_SELECTION, ShortcutAction.PASTE_SELECTION, ShortcutAction.PASTE_SELECTION_AT_VIEW, ShortcutAction.DELETE_SELECTION,
    ShortcutAction.SELECT_ALL, ShortcutAction.DESELECT,
    ShortcutAction.UNDO, ShortcutAction.REDO -> ShortcutCategory.EDITING
    ShortcutAction.ZOOM_OUT, ShortcutAction.ZOOM_IN, ShortcutAction.ROTATE_VIEW_LEFT, ShortcutAction.ROTATE_VIEW_RIGHT,
    ShortcutAction.FIT_PAGE, ShortcutAction.ACTUAL_SIZE,
    ShortcutAction.FIT_WIDTH, ShortcutAction.RESET_VIEW_ROTATION, ShortcutAction.FLIP_VIEW_HORIZONTAL, ShortcutAction.OBTAIN_SCREEN_COLOR, ShortcutAction.TOGGLE_RULER,
    ShortcutAction.TOGGLE_GRID_SNAP, ShortcutAction.TOGGLE_ALIGNMENT_GUIDES -> ShortcutCategory.CANVAS
    ShortcutAction.PREVIOUS_PAGE, ShortcutAction.NEXT_PAGE,
    ShortcutAction.PAGE_BACK, ShortcutAction.PAGE_FORWARD -> ShortcutCategory.PAGES
    ShortcutAction.NEW_LAYER, ShortcutAction.MERGE_LAYER_DOWN, ShortcutAction.SELECT_LAYER_ABOVE,
    ShortcutAction.SELECT_LAYER_BELOW -> ShortcutCategory.LAYERS
    ShortcutAction.PREVIOUS_CEL, ShortcutAction.NEXT_CEL, ShortcutAction.NEW_CEL -> ShortcutCategory.ANIMATION
    ShortcutAction.TOGGLE_BRUSH_PANEL, ShortcutAction.TOGGLE_LAYER_PANEL, ShortcutAction.TOGGLE_PANELS -> ShortcutCategory.PANELS
    ShortcutAction.SAVE_CHECKPOINT, ShortcutAction.COMMAND -> ShortcutCategory.FILE
    ShortcutAction.QUICK_SLOT_1, ShortcutAction.QUICK_SLOT_2, ShortcutAction.QUICK_SLOT_3, ShortcutAction.QUICK_SLOT_4,
    ShortcutAction.QUICK_SLOT_5, ShortcutAction.QUICK_SLOT_6, ShortcutAction.QUICK_SLOT_7, ShortcutAction.QUICK_SLOT_8 -> ShortcutCategory.QUICK_ACCESS
}

enum class ShortcutMatchMode { KEY_CODE, SCAN_CODE }
enum class ShortcutTrigger { PRESS, HOLD }
enum class ShortcutPhase { PRESS, RELEASE }

data class ShortcutChord(
    val keyCode: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val scanCode: Int = 0,
    val matchMode: ShortcutMatchMode = ShortcutMatchMode.KEY_CODE,
)

data class ShortcutBinding(
    val action: ShortcutAction,
    val chord: ShortcutChord,
    val trigger: ShortcutTrigger = ShortcutTrigger.PRESS,
    val deviceDescriptor: String? = null,
    val deviceName: String? = null,
    /** The registered command for a [ShortcutAction.COMMAND] binding. */
    val command: String? = null,
)

data class ShortcutActivation(
    val action: ShortcutAction,
    val phase: ShortcutPhase,
    val trigger: ShortcutTrigger,
    val command: String? = null,
)

data class KeyInputDiagnostic(
    val phase: ShortcutPhase,
    val keyCode: Int,
    val scanCode: Int,
    val metaState: Int,
    val deviceId: Int,
    val deviceName: String?,
    val deviceDescriptor: String?,
    val source: Int,
    val matchedAction: ShortcutAction?,
)

object DefaultShortcutResolver {
    private fun command(id: String, keyCode: Int, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false) =
        ShortcutBinding(ShortcutAction.COMMAND, ShortcutChord(keyCode, ctrl, alt, shift), command = id)

    /** CSP's O: the Operation tool's Object sub tool. Until version 4 of the defaults O picked Selection, as M does. */
    val objectToolKey: ShortcutBinding = command(CommandCatalog.OBJECT_TOOL, KeyEvent.KEYCODE_O)

    /**
     * CSP's View menu keys, defaults since version 9: Ctrl+R Ruler bar and Ctrl+1 / 2 / 3 Snap to
     * ruler, special ruler and grid. Before, Ctrl+R and Ctrl+1 showed the on-canvas ruler, Ctrl+2
     * the alignment guides and Ctrl+3 the snapping grid.
     */
    val rulerBarKey: ShortcutBinding = command(CommandCatalog.RULER_BAR, KeyEvent.KEYCODE_R, ctrl = true)
    val snapKeys: List<ShortcutBinding> = listOf(
        command(CommandCatalog.SNAP_TO_RULER, KeyEvent.KEYCODE_1, ctrl = true),
        command(CommandCatalog.SNAP_TO_SPECIAL_RULER, KeyEvent.KEYCODE_2, ctrl = true),
        command(CommandCatalog.SNAP_TO_GRID, KeyEvent.KEYCODE_3, ctrl = true),
    )

    /**
     * CSP's default keys (its manual's Tool, Menu and Optional Shortcuts) for commands with no
     * [ShortcutAction] of their own, and Ctrl+R for the ruler. They joined the defaults together
     * in version 4, so saved lists from before are recognised without them.
     */
    val commandKeyDefaults: List<ShortcutBinding> = listOf(
        command(CommandCatalog.AUTO_SELECT_TOOL, KeyEvent.KEYCODE_W),
        command(CommandCatalog.FILL_OR_GRADIENT_TOOL, KeyEvent.KEYCODE_G),
        command(CommandCatalog.CORRECT_LINE_TOOL, KeyEvent.KEYCODE_Y),
        command(CommandCatalog.SWAP_COLORS, KeyEvent.KEYCODE_X),
        // CSP's File > Save as: Shift+Alt+S, Ctrl+Shift+S and Ctrl+Alt+S (version 10). Save duplicate has none.
        command(CommandCatalog.SAVE_AS, KeyEvent.KEYCODE_S, alt = true, shift = true),
        command(CommandCatalog.SAVE_AS, KeyEvent.KEYCODE_S, ctrl = true, shift = true),
        command(CommandCatalog.SAVE_AS, KeyEvent.KEYCODE_S, ctrl = true, alt = true),
        command(CommandCatalog.TRANSPARENT_COLOR, KeyEvent.KEYCODE_C),
        command(CommandCatalog.CLEAR_OUTSIDE, KeyEvent.KEYCODE_FORWARD_DEL, shift = true),
        command(CommandCatalog.CLEAR_OUTSIDE, KeyEvent.KEYCODE_DEL, shift = true),
        command(CommandCatalog.FILL_SELECTION, KeyEvent.KEYCODE_FORWARD_DEL, alt = true),
        command(CommandCatalog.FILL_SELECTION, KeyEvent.KEYCODE_DEL, alt = true),
        command(CommandCatalog.tonalId(LayerAdjustmentKind.HUE_SATURATION), KeyEvent.KEYCODE_U, ctrl = true),
        command(CommandCatalog.tonalId(LayerAdjustmentKind.INVERT), KeyEvent.KEYCODE_I, ctrl = true),
        command(CommandCatalog.TRANSFORM, KeyEvent.KEYCODE_T, ctrl = true),
        command(CommandCatalog.FREE_TRANSFORM, KeyEvent.KEYCODE_T, ctrl = true, shift = true),
        command(CommandCatalog.GROUP_LAYERS, KeyEvent.KEYCODE_G, ctrl = true),
        command(CommandCatalog.UNGROUP_LAYERS, KeyEvent.KEYCODE_G, ctrl = true, shift = true),
        command(CommandCatalog.CLIP_LAYER, KeyEvent.KEYCODE_G, ctrl = true, alt = true),
        command(CommandCatalog.MERGE_SELECTED, KeyEvent.KEYCODE_E, alt = true, shift = true),
        command(CommandCatalog.MERGE_VISIBLE, KeyEvent.KEYCODE_E, ctrl = true, shift = true),
        command(CommandCatalog.RESELECT, KeyEvent.KEYCODE_D, ctrl = true, shift = true),
        command(CommandCatalog.INVERT_SELECTION, KeyEvent.KEYCODE_I, ctrl = true, shift = true),
        command(CommandCatalog.INVERT_SELECTION, KeyEvent.KEYCODE_F7, shift = true),
        rulerBarKey,
    )

    /**
     * CSP's / for the Zoom tool and K for Move layer. Shortcut entries since version 5 of the
     * defaults; before, the canvas picked the two tools itself when nothing claimed the key.
     */
    val viewToolKeyDefaults: List<ShortcutBinding> = listOf(
        ShortcutBinding(ShortcutAction.ZOOM_VIEW_TOOL, ShortcutChord(KeyEvent.KEYCODE_SLASH)),
        command(CommandCatalog.MOVE_LAYER_TOOL, KeyEvent.KEYCODE_K),
    )

    /** CSP's U: Figure, then Frame border, then Ruler on each press. Until version 6 U only picked Figure. */
    val figureKey: ShortcutBinding = command(CommandCatalog.FIGURE_CYCLE_TOOL, KeyEvent.KEYCODE_U)

    /** CSP's B: Brush, then Airbrush, then Decoration on each press. Until version 6 B only picked the Brush group. */
    val brushKey: ShortcutBinding = command(CommandCatalog.BRUSH_CYCLE_TOOL, KeyEvent.KEYCODE_B)

    /** CSP's [ and ]: the smaller and the larger brush size. Until version 6 they were the other way round. */
    val sizeDownKey: ShortcutBinding = ShortcutBinding(ShortcutAction.BRUSH_SIZE_DECREASE, ShortcutChord(KeyEvent.KEYCODE_LEFT_BRACKET))
    val sizeUpKey: ShortcutBinding = ShortcutBinding(ShortcutAction.BRUSH_SIZE_INCREASE, ShortcutChord(KeyEvent.KEYCODE_RIGHT_BRACKET))

    /** CSP default keys that joined in version 6: D Select layer, 0 refer multiple, Ctrl+B layer colour. */
    val exactKeyDefaults: List<ShortcutBinding> = listOf(
        command(CommandCatalog.SELECT_LAYER_TOOL, KeyEvent.KEYCODE_D),
        command(CommandCatalog.REFER_MULTIPLE, KeyEvent.KEYCODE_0),
        command(CommandCatalog.LAYER_COLOR, KeyEvent.KEYCODE_B, ctrl = true),
    )

    /** CSP's Ctrl+Shift+O / P and K / L for brush and particle density, defaults since version 7. */
    val densityKeyDefaults: List<ShortcutBinding> = listOf(
        command(CommandCatalog.BRUSH_DENSITY_DOWN, KeyEvent.KEYCODE_O, ctrl = true, shift = true),
        command(CommandCatalog.BRUSH_DENSITY_UP, KeyEvent.KEYCODE_P, ctrl = true, shift = true),
        command(CommandCatalog.PARTICLE_DENSITY_DOWN, KeyEvent.KEYCODE_K, ctrl = true, shift = true),
        command(CommandCatalog.PARTICLE_DENSITY_UP, KeyEvent.KEYCODE_L, ctrl = true, shift = true),
    )

    /** CSP's Ctrl+4 for Toggle special ruler snapping, a default since version 8. */
    val rulerKeyDefaults: List<ShortcutBinding> = listOf(command(CommandCatalog.TOGGLE_SPECIAL_RULER_SNAP, KeyEvent.KEYCODE_4, ctrl = true))

    /** The defaults of version 10; every older list is derived from these. */
    internal val defaultsVersion10: List<ShortcutBinding> = listOf(
        ShortcutBinding(ShortcutAction.REDO, ShortcutChord(KeyEvent.KEYCODE_Z, ctrl = true, shift = true)),
        ShortcutBinding(ShortcutAction.UNDO, ShortcutChord(KeyEvent.KEYCODE_Z, ctrl = true)),
        ShortcutBinding(ShortcutAction.REDO, ShortcutChord(KeyEvent.KEYCODE_Y, ctrl = true)),
        ShortcutBinding(ShortcutAction.NEW_LAYER, ShortcutChord(KeyEvent.KEYCODE_N, ctrl = true, shift = true)),
        ShortcutBinding(ShortcutAction.MERGE_LAYER_DOWN, ShortcutChord(KeyEvent.KEYCODE_E, ctrl = true)),
        ShortcutBinding(ShortcutAction.ZOOM_OUT, ShortcutChord(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, ctrl = true)),
        ShortcutBinding(ShortcutAction.ZOOM_OUT, ShortcutChord(KeyEvent.KEYCODE_MINUS, ctrl = true)),
        ShortcutBinding(ShortcutAction.ZOOM_IN, ShortcutChord(KeyEvent.KEYCODE_NUMPAD_ADD, ctrl = true)),
        ShortcutBinding(ShortcutAction.ZOOM_IN, ShortcutChord(KeyEvent.KEYCODE_SEMICOLON, ctrl = true)),
        ShortcutBinding(ShortcutAction.FIT_PAGE, ShortcutChord(KeyEvent.KEYCODE_0, ctrl = true)),
        ShortcutBinding(ShortcutAction.ACTUAL_SIZE, ShortcutChord(KeyEvent.KEYCODE_0, ctrl = true, alt = true)),
        snapKeys[0],
        snapKeys[1],
        snapKeys[2],
        ShortcutBinding(ShortcutAction.SAVE_CHECKPOINT, ShortcutChord(KeyEvent.KEYCODE_S, ctrl = true)),
        ShortcutBinding(ShortcutAction.CUT_SELECTION, ShortcutChord(KeyEvent.KEYCODE_X, ctrl = true)),
        ShortcutBinding(ShortcutAction.CUT_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F2)),
        ShortcutBinding(ShortcutAction.COPY_SELECTION, ShortcutChord(KeyEvent.KEYCODE_C, ctrl = true)),
        ShortcutBinding(ShortcutAction.COPY_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F3)),
        ShortcutBinding(ShortcutAction.PASTE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_V, ctrl = true)),
        ShortcutBinding(ShortcutAction.PASTE_SELECTION_AT_VIEW, ShortcutChord(KeyEvent.KEYCODE_V, ctrl = true, shift = true)),
        ShortcutBinding(ShortcutAction.PASTE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_F4)),
        ShortcutBinding(ShortcutAction.SELECT_ALL, ShortcutChord(KeyEvent.KEYCODE_A, ctrl = true)),
        ShortcutBinding(ShortcutAction.DESELECT, ShortcutChord(KeyEvent.KEYCODE_D, ctrl = true)),
        ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_FORWARD_DEL)),
        ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_DEL)),
        ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_FORWARD_DEL, ctrl = true)),
        ShortcutBinding(ShortcutAction.DELETE_SELECTION, ShortcutChord(KeyEvent.KEYCODE_DEL, ctrl = true)),
        ShortcutBinding(ShortcutAction.OPACITY_DECREASE, ShortcutChord(KeyEvent.KEYCODE_LEFT_BRACKET, ctrl = true)),
        ShortcutBinding(ShortcutAction.OPACITY_INCREASE, ShortcutChord(KeyEvent.KEYCODE_RIGHT_BRACKET, ctrl = true)),
        ShortcutBinding(ShortcutAction.SELECT_LAYER_ABOVE, ShortcutChord(KeyEvent.KEYCODE_RIGHT_BRACKET, alt = true)),
        ShortcutBinding(ShortcutAction.SELECT_LAYER_BELOW, ShortcutChord(KeyEvent.KEYCODE_LEFT_BRACKET, alt = true)),
        // Alt+Left/Right step through page jumps like a PDF reader's previous/next view.
        ShortcutBinding(ShortcutAction.PAGE_BACK, ShortcutChord(KeyEvent.KEYCODE_DPAD_LEFT, alt = true)),
        ShortcutBinding(ShortcutAction.PAGE_FORWARD, ShortcutChord(KeyEvent.KEYCODE_DPAD_RIGHT, alt = true)),
        ShortcutBinding(ShortcutAction.PEN_OR_PENCIL_GROUP, ShortcutChord(KeyEvent.KEYCODE_P)),
        brushKey,
        ShortcutBinding(ShortcutAction.TOGGLE_ERASER, ShortcutChord(KeyEvent.KEYCODE_E)),
        ShortcutBinding(ShortcutAction.BLEND_TOOL, ShortcutChord(KeyEvent.KEYCODE_J)),
        ShortcutBinding(ShortcutAction.SELECT_TOOL, ShortcutChord(KeyEvent.KEYCODE_M)),
        objectToolKey,
        ShortcutBinding(ShortcutAction.HAND_TOOL, ShortcutChord(KeyEvent.KEYCODE_H)),
        ShortcutBinding(ShortcutAction.HAND_TOOL, ShortcutChord(KeyEvent.KEYCODE_SPACE), ShortcutTrigger.HOLD),
        ShortcutBinding(ShortcutAction.ROTATE_VIEW_TOOL, ShortcutChord(KeyEvent.KEYCODE_R)),
        ShortcutBinding(ShortcutAction.ROTATE_VIEW_TOOL, ShortcutChord(KeyEvent.KEYCODE_SPACE, shift = true), ShortcutTrigger.HOLD),
        ShortcutBinding(ShortcutAction.ZOOM_VIEW_TOOL, ShortcutChord(KeyEvent.KEYCODE_SPACE, ctrl = true), ShortcutTrigger.HOLD),
        // CSP's zoom out: the same tool, whose tap steps out while Alt is held.
        ShortcutBinding(ShortcutAction.ZOOM_VIEW_TOOL, ShortcutChord(KeyEvent.KEYCODE_SPACE, alt = true), ShortcutTrigger.HOLD),
        ShortcutBinding(ShortcutAction.ROTATE_VIEW_LEFT, ShortcutChord(KeyEvent.KEYCODE_MINUS)),
        ShortcutBinding(ShortcutAction.ROTATE_VIEW_RIGHT, ShortcutChord(KeyEvent.KEYCODE_6, shift = true)),
        ShortcutBinding(ShortcutAction.EYEDROPPER_TOOL, ShortcutChord(KeyEvent.KEYCODE_I)),
        figureKey,
        ShortcutBinding(ShortcutAction.TEXT_TOOL, ShortcutChord(KeyEvent.KEYCODE_T)),
        sizeDownKey,
        sizeUpKey,
        ShortcutBinding(ShortcutAction.PREVIOUS_BRUSH, ShortcutChord(KeyEvent.KEYCODE_COMMA)),
        ShortcutBinding(ShortcutAction.NEXT_BRUSH, ShortcutChord(KeyEvent.KEYCODE_PERIOD)),
        ShortcutBinding(ShortcutAction.FIT_PAGE, ShortcutChord(KeyEvent.KEYCODE_AT, ctrl = true)),
        ShortcutBinding(ShortcutAction.TOGGLE_PANELS, ShortcutChord(KeyEvent.KEYCODE_TAB)),
        ShortcutBinding(ShortcutAction.PREVIOUS_CEL, ShortcutChord(KeyEvent.KEYCODE_COMMA, alt = true)),
        ShortcutBinding(ShortcutAction.NEXT_CEL, ShortcutChord(KeyEvent.KEYCODE_PERIOD, alt = true)),
        ShortcutBinding(ShortcutAction.NEW_CEL, ShortcutChord(KeyEvent.KEYCODE_N, ctrl = true, alt = true)),
    ) + commandKeyDefaults + viewToolKeyDefaults + exactKeyDefaults + densityKeyDefaults + rulerKeyDefaults

    /**
     * Version 11, as CSP's own shortcut file: [ and ] step through the Brush Size presets, X switches
     * which of main and sub draws, , and . step through the sub tools; the density keys go (CSP has
     * none). Each version 10 key to its version 11 key, or to null when it goes.
     */
    internal val version11Keys: Map<ShortcutBinding, ShortcutBinding?> by lazy {
        mapOf(
            sizeDownKey to command(ExtraCommandCatalog.SIZE_PREVIOUS, KeyEvent.KEYCODE_LEFT_BRACKET),
            sizeUpKey to command(ExtraCommandCatalog.SIZE_NEXT, KeyEvent.KEYCODE_RIGHT_BRACKET),
            command(CommandCatalog.SWAP_COLORS, KeyEvent.KEYCODE_X) to command(ExtraCommandCatalog.CHANGE_CURRENT_COLOR, KeyEvent.KEYCODE_X),
            ShortcutBinding(ShortcutAction.PREVIOUS_BRUSH, ShortcutChord(KeyEvent.KEYCODE_COMMA)) to command(ExtraCommandCatalog.SUBTOOL_PREVIOUS, KeyEvent.KEYCODE_COMMA),
            ShortcutBinding(ShortcutAction.NEXT_BRUSH, ShortcutChord(KeyEvent.KEYCODE_PERIOD)) to command(ExtraCommandCatalog.SUBTOOL_NEXT, KeyEvent.KEYCODE_PERIOD),
        ) + densityKeyDefaults.associateWith { null }
    }

    val defaultBindings: List<ShortcutBinding> by lazy {
        defaultsVersion10.mapNotNull { if (it in version11Keys) version11Keys[it] else it }
    }

    fun resolve(chord: ShortcutChord, bindings: List<ShortcutBinding> = defaultBindings, deviceDescriptor: String? = null): ShortcutAction? =
        resolveBinding(chord, bindings, deviceDescriptor)?.action

    fun resolveBinding(chord: ShortcutChord, bindings: List<ShortcutBinding> = defaultBindings, deviceDescriptor: String? = null): ShortcutBinding? {
        val matching = bindings.filter { binding ->
            val configured = binding.chord
            val codeMatches = when (configured.matchMode) {
                ShortcutMatchMode.KEY_CODE -> configured.keyCode == chord.keyCode
                ShortcutMatchMode.SCAN_CODE -> configured.scanCode > 0 && configured.scanCode == chord.scanCode
            }
            codeMatches && configured.ctrl == chord.ctrl && configured.alt == chord.alt && configured.shift == chord.shift &&
                (binding.deviceDescriptor == null || binding.deviceDescriptor == deviceDescriptor)
        }
        return matching.firstOrNull { it.deviceDescriptor == deviceDescriptor && deviceDescriptor != null }
            ?: matching.firstOrNull { it.deviceDescriptor == null }
    }

    fun replace(
        bindings: List<ShortcutBinding>,
        action: ShortcutAction,
        chord: ShortcutChord,
        trigger: ShortcutTrigger = ShortcutTrigger.PRESS,
        deviceDescriptor: String? = null,
        deviceName: String? = null,
    ): List<ShortcutBinding> = bindings.filterNot { existing ->
        val sameScope = existing.deviceDescriptor == deviceDescriptor
        sameScope && (existing.action == action || sameInput(existing.chord, chord))
    } + ShortcutBinding(action, chord, trigger, deviceDescriptor, deviceName)

    fun restoreActionDefaults(bindings: List<ShortcutBinding>, action: ShortcutAction): List<ShortcutBinding> {
        val defaults = defaultBindings.filter { it.action == action }
        val withoutAction = bindings.filterNot { it.action == action }
        return withoutAction.filterNot { existing ->
            defaults.any { default -> existing.deviceDescriptor == default.deviceDescriptor && sameInput(existing.chord, default.chord) }
        } + defaults
    }

    internal fun sameInput(left: ShortcutChord, right: ShortcutChord): Boolean =
        left.ctrl == right.ctrl && left.alt == right.alt && left.shift == right.shift && when {
            left.matchMode == ShortcutMatchMode.SCAN_CODE || right.matchMode == ShortcutMatchMode.SCAN_CODE -> left.scanCode > 0 && left.scanCode == right.scanCode
            else -> left.keyCode == right.keyCode
        }

    fun display(chord: ShortcutChord): String = buildList {
        if (chord.ctrl) add("Ctrl")
        if (chord.alt) add("Alt")
        if (chord.shift) add("Shift")
        add(if (chord.matchMode == ShortcutMatchMode.SCAN_CODE) "Scan ${chord.scanCode}" else KeyEvent.keyCodeToString(chord.keyCode).removePrefix("KEYCODE_").replace('_', ' '))
    }.joinToString("+")

    fun isRepeatable(action: ShortcutAction): Boolean = action in setOf(
        ShortcutAction.BRUSH_SIZE_DECREASE,
        ShortcutAction.BRUSH_SIZE_INCREASE,
        ShortcutAction.OPACITY_DECREASE,
        ShortcutAction.OPACITY_INCREASE,
        ShortcutAction.ZOOM_OUT,
        ShortcutAction.ZOOM_IN,
    )
}
