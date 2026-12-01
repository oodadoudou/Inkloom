package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** The Modifier Key Settings dialog while open. */
internal object ModifierKeySettingsState {
    var open by mutableStateOf(false)
}

/**
 * CSP's Modifier Key Settings: what each held key does, in the common settings or for one tool
 * (a tool's own setting wins), the mouse wheel by held key, and the pen's tail switch.
 */
@Composable
internal fun ModifierKeySettingsDialog(initial: ModifierKeySettings, language: UiLanguage, onDismiss: () -> Unit, onSave: (ModifierKeySettings) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var state by remember { mutableStateOf(initial) }
    // Index 0 is the common settings; the rest are the tool families.
    val scopes = listOf<ToolFamily?>(null) + ToolFamily.entries.filter { it != ToolFamily.OTHER }
    var scope by remember { mutableStateOf(0) }
    val actions = ModifierAction.entries
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Modifier key settings", "修饰键设置")) }, text = {
        Column(Modifier.dialogContentWidth(340.dp, 440.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Settings for", "设置对象"), scopes.map { family -> family?.let { toolFamilyLabel(it, language) } ?: tr("Common settings", "通用设置") },
                scope, { scope = it })
            val family = scopes[scope]
            ModifierKeySettings.combinations.forEach { keys ->
                val current = if (family == null) state.common[keys] ?: CanvasModifierMap.common[keys] ?: ModifierAction.NONE
                    else state.action(family, keys)
                PropertyChoice(keysLabel(keys, language), actions.map { modifierActionLabel(it, language) }, actions.indexOf(current), { index ->
                    val chosen = actions[index]
                    state = if (family == null) state.copy(common = state.common + (keys to chosen))
                    else state.copy(tools = state.tools + (family to (state.tools[family].orEmpty() + (keys to chosen))))
                })
            }
            StudioSection(tr("Wheel", "滚轮"))
            val wheelActions = WheelAction.entries
            ModifierKeySettings.wheelCombinations.forEach { keys ->
                PropertyChoice(if (keys == CanvasModifiers()) tr("Wheel", "滚轮") else "${keysLabel(keys, language)} + ${tr("Wheel", "滚轮")}",
                    wheelActions.map { wheelActionLabel(it, language) }, wheelActions.indexOf(state.wheel(keys)),
                    { state = state.copy(wheel = state.wheel + (keys to wheelActions[it])) })
            }
            StudioSection(tr("Tail switch", "笔尾开关"))
            PropertyChoice(tr("Tail switch", "笔尾开关"), listOf(tr("Eraser", "橡皮擦"), tr("Eyedropper", "吸管"), tr("Current tool", "当前工具")),
                state.tail.ordinal, { state = state.copy(tail = TailSwitchAction.entries[it]) })
        }
    }, confirmButton = { TextButton({ onSave(state) }) { Text(tr("OK", "确定")) } },
        dismissButton = {
            TextButton({ state = ModifierKeySettings() }) { Text(tr("Reset", "重置")) }
            TextButton(onDismiss) { Text(tr("Cancel", "取消")) }
        })
}

private fun keysLabel(keys: CanvasModifiers, language: UiLanguage): String = listOfNotNull("Shift".takeIf { keys.shift }, "Ctrl".takeIf { keys.ctrl },
    "Alt".takeIf { keys.alt }, language.text("Space", "空格").takeIf { keys.space }).joinToString("+")

