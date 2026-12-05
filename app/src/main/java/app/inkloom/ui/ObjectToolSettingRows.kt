package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.inkloom.document.PageElement
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ObjectSelectionMode
import app.inkloom.settings.ObjectToolSettings
import app.inkloom.settings.SelectableObject
import app.inkloom.settings.TextAntiAlias
import app.inkloom.settings.TextColorSource
import app.inkloom.settings.TextToolSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

private fun ToolSettingsInput.objectTool(): ObjectToolSettings = CanvasPreferences.decode(settings.canvasPreferences).objectTool
private fun ToolSettingsInput.setObjectTool(next: ObjectToolSettings) =
    change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(objectTool = next).encode()) }

/**
 * CSP's Object tool Tool property: Operation of transparent part, Selectable object and Select
 * folders, then the selected text's own Text settings, which change that text alone.
 */
internal fun objectToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val o = input.objectTool()
    val language = input.language
    val rows = mutableListOf(
        switchSetting("object.switchLayer", language.text("Switch to a different layer", "切换到其他图层"), o.switchLayer) {
            input.setObjectTool(o.copy(switchLayer = it))
        },
        choiceSetting("object.selectionMode", language.text("Selection mode", "选择模式"),
            listOf(language.text("New selection", "新建选择"), language.text("Add to selection", "添加到选择"),
                language.text("Remove from selection", "从选择中删除"), language.text("Toggle selection", "切换选择")),
            o.selectionMode.ordinal) { input.setObjectTool(o.copy(selectionMode = ObjectSelectionMode.entries[it])) },
        switchSetting("object.areaDrag", language.text("Select area by dragging", "通过拖动选择区域"), o.areaDrag) {
            input.setObjectTool(o.copy(areaDrag = it))
        },
    )
    if (o.areaDrag) rows += choiceSetting("object.areaTarget", language.text("Target", "目标"),
        listOf(language.text("Object", "对象"), language.text("Layer", "图层"), language.text("Control point", "控制点")), o.areaDragTarget.ordinal) {
        input.setObjectTool(o.copy(areaDragTarget = app.inkloom.settings.ObjectAreaTarget.entries[it]))
    }
    rows += listOf(
        ToolSetting("object.selectable", language.text("Selectable object", "可选择的对象")) { modifier ->
            SelectableObjectChips(o.selectable, language, modifier) { input.setObjectTool(o.copy(selectable = it)) }
        },
        switchSetting("object.selectFolders", language.text("Select folders", "选择文件夹"), o.selectFolders) {
            input.setObjectTool(o.copy(selectFolders = it))
        },
        switchSetting("object.alwaysShowFrame", language.text("Always show frame", "始终显示框"), o.alwaysShowFrame) {
            input.setObjectTool(o.copy(alwaysShowFrame = it))
        },
        switchSetting("object.changeLineWidth", language.text("Change line width with scale", "缩放时改变线宽"), o.changeLineWidth) {
            input.setObjectTool(o.copy(changeLineWidth = it))
        },
    )
    input.selectedText?.let { selected -> rows += selectedTextRows(input, selected) }
    rows += objectKindRows(input)
    return rows
}

/** CSP's Select layer sub tool: which layers a tap skips. */
internal fun selectLayerSettings(input: ToolSettingsInput): List<ToolSetting> {
    val o = input.objectTool()
    val language = input.language
    return listOf(
        switchSetting("selectLayer.text", language.text("Don't select text layers", "不选择文字图层"), o.skipText) { input.setObjectTool(o.copy(skipText = it)) },
        switchSetting("selectLayer.draft", language.text("Don't select draft layers", "不选择草稿图层"), o.skipDraft) { input.setObjectTool(o.copy(skipDraft = it)) },
        switchSetting("selectLayer.locked", language.text("Don't select locked layers", "不选择锁定图层"), o.skipLocked) { input.setObjectTool(o.copy(skipLocked = it)) },
        switchSetting("selectLayer.fill", language.text("Don't select fill layers", "不选择填充图层"), o.skipFill) { input.setObjectTool(o.copy(skipFill = it)) },
    )
}

