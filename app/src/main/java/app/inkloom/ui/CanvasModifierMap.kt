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
    /** Paint unfilled area: the fill tool's pen. */
    FILL_PEN,
    /** Rectangle, ellipse, lasso, polyline and shrink. */
    SELECTION_AREA,
    /** Selection pen: a selection tool with a brush size. */
    SELECTION_PEN,
    AUTO_SELECT,
    /** The Move layer tool (K). */
    MOVE_LAYER,
    /** The Object sub tool: picks vector lines. */
    OBJECT,
    /** The Text tool: Alt picks a colour while placing text. */
    TEXT,
    /** Tools with no row of their own (eyedropper, laser): the common settings apply. */
    OTHER,
}

/** What a canvas contact does while modifiers are held. */
internal enum class ModifierAction {
    NONE,
    EYEDROPPER,
    /**
     * CSP's Object tool for one contact: the topmost layer with content under the pen becomes the
     * editing layer; a tap on a vector line selects the line, a drag moves the layer.
     */
    OBJECT,
    /** Move layer: a drag moves the editing layer, or its selected part with the selection. */
    MOVE_LAYER,
    /** Move layer keeping the original: a drag moves a copy. */
    MOVE_LAYER_COPY,
    /** A tap selects the topmost layer with content under it; a drag selects every layer with content in the dragged area. */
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
    /** Control point with Alt: deletes the point touched. */
    DELETE_CONTROL_POINT,
    /** Control point with Shift: adds a point where the line is touched. */
    ADD_CONTROL_POINT,
    /** Control point with Shift and Alt: turns the touched point into a corner, or back. */
    SWITCH_CORNER,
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
        CTRL to ModifierAction.OBJECT,
        CTRL + ALT to ModifierAction.BRUSH_SIZE,
        SHIFT to ModifierAction.STRAIGHT_LINE,
    )

    private val fill = mapOf(
        CTRL to ModifierAction.OBJECT,
        ALT to ModifierAction.EYEDROPPER,
        SHIFT to ModifierAction.TOGGLE_MULTIPLE_REFERRING,
    )

    /** Ctrl on the selection tools is CSP's "Interlock selection and image": the selected part moves with its selection. */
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
            CTRL to ModifierAction.OBJECT,
            ALT to ModifierAction.FLIP_LIQUIFY,
            CTRL + ALT to ModifierAction.BRUSH_SIZE,
            SHIFT to ModifierAction.STRAIGHT_LINE,
        ),
        ToolFamily.FILL to fill,
        ToolFamily.FILL_PEN to fill + (CTRL + ALT to ModifierAction.BRUSH_SIZE),
        ToolFamily.GRADIENT to mapOf(CTRL to ModifierAction.OBJECT, ALT to ModifierAction.EYEDROPPER),
        ToolFamily.FIGURE to mapOf(
            ALT to ModifierAction.EYEDROPPER,
            CTRL to ModifierAction.OBJECT,
            CTRL + ALT to ModifierAction.BRUSH_SIZE,
            SHIFT to ModifierAction.CONSTRAIN_FIGURE,
        ),
        ToolFamily.FRAME to mapOf(ALT to ModifierAction.EYEDROPPER, CTRL to ModifierAction.OBJECT, CTRL + ALT to ModifierAction.BRUSH_SIZE),
        ToolFamily.TEXT to mapOf(ALT to ModifierAction.EYEDROPPER),
        ToolFamily.RULER to mapOf(CTRL to ModifierAction.OBJECT),
        ToolFamily.CORRECT_LINE to mapOf(CTRL to ModifierAction.OBJECT, CTRL + ALT to ModifierAction.BRUSH_SIZE,
            ALT to ModifierAction.DELETE_CONTROL_POINT, SHIFT to ModifierAction.ADD_CONTROL_POINT, SHIFT + ALT to ModifierAction.SWITCH_CORNER),
        ToolFamily.SELECTION_AREA to selection,
        ToolFamily.SELECTION_PEN to selection + (CTRL + ALT to ModifierAction.BRUSH_SIZE),
        ToolFamily.AUTO_SELECT to selection,
        // Shift keeps the move on one axis while dragging; it is read during the drag, not here.
        ToolFamily.MOVE_LAYER to mapOf(ALT to ModifierAction.MOVE_LAYER_COPY),
        ToolFamily.OBJECT to mapOf(SHIFT to ModifierAction.ADD_TO_PICK, ALT to ModifierAction.EYEDROPPER),
        ToolFamily.OTHER to emptyMap(),
    )

    /** The user's Modifier Key Settings; their own actions come before the defaults here. */
    var custom: ModifierKeySettings = ModifierKeySettings()

    fun action(family: ToolFamily, modifiers: CanvasModifiers): ModifierAction = custom.action(family, modifiers)

    /** [fillPen]: the fill tool is on Paint unfilled area. [moveLayerTool]: the Move layer tool is picked, whatever the drawing tool under it. */
    fun family(tool: EditorTool, selectionShape: SelectionShape, fillPen: Boolean = false, moveLayerTool: Boolean = false): ToolFamily = when {
        moveLayerTool -> ToolFamily.MOVE_LAYER
        tool == EditorTool.FILL && fillPen -> ToolFamily.FILL_PEN
        tool == EditorTool.SELECT && selectionShape == SelectionShape.BRUSH -> ToolFamily.SELECTION_PEN
        else -> family(tool, selectionShape)
    }

    private fun family(tool: EditorTool, selectionShape: SelectionShape): ToolFamily = when (tool) {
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
        EditorTool.TEXT -> ToolFamily.TEXT
        EditorTool.EYEDROPPER, EditorTool.LASER, EditorTool.NOTE, EditorTool.LINK, EditorTool.IMAGE -> ToolFamily.OTHER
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

    /**
     * The reference with "multiple referring" switched: off refers to the editing layer alone; on
     * again comes back as [remembered], the kind it had when switched off (All layers at first).
     */
    fun toggledReference(target: ReferenceTarget, remembered: ReferenceTarget = ReferenceTarget.ALL_VISIBLE): ReferenceTarget =
        if (target == ReferenceTarget.ACTIVE_LAYER) remembered.takeIf { it != ReferenceTarget.ACTIVE_LAYER } ?: ReferenceTarget.ALL_VISIBLE
        else ReferenceTarget.ACTIVE_LAYER

    /** [settings] after the Refer multiple command on [tool]'s Refer to: switched, remembering the kind it had when switched off. */
    fun toggledReference(settings: app.inkloom.settings.AppSettings, tool: app.inkloom.model.EditorTool = app.inkloom.model.EditorTool.FILL): app.inkloom.settings.AppSettings {
        val current = ToolReference.of(settings, tool)
        return ToolReference.with(settings, tool, toggledReference(current, settings.referenceMultipleTarget))
            .copy(referenceMultipleTarget = current.takeIf { it != ReferenceTarget.ACTIVE_LAYER } ?: settings.referenceMultipleTarget)
    }
}
