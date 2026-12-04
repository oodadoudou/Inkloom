package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.width
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionFilter
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** Test tag of a selection mode button in Tool Settings, followed by the mode's name. */
internal const val SelectionModeTagPrefix = "selection-mode-"

/** The selection tools' settings (CSP's Selection, Lasso and Reference categories), for the current sub tool. */
internal fun selectionToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val shape = s.selectionShape
    val result = mutableListOf<ToolSetting>()
    if (shape != SelectionShape.OBJECT) result += selectionModeSetting(s.selectionMode, language, input.onSelectionMode)
    if (shape == SelectionShape.MAGIC_WAND || shape == SelectionShape.SMART_BORDER) result += percentSetting(Ids.SELECT_TOLERANCE,
        if (shape == SelectionShape.MAGIC_WAND) language.text("Tolerance", "容差") else language.text("Detail", "细节"), s.selectionThreshold, 0f..1f) {
        input.change { copy(selectionThreshold = it) }
    }
    if (shape == SelectionShape.BRUSH) result += pixelSetting(Ids.SELECT_PEN_SIZE, language.text("Size", "大小"), s.selectionBrushSize, 4f..300f) {
        input.change { copy(selectionBrushSize = it) }
    }
    if (shape == SelectionShape.FREEFORM) result += choiceSetting("select.lassoInput", language.text("Lasso", "套索"),
        listOf(language.text("Single stroke", "单笔"), language.text("Multiple input", "多次输入")), if (s.lassoMultipleInput) 1 else 0) {
        input.change { copy(lassoMultipleInput = it == 1) }
    }
    // CSP's Correction for the lasso and the selection pen.
    if (shape == SelectionShape.FREEFORM) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.LASSO, input)
    if (shape == SelectionShape.BRUSH) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.SELECTION_PEN, input, postCorrection = false)
    // CSP's Figure, Shape operation and Continuous curve for the marquee and the polyline.
    if (shape == SelectionShape.RECTANGLE || shape == SelectionShape.ELLIPSE) result += figureInputSettings(FigureInputTool.SELECTION_MARQUEE, input,
        setOfNotNull(FigureInputRow.CORNERS.takeIf { shape == SelectionShape.RECTANGLE }, FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT))
    if (shape == SelectionShape.POLYLINE) result += figureInputSettings(FigureInputTool.SELECTION_POLYLINE, input,
        setOf(FigureInputRow.CURVE, FigureInputRow.LINE_SNAP), listOf(PolylineCurve.STRAIGHT, PolylineCurve.SPLINE, PolylineCurve.QUADRATIC))
    if (shape == SelectionShape.MAGIC_WAND) result += switchSetting("select.contiguous", language.text("Contiguous", "连续"), s.selectionContiguous) {
        input.change { copy(selectionContiguous = it) }
    }
    if (shape == SelectionShape.MAGIC_WAND || shape == SelectionShape.SHRINK) result += choiceSetting(Ids.SELECT_GAP, language.text("Close gap", "闭合间隙"),
        listOf(language.text("Off", "关"), language.text("Small", "小"), language.text("Medium", "中"), language.text("Large", "大")),
        s.selectionCloseGapLevel.coerceIn(0, 3)) { input.change { copy(selectionCloseGapLevel = it) } }
    if (shape in setOf(SelectionShape.MAGIC_WAND, SelectionShape.SMART_BORDER, SelectionShape.SHRINK)) {
        val targets = ReferenceTarget.entries
        result += choiceSetting("select.reference", language.text("Refer to", "参照"), targets.map { referenceTargetLabel(it, language) },
            targets.indexOf(s.referenceTarget)) { input.change { copy(referenceTarget = targets[it]) } }
    }
    result += percentSetting("select.maskVisibility", language.text("Mask visibility", "蒙版可见度"), s.selectionMaskVisibility, 0f..1f) {
        input.change { copy(selectionMaskVisibility = it) }
    }
    val filters = SelectionFilter.entries
    result += choiceSetting("select.filter", language.text("Select from", "选择范围"), filters.map {
        when (it) {
            SelectionFilter.ALL -> language.text("All", "全部")
            SelectionFilter.ACTIVE_LAYER -> language.text("Current layer", "当前图层")
            SelectionFilter.CURRENT_BRUSH -> language.text("Current brush", "当前笔刷")
            SelectionFilter.CURRENT_COLOR -> language.text("Current color", "当前颜色")
        }
    }, filters.indexOf(s.selectionFilter)) { input.change { copy(selectionFilter = filters[it]) } }
    // Pixel art always moves selections by whole pixels.
    if (input.pixelSizes) return result
    val methods = SelectionInterpolation.entries
    result += choiceSetting("select.interpolation", language.text("Interpolation", "插值"), methods.map {
        when (it) {
            SelectionInterpolation.NEAREST -> language.text("Nearest neighbor", "最近邻")
            SelectionInterpolation.BILINEAR -> language.text("Bilinear", "双线性")
            SelectionInterpolation.BICUBIC -> language.text("Bicubic", "双三次")
        }
    }, methods.indexOf(s.selectionInterpolation)) { input.change { copy(selectionInterpolation = methods[it]) } }
    return result
}

internal fun referenceTargetLabel(target: ReferenceTarget, language: UiLanguage): String = when (target) {
    ReferenceTarget.ALL_VISIBLE -> language.text("All layers", "全部图层")
    ReferenceTarget.ACTIVE_LAYER -> language.text("Current layer", "当前图层")
    ReferenceTarget.REFERENCE_LAYERS -> language.text("Reference layers", "参考图层")
    ReferenceTarget.SELECTED_LAYERS -> language.text("Selected layers", "选中的图层")
    ReferenceTarget.FOLDER_LAYERS -> language.text("Layers in folder", "文件夹内的图层")
}

internal fun selectionModeLabel(mode: SelectionMode, language: UiLanguage): String = when (mode) {
    SelectionMode.REPLACE -> language.text("New selection", "新建选区")
    SelectionMode.ADD -> language.text("Add to selection", "添加到选区")
    SelectionMode.SUBTRACT -> language.text("Subtract from selection", "从选区减去")
    SelectionMode.INTERSECT -> language.text("Intersect with selection", "与选区交叉")
}

/** New / add / subtract / intersect as one row of four pictures, as CSP's Selection mode. */
private fun selectionModeSetting(mode: SelectionMode, language: UiLanguage, onMode: (SelectionMode) -> Unit): ToolSetting =
    ToolSetting(Ids.SELECT_MODE, language.text("Selection mode", "选区模式"),
        compact = { SelectionModeButtons(mode, language, onMode, Modifier.width(ContextBarValueWidth), 36.dp) }) { modifier ->
        SelectionModeButtons(mode, language, onMode, modifier.fillMaxWidth(), 32.dp)
    }

@Composable
private fun SelectionModeButtons(mode: SelectionMode, language: UiLanguage, onMode: (SelectionMode) -> Unit, modifier: Modifier, height: Dp) {
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.height(height).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SelectionMode.entries.forEach { option ->
            val selected = option == mode
            val name = selectionModeLabel(option, language)
            Box(Modifier.weight(1f).height(height).clip(shape).background(if (selected) SageContainer else Field)
                .border(1.dp, if (selected) Ink.copy(alpha = .35f) else OutlineSoft, shape)
                .selectable(selected = selected, role = Role.RadioButton) { onMode(option) }
                .semantics { contentDescription = name }.testTag(SelectionModeTagPrefix + option.name),
                contentAlignment = Alignment.Center) {
                SelectionModeGlyph(option, if (selected) Ink else MutedInk)
            }
        }
    }
}