/** The Text tool's rows showing [selected]'s own settings; a change reaches [selected] only, never the Text tool. */
private fun selectedTextRows(input: ToolSettingsInput, selected: PageElement.Text): List<ToolSetting> {
    val shown = SelectedTextSettings.of(selected, input.settings.textTool)
    val view = ToolSettingsInput(input.settings.copy(textTool = shown), expression = input.expression, onSettings = { next ->
        next.textTool.changes(shown, selected, input.expression).takeIf { it != selected }?.let(input.onSelectedText)
    })
    return textToolSettings(view).filterNot { it.id in TOOL_ONLY_ROWS }
}

/** Text rows that belong to the tool, not to a text: how new text is added and placed. */
private val TOOL_ONLY_ROWS = setOf("text.drag", "text.applyTo", "text.objectSnap", "text.howToAdd")

/** A text's settings read back as the Text tool's, for showing them in the Object tool. */
internal object SelectedTextSettings {
    fun of(text: PageElement.Text, tool: TextToolSettings): TextToolSettings = TextToolSettings(
        font = text.fontFamily, size = text.textSize, bold = text.bold, italic = text.italic, underline = text.underline,
        alignment = text.alignment, vertical = text.vertical, edge = text.edgeWidth, lineSpacing = text.lineSpacing,
        letterSpacing = text.letterSpacing, horizontalRatio = text.horizontalRatio, verticalRatio = text.verticalRatio,
        background = text.backgroundArgb, tateChuYoko = text.tateChuYoko, howToAdd = tool.howToAdd, circle = text.circle,
        look = text.look, more = tool.more.copy(colorSource = TextColorSource.USER, userColor = text.colorArgb, edgeColor = text.edgeArgb,
            wrap = text.wrap, lineSpaceByLength = false, tsume = 0f, rotation = text.rotationDegrees, skew = text.skewDegrees,
            antiAlias = if (text.look.antiAlias) TextAntiAlias.ON else TextAntiAlias.OFF),
    ).normalized()
}

private fun selectableLabel(kind: SelectableObject, language: UiLanguage): String = when (kind) {
    SelectableObject.RASTER -> language.text("Raster", "栅格")
    SelectableObject.IMAGE_MATERIAL -> language.text("Image material", "图像素材")
    SelectableObject.TEXT -> language.text("Text", "文本")
    SelectableObject.CAMERA -> language.text("2D camera", "2D 摄像机")
    SelectableObject.VECTOR -> language.text("Vector", "矢量")
    SelectableObject.BALLOON -> language.text("Balloon", "对话框")
    SelectableObject.FRAME -> language.text("Frame border", "格框")
    SelectableObject.GRADIENT -> language.text("Gradient", "渐变")
    SelectableObject.FILL -> language.text("Fill", "填充")
    SelectableObject.RULER -> language.text("Ruler", "尺子")
    SelectableObject.EFFECT_LINES -> language.text("Focus lines/Speed lines", "集中线/流线")
}

@androidx.compose.runtime.Composable
private fun SelectableObjectChips(selected: Set<SelectableObject>, language: UiLanguage, modifier: Modifier, onChange: (Set<SelectableObject>) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Text(language.text("Selectable object", "可选择的对象"), style = MaterialTheme.typography.bodyMedium, color = Ink)
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectableObject.entries.forEach { kind ->
                val on = kind in selected
                val shape = RoundedCornerShape(8.dp)
                Text(selectableLabel(kind, language),
                    Modifier.clip(shape).background(if (on) SageContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .border(1.dp, OutlineSoft, shape)
                        .toggleable(on, role = Role.Checkbox) { onChange(if (it) selected + kind else selected - kind) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium, color = if (on) Ink else MutedInk)
            }
        }
    }
}
