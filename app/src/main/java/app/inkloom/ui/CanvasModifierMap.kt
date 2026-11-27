package app.inkloom.ui

import app.inkloom.document.LiquifyMode
import app.inkloom.model.EditorTool
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape

/** Tools that share one block of CSP's Modifier Key Settings. */
internal enum class ToolFamily {
    /** Pen, pencil, brush, airbrush, decoration and eraser. */
    BRUSH,
    BLEND,
    LIQUIFY,
    FILL,
    GRADIENT,
    FIGURE,
    FRAME,
    RULER,
    CORRECT_LINE,
    /** Rectangle, ellipse, lasso, polyline, shrink and selection pen. */
    SELECTION_AREA,
    AUTO_SELECT,
    /** The Object sub tool: picks vector lines. */
    OBJECT,
    /** Tools with no row of their own (eyedropper, laser): the common settings apply. */
    OTHER,
}

/** What a canvas contact does while modifiers are held. */
internal enum class ModifierAction {
    NONE,
    EYEDROPPER,
    /** CSP's Object on Ctrl: a drag moves the layer being edited, or its selected part. */
    MOVE_LAYER,
    /** A tap selects the topmost layer with content under it. */
    SELECT_LAYER,
    BRUSH_SIZE,
    /** A straight brush line from where the last stroke ended. */
    STRAIGHT_LINE,
    ADD_TO_SELECTION,
    REMOVE_FROM_SELECTION,
    INTERSECT_SELECTION,
    /** Add a line to the Object tool's picked lines. */
    ADD_TO_PICK,
    /** Fill refers to the other of "editing layer" and "multiple layers" for one contact. */
    TOGGLE_MULTIPLE_REFERRING,
    /** Liquify works the opposite way for one contact. */
    FLIP_LIQUIFY,
    /** A figure is a square or circle, or a line at 45° steps. */
    CONSTRAIN_FIGURE,
    HAND,
    ROTATE_VIEW,
    ZOOM_IN,
    ZOOM_OUT,
}

/**
 * CSP's default Modifier Key Settings as one table: tool family x held modifiers -> action. The
 * canvas, the on-canvas key and the default shortcuts all read it; nothing else decides what a
 * modifier does.
 */
internal object CanvasModifierMap {
    private val SHIFT = CanvasModifiers(shift = true)
    private val CTRL = CanvasModifiers(ctrl = true)
    private val ALT = CanvasModifiers(alt = true)
    private val SPACE = CanvasModifiers(space = true)

    /** General settings: in force for every tool unless its own block says otherwise. */
    val common: Map<CanvasModifiers, ModifierAction> = mapOf(
        SPACE to ModifierAction.HAND,
        SHIFT + SPACE to ModifierAction.ROTATE_VIEW,
        CTRL + SPACE to ModifierAction.ZOOM_IN,
        ALT + SPACE to ModifierAction.ZOOM_OUT,
        CTRL + SHIFT to ModifierAction.SELECT_LAYER,
    )

    private val brush = mapOf(
        ALT to ModifierAction.EYEDROPPER,
        CTRL to ModifierAction.MOVE_LAYER,
        CTRL + ALT to ModifierAction.BRUSH_SIZE,
        SHIFT to ModifierAction.STRAIGHT_LINE,
    )

    private val selection = mapOf(
        CTRL to ModifierAction.MOVE_LAYER,
        ALT to ModifierAction.REMOVE_FROM_SELECTION,
        SHIFT to ModifierAction.ADD_TO_SELECTION,
        SHIFT + ALT to ModifierAction.INTERSECT_SELECTION,
    )

