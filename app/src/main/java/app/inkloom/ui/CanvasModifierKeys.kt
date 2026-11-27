package app.inkloom.ui

import app.inkloom.model.EditorTool

/** Where the last pen stroke on [layerId] ended, in page fractions. */
internal data class PaintEnd(val layerId: String, val x: Float, val y: Float)

/**
 * CSP's default modifier keys on drawing tools: Alt held turns a contact into the eyedropper
 * (Ctrl+Alt stays the brush-size drag), and Shift with the pen draws a straight line from where
 * the previous stroke on the same layer ended.
 */
internal object CanvasModifierKeys {
    val EYEDROPPER_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER, EditorTool.FILL, EditorTool.GRADIENT, EditorTool.SMUDGE)

    fun toolFor(tool: EditorTool, ctrl: Boolean, alt: Boolean): EditorTool =
        if (alt && !ctrl && tool in EYEDROPPER_TOOLS) EditorTool.EYEDROPPER else tool

    /** The start of a Shift line for a pen contact on [layerId], or null to draw freehand. */
    fun straightLineStart(tool: EditorTool, shift: Boolean, ctrl: Boolean, alt: Boolean, last: PaintEnd?, layerId: String): PaintEnd? =
        last?.takeIf { shift && !ctrl && !alt && tool == EditorTool.PEN && it.layerId == layerId }
}
