package app.inkloom.ui

import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape

/** CSP keeps Refer to per tool: the selection tool's referring sub tools keep theirs apart from the Fill tool's. */
internal object ToolReference {
    private val SELECTION_SHAPES = setOf(SelectionShape.MAGIC_WAND, SelectionShape.SMART_BORDER, SelectionShape.SHRINK)

    /** Whether [tool] with [settings]' selection shape refers to layers with Auto select's own Refer to. */
    fun selecting(settings: AppSettings, tool: EditorTool): Boolean = tool == EditorTool.SELECT && settings.selectionShape in SELECTION_SHAPES

    /** The Refer to [tool] uses. */
    fun of(settings: AppSettings, tool: EditorTool): ReferenceTarget =
        if (selecting(settings, tool)) settings.autoSelectReferenceTarget else settings.referenceTarget

    /** [settings] with [tool]'s Refer to set to [target]. */
    fun with(settings: AppSettings, tool: EditorTool, target: ReferenceTarget): AppSettings =
        if (selecting(settings, tool)) settings.copy(autoSelectReferenceTarget = target) else settings.copy(referenceTarget = target)
}
