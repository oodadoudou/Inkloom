package app.inkloom.ui

import app.inkloom.settings.ViewToolKind

/**
 * CSP's Move layer tool: a contact moves the editing layer (the selected layers, or the selected part
 * with its selection) through the same move as Ctrl on the drawing tools, so the two never differ.
 */
internal object MoveLayerDrag {
    /** The action a contact takes: Move layer turns a contact no modifier claimed into a layer move. */
    fun contactAction(modifierAction: ModifierAction, viewTool: ViewToolKind?): ModifierAction =
        if (viewTool == ViewToolKind.MOVE_LAYER && modifierAction == ModifierAction.NONE) ModifierAction.MOVE_LAYER else modifierAction
}
