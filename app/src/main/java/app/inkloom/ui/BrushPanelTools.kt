package app.inkloom.ui

import app.inkloom.model.BrushToolRole
import app.inkloom.model.EditorTool

/** Which tools beside the Pen and Eraser show their brush's own Tool property, as CSP's Blend and Liquify do. */
internal object BrushPanelTools {
    fun ownsPanel(tool: EditorTool, role: BrushToolRole): Boolean =
        (tool == EditorTool.SMUDGE && role == BrushToolRole.SMUDGE) || (tool == EditorTool.LIQUIFY && role == BrushToolRole.LIQUIFY)
}
