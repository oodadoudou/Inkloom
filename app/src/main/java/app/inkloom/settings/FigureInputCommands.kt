package app.inkloom.settings

import app.inkloom.document.CorrectLineMode
import app.inkloom.model.EditorTool

/**
 * CSP's toolshapestartcenter, toolfixedshapeuseaspect and toolrotateshape: Start from center, Aspect
 * type and Adjust angle after fixed on and off for the tool in hand, whichever of the figure-drawing
 * tools it is.
 */
object FigureInputCommands {
    const val START_FROM_CENTER = "tool.shapeStartCenter"
    const val USE_ASPECT = "tool.fixedShapeUseAspect"
    const val ADJUST_ANGLE = "tool.rotateShape"

    val specs: List<CommandSpec> = listOf(
        CommandSpec(START_FROM_CENTER, ShortcutCategory.TOOLS, "Start from center", "从中心开始"),
        CommandSpec(USE_ASPECT, ShortcutCategory.TOOLS, "Aspect type", "纵横比"),
        CommandSpec(ADJUST_ANGLE, ShortcutCategory.TOOLS, "Adjust angle after fixed", "确定后调整角度"),
    )
    val ids: Set<String> = specs.mapTo(hashSetOf(), CommandSpec::id)

    /** Whether [id]'s setting is on for [tool]; false where the tool has no such setting. */
    fun isOn(id: String, settings: AppSettings, tool: EditorTool): Boolean {
        val o = read(settings, tool) ?: return false
        return when (id) {
            START_FROM_CENTER -> o.startFromCenter
            USE_ASPECT -> o.aspect != FigureAspect.FREE
            ADJUST_ANGLE -> o.adjustAngle
            else -> false
        }
    }

    /** [settings] with [id]'s setting turned over for [tool], or null when the tool has none. */
    fun toggled(id: String, settings: AppSettings, tool: EditorTool): AppSettings? {
        val o = read(settings, tool) ?: return null
        val next = when (id) {
            START_FROM_CENTER -> o.copy(startFromCenter = !o.startFromCenter)
            // Aspect type turns back on as the kind it had: Ratio or Size.
            USE_ASPECT -> if (o.aspect == FigureAspect.FREE) o.copy(aspect = o.aspectKind.takeIf { it != FigureAspect.FREE } ?: FigureAspect.RATIO) else o.copy(aspect = FigureAspect.FREE, aspectKind = o.aspect)
            ADJUST_ANGLE -> o.copy(adjustAngle = !o.adjustAngle)
            else -> return null
        }
        return write(settings, tool, next)
    }

    /** The figure input [tool] uses now: the Figure tool's own, or one of [FigureInputTool]'s. */
    private fun target(settings: AppSettings, tool: EditorTool): FigureInputTool? = when (tool) {
        EditorTool.SELECT -> FigureInputTool.SELECTION_MARQUEE.takeIf { settings.selectionShape == SelectionShape.RECTANGLE || settings.selectionShape == SelectionShape.ELLIPSE }
        EditorTool.FRAME -> if (settings.balloonTool.tool != null) FigureInputTool.BALLOON else FigureInputTool.FRAME
        EditorTool.RULER -> FigureInputTool.RULER
        EditorTool.CORRECT_LINE -> FigureInputTool.DUST.takeIf { settings.correctLineMode == CorrectLineMode.REMOVE_DUST || settings.correctLineMode == CorrectLineMode.SELECT_DUST }
        else -> null
    }

    private fun read(settings: AppSettings, tool: EditorTool): FigureOptions? =
        if (tool == EditorTool.SHAPE) settings.figureOptions
        else target(settings, tool)?.let { CanvasPreferences.decode(settings.canvasPreferences).figureInput(it) }

    private fun write(settings: AppSettings, tool: EditorTool, options: FigureOptions): AppSettings? =
        if (tool == EditorTool.SHAPE) settings.copy(figureOptions = options.normalized())
        else target(settings, tool)?.let { settings.copy(canvasPreferences = CanvasPreferences.decode(settings.canvasPreferences).withFigureInput(it, options).encode()) }
}