    /** Tool-specific settings. */
    val tools: Map<ToolFamily, Map<CanvasModifiers, ModifierAction>> = mapOf(
        ToolFamily.BRUSH to brush,
        ToolFamily.BLEND to brush,
        ToolFamily.LIQUIFY to mapOf(
            CTRL to ModifierAction.MOVE_LAYER,
            ALT to ModifierAction.FLIP_LIQUIFY,
            CTRL + ALT to ModifierAction.BRUSH_SIZE,
        ),
        ToolFamily.FILL to mapOf(
            CTRL to ModifierAction.MOVE_LAYER,
            ALT to ModifierAction.EYEDROPPER,
            SHIFT to ModifierAction.TOGGLE_MULTIPLE_REFERRING,
        ),
        ToolFamily.GRADIENT to mapOf(CTRL to ModifierAction.MOVE_LAYER, ALT to ModifierAction.EYEDROPPER),
        ToolFamily.FIGURE to mapOf(
            ALT to ModifierAction.EYEDROPPER,
            CTRL to ModifierAction.MOVE_LAYER,
            CTRL + ALT to ModifierAction.BRUSH_SIZE,
            SHIFT to ModifierAction.CONSTRAIN_FIGURE,
        ),
        ToolFamily.FRAME to mapOf(CTRL to ModifierAction.MOVE_LAYER),
        ToolFamily.RULER to mapOf(CTRL to ModifierAction.MOVE_LAYER),
        ToolFamily.CORRECT_LINE to mapOf(CTRL to ModifierAction.MOVE_LAYER),
        ToolFamily.SELECTION_AREA to selection,
        ToolFamily.AUTO_SELECT to selection,
        ToolFamily.OBJECT to mapOf(SHIFT to ModifierAction.ADD_TO_PICK, ALT to ModifierAction.EYEDROPPER),
        ToolFamily.OTHER to emptyMap(),
    )

    fun action(family: ToolFamily, modifiers: CanvasModifiers): ModifierAction =
        tools[family]?.get(modifiers) ?: common[modifiers] ?: ModifierAction.NONE

    fun family(tool: EditorTool, selectionShape: SelectionShape): ToolFamily = when (tool) {
        EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER -> ToolFamily.BRUSH
        EditorTool.SMUDGE -> ToolFamily.BLEND
        EditorTool.LIQUIFY -> ToolFamily.LIQUIFY
        EditorTool.FILL -> ToolFamily.FILL
        EditorTool.GRADIENT -> ToolFamily.GRADIENT
        EditorTool.SHAPE -> ToolFamily.FIGURE
        EditorTool.FRAME -> ToolFamily.FRAME
        EditorTool.RULER -> ToolFamily.RULER
        EditorTool.CORRECT_LINE -> ToolFamily.CORRECT_LINE
        EditorTool.SELECT -> when (selectionShape) {
            SelectionShape.OBJECT -> ToolFamily.OBJECT
            SelectionShape.MAGIC_WAND, SelectionShape.SMART_BORDER -> ToolFamily.AUTO_SELECT
            else -> ToolFamily.SELECTION_AREA
        }
        EditorTool.EYEDROPPER, EditorTool.LASER, EditorTool.TEXT, EditorTool.NOTE, EditorTool.LINK, EditorTool.IMAGE -> ToolFamily.OTHER
    }

    /** The tool a contact uses in place of [tool]: only the eyedropper replaces a whole tool. */
    fun toolFor(tool: EditorTool, action: ModifierAction): EditorTool =
        if (action == ModifierAction.EYEDROPPER) EditorTool.EYEDROPPER else tool

    /** The selection mode a contact uses in place of the chosen one, or null to keep it. */
    fun selectionMode(action: ModifierAction): SelectionMode? = when (action) {
        ModifierAction.ADD_TO_SELECTION -> SelectionMode.ADD
        ModifierAction.REMOVE_FROM_SELECTION -> SelectionMode.SUBTRACT
        ModifierAction.INTERSECT_SELECTION -> SelectionMode.INTERSECT
        else -> null
    }

    /** Liquify's opposite mode; modes with no opposite stay. */
    fun flipped(mode: LiquifyMode): LiquifyMode = when (mode) {
        LiquifyMode.PUSH_LEFT -> LiquifyMode.PUSH_RIGHT
        LiquifyMode.PUSH_RIGHT -> LiquifyMode.PUSH_LEFT
        LiquifyMode.TWIRL_CLOCKWISE -> LiquifyMode.TWIRL_COUNTERCLOCKWISE
        LiquifyMode.TWIRL_COUNTERCLOCKWISE -> LiquifyMode.TWIRL_CLOCKWISE
        LiquifyMode.PINCH -> LiquifyMode.EXPAND
        LiquifyMode.EXPAND -> LiquifyMode.PINCH
        else -> mode
    }

    /** Fill's reference with "multiple referring" switched: the editing layer alone, or every layer. */
    fun toggledReference(target: ReferenceTarget): ReferenceTarget =
        if (target == ReferenceTarget.ACTIVE_LAYER) ReferenceTarget.ALL_VISIBLE else ReferenceTarget.ACTIVE_LAYER
}