private val toolFamilyLabelTable: Map<ToolFamily, Pair<String, String>> = mapOf(
    ToolFamily.BRUSH to ("Pen, brush and eraser" to "钢笔、画笔与橡皮擦"),
    ToolFamily.BLEND to ("Blend" to "色彩混合"),
    ToolFamily.LIQUIFY to ("Liquify" to "液化"),
    ToolFamily.FILL to ("Fill" to "填充"),
    ToolFamily.GRADIENT to ("Gradient" to "渐变"),
    ToolFamily.FIGURE to ("Figure" to "图形"),
    ToolFamily.FRAME to ("Frame border" to "分格框"),
    ToolFamily.RULER to ("Ruler" to "尺规"),
    ToolFamily.CORRECT_LINE to ("Correct line" to "线条修正"),
    ToolFamily.FILL_PEN to ("Paint unfilled area" to "上色漏涂区域"),
    ToolFamily.SELECTION_AREA to ("Selection area" to "选择范围"),
    ToolFamily.SELECTION_PEN to ("Selection pen" to "选择笔"),
    ToolFamily.AUTO_SELECT to ("Auto select" to "自动选择"),
    ToolFamily.MOVE_LAYER to ("Move layer" to "移动图层"),
    ToolFamily.OBJECT to ("Object" to "对象"),
    ToolFamily.OTHER to ("Other" to "其他"),
)

private fun toolFamilyLabel(family: ToolFamily, language: UiLanguage): String =
    toolFamilyLabelTable[family]?.let { (en, zh) -> language.text(en, zh) } ?: family.name.lowercase().replace('_', ' ')

private fun wheelActionLabel(action: WheelAction, language: UiLanguage): String = when (action) {
    WheelAction.SCROLL -> language.text("Scroll", "滚动")
    WheelAction.SCROLL_SIDEWAYS -> language.text("Scroll sideways", "横向滚动")
    WheelAction.ZOOM -> language.text("Zoom", "缩放")
    WheelAction.ROTATE -> language.text("Rotate", "旋转")
    WheelAction.NONE -> language.text("None", "无")
}

private val modifierActionLabelTable: Map<ModifierAction, Pair<String, String>> = mapOf(
    ModifierAction.NONE to ("None" to "无"),
    ModifierAction.EYEDROPPER to ("Eyedropper" to "吸管"),
    ModifierAction.OBJECT to ("Object" to "对象"),
    ModifierAction.MOVE_LAYER to ("Move layer" to "移动图层"),
    ModifierAction.MOVE_LAYER_COPY to ("Move a copy" to "移动副本"),
    ModifierAction.SELECT_LAYER to ("Select layer" to "选择图层"),
    ModifierAction.BRUSH_SIZE to ("Change brush size" to "更改笔刷尺寸"),
    ModifierAction.STRAIGHT_LINE to ("Straight line" to "直线"),
    ModifierAction.ADD_TO_SELECTION to ("Add to selection" to "添加选择"),
    ModifierAction.REMOVE_FROM_SELECTION to ("Remove from selection" to "删除选择"),
    ModifierAction.INTERSECT_SELECTION to ("Select overlapping" to "选择重叠部分"),
    ModifierAction.ADD_TO_PICK to ("Add to picked lines" to "添加到已选线条"),
    ModifierAction.TOGGLE_MULTIPLE_REFERRING to ("Switch multiple referring" to "切换参照多个图层"),
    ModifierAction.FLIP_LIQUIFY to ("Opposite liquify" to "反向液化"),
    ModifierAction.CONSTRAIN_FIGURE to ("Fix aspect and angle" to "固定比例与角度"),
    ModifierAction.HAND to ("Hand" to "抓手"),
    ModifierAction.ROTATE_VIEW to ("Rotate" to "旋转"),
    ModifierAction.ZOOM_IN to ("Zoom in" to "放大"),
    ModifierAction.ZOOM_OUT to ("Zoom out" to "缩小"),
    ModifierAction.DELETE_CONTROL_POINT to ("Delete control point" to "删除控制点"),
    ModifierAction.ADD_CONTROL_POINT to ("Add control point" to "追加控制点"),
    ModifierAction.SWITCH_CORNER to ("Switch corner" to "切换边角"),
)

internal fun modifierActionLabel(action: ModifierAction, language: UiLanguage): String =
    modifierActionLabelTable[action]?.let { (en, zh) -> language.text(en, zh) } ?: action.name.lowercase().replace('_', ' ')
