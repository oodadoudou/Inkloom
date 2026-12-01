package app.inkloom.settings

import app.inkloom.document.FillSubTool
import app.inkloom.model.EditorTool

/**
 * Which tools follow rulers, special rulers, the perspective ruler and the symmetrical ruler: CSP's
 * per tool "Enable snapping" (Correction), and Fill's and Auto select's "Snap to symmetry ruler".
 * [cspDefault] is CSP's: drawing tools and figures snap, the eraser does not (CSP's FAQ), and the
 * Fill / Auto select symmetry option starts off (the manual says to turn it on).
 */
enum class RulerSnapTool(val cspDefault: Boolean) {
    /** Pen, pencil, brush, airbrush, decoration and marker. */
    BRUSH(true),
    ERASER(false),
    BLEND(true),
    /** Liquify, as CSP's Enable snapping on its Tool property. */
    LIQUIFY(true),
    /** Direct draw figures and lines, and the figure tool's lasso fill. */
    FIGURE(true),
    /** The selection pen. */
    SELECTION(true),
    /** The paint bucket and the fill tool's lasso: a fill on each division of a symmetrical ruler. */
    FILL_SYMMETRY(false),
    /** The magic wand: a selection on each division of a symmetrical ruler. */
    AUTO_SELECT_SYMMETRY(false),
}

object ToolRulerSnapping {
    /** Stored as `NAME=1` / `NAME=0` pairs for the tools the user changed; the rest keep CSP's default. */
    fun decode(raw: String?): Map<RulerSnapTool, Boolean> = raw.orEmpty().split(',').mapNotNull { pair ->
        val name = pair.substringBefore('=').trim()
        val tool = RulerSnapTool.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
        tool to (pair.substringAfter('=', "").trim() == "1")
    }.toMap()

    fun encode(values: Map<RulerSnapTool, Boolean>): String =
        RulerSnapTool.entries.filter { it in values }.joinToString(",") { "${it.name}=${if (values.getValue(it)) 1 else 0}" }

    fun enabled(raw: String?, tool: RulerSnapTool): Boolean = decode(raw)[tool] ?: tool.cspDefault

    fun with(raw: String?, tool: RulerSnapTool, on: Boolean): String = encode(decode(raw) + (tool to on))

    /** The switch that governs [tool] with its current sub tool, or null for a tool that never snaps. */
    fun target(tool: EditorTool, selectionShape: SelectionShape, fillSubTool: FillSubTool): RulerSnapTool? = when (tool) {
        EditorTool.PEN, EditorTool.HIGHLIGHTER -> RulerSnapTool.BRUSH
        EditorTool.ERASER -> RulerSnapTool.ERASER
        EditorTool.SMUDGE -> RulerSnapTool.BLEND
        EditorTool.LIQUIFY -> RulerSnapTool.LIQUIFY
        EditorTool.SHAPE -> RulerSnapTool.FIGURE
        EditorTool.FILL -> if (fillSubTool == FillSubTool.BUCKET || fillSubTool == FillSubTool.LASSO_FILL) RulerSnapTool.FILL_SYMMETRY else null
        EditorTool.SELECT -> when (selectionShape) {
            SelectionShape.MAGIC_WAND -> RulerSnapTool.AUTO_SELECT_SYMMETRY
            SelectionShape.BRUSH -> RulerSnapTool.SELECTION
            else -> null
        }
        else -> null
    }
}
