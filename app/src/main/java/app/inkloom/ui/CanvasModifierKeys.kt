package app.inkloom.ui

import app.inkloom.model.EditorTool
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where the last brush stroke on [layerId] ended, in page fractions. */
internal data class PaintEnd(val layerId: String, val x: Float, val y: Float)

internal object CanvasModifierKeys {
    /** Tools whose Shift line the canvas can paint: the pen family and the eraser. */
    val STRAIGHT_LINE_TOOLS = setOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER)

    /** The start of a Shift line for a contact on [layerId], or null to draw freehand. */
    fun straightLineStart(tool: EditorTool, action: ModifierAction, last: PaintEnd?, layerId: String): PaintEnd? =
        last?.takeIf { action == ModifierAction.STRAIGHT_LINE && tool in STRAIGHT_LINE_TOOLS && it.layerId == layerId }
}

/**
 * A Ctrl drag that moves the layer being edited. Nothing moves until the contact leaves [slop], so
 * a tap changes nothing; from then on the layer follows in whole pixels. Shift held during the
 * drag keeps the movement on one axis, as CSP's Move layer tool does.
 */
internal class LayerMoveDrag(private val startX: Float, private val startY: Float, private val slop: Float) {
    var moving = false
        private set
    /** The layer could not be moved; the rest of the contact does nothing. */
    var rejected = false

    /** The move in layer pixels for a contact now at ([x], [y]), with [pixelsPerUnit] layer pixels per input unit. */
    fun offset(x: Float, y: Float, pixelsPerUnit: Float, fixDirection: Boolean): Pair<Int, Int> {
        var dx = x - startX
        var dy = y - startY
        if (!moving && hypot(dx, dy) <= slop) return 0 to 0
        moving = true
        if (fixDirection) { if (abs(dx) >= abs(dy)) dy = 0f else dx = 0f }
        return (dx * pixelsPerUnit).roundToInt() to (dy * pixelsPerUnit).roundToInt()
    }
}
