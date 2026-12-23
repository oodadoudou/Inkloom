package app.inkloom.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** The selection tools as the toolbox shows them, a button each; [keys] are the sub tools behind it, the first its own default. */
internal enum class SelectionToolGroup(val keys: List<String>) {
    MARQUEE(listOf(SelectionShape.RECTANGLE.name, SelectionShape.ELLIPSE.name, SelectionShape.OBJECT.name)),
    LASSO(listOf(SelectionShape.FREEFORM.name, "MAGNETIC_LASSO", SelectionShape.POLYLINE.name, "MIXED_LASSO", SelectionShape.SHRINK.name)),
    WAND(AutoSelectSubtool.entries.map(AutoSelectSubtool::key) + SelectionShape.SMART_BORDER.name),
    PEN(listOf(SelectionShape.BRUSH.name, "ERASE_SELECTION"));

    val icon: ImageVector get() = when (this) {
        MARQUEE -> InkloomIcons.SelectArea
        LASSO -> InkloomIcons.Lasso
        WAND -> InkloomIcons.MagicWand
        PEN -> InkloomIcons.SelectionPen
    }

    fun label(language: UiLanguage): String = when (this) {
        MARQUEE -> language.text("Marquee", "选框")
        LASSO -> language.text("Lasso", "套索")
        WAND -> language.text("Magic wand", "魔棒")
        PEN -> language.text("Selection pen", "选区笔")
    }

    /** This group's sub tools among all of the selection tool's, in the group's order. */
    fun of(subtools: List<ToolSubtool>): List<ToolSubtool> = keys.mapNotNull { key -> subtools.firstOrNull { it.key == key } }

    companion object {
        fun of(shape: SelectionShape): SelectionToolGroup = when (shape) {
            SelectionShape.RECTANGLE, SelectionShape.ELLIPSE, SelectionShape.OBJECT -> MARQUEE
            SelectionShape.FREEFORM, SelectionShape.POLYLINE, SelectionShape.SHRINK -> LASSO
            SelectionShape.MAGIC_WAND, SelectionShape.SMART_BORDER -> WAND
            SelectionShape.BRUSH -> PEN
        }
    }
}

/** The sub tool each selection button was last on, so going back to it takes up where it was left. */
internal class SelectionToolMemory {
    private val last = mutableMapOf<SelectionToolGroup, String>()

    /** What picking [group] selects now, given all of the tool's [subtools]; null when its current one stays. */
    fun pick(group: SelectionToolGroup, current: SelectionToolGroup, subtools: List<ToolSubtool>): ToolSubtool? {
        subtools.firstOrNull(ToolSubtool::selected)?.let { last[current] = it.key }
        if (group == current) return null
        val own = group.of(subtools)
        return own.firstOrNull { it.key == last[group] } ?: own.firstOrNull()
    }
}

/** The selection buttons' state for the tool rail and the toolbox: which one is current, and what a tap does. */
internal class SelectionTools(val current: SelectionToolGroup, val pick: (SelectionToolGroup) -> Unit)

internal val LocalSelectionTools = staticCompositionLocalOf<SelectionTools?> { null }

/** The sub tools the settings panel shows as a grid: a selection button's own ones, or all of the tool's. */
internal fun panelSubtools(tool: EditorTool, settings: AppSettings, subtools: List<ToolSubtool>): List<ToolSubtool> =
    (if (tool == EditorTool.SELECT) SelectionToolGroup.of(settings.selectionShape).of(subtools) else subtools).takeIf { it.size > 1 }.orEmpty()
