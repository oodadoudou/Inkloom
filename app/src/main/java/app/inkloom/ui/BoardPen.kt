package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.color.BoardBrush
import app.inkloom.model.EditorTool

/** The editor's pen as a colour board sees it: the same tools, buttons, modifier keys, pressure and brush as on the canvas. */
internal interface BoardPen {
    /** The tool [event]'s contact uses, with the pen's eraser end, its side buttons and held keys counted in. */
    fun tool(event: MotionEvent): EditorTool
    /** The current brush, an eraser when [erase] is set; null when the editor has none of that kind. */
    fun brush(erase: Boolean): BoardBrush?
    fun pressure(raw: Float): Float
    /**
     * Follows the pen's side buttons while it is over a board; undo and redo buttons act on the board.
     * True while such a button is held, when a contact must not paint.
     */
    fun buttons(buttonState: Int, onUndo: () -> Unit, onRedo: () -> Unit): Boolean
}
