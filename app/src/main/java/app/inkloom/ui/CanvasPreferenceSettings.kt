package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.CursorShape
import app.inkloom.settings.CursorToolType
import app.inkloom.settings.SmallCursorDisplay
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import java.util.Locale
import kotlin.math.roundToInt

/** CSP's Preferences > Canvas (Scale list, Angle step), Cursor and Tool (Handle size). */
internal fun LazyListScope.canvasPreferenceItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    item { Text(tr("CANVAS", "画布"), color = MutedInk, fontSize = 12.sp) }
    item { ScaleListRow(preferences, language, ::change) }
    item {
        PropertyBar(tr("Angle step", "角度步长"), preferences.angleStep, 1f..90f, { change(preferences.copy(angleStep = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()}°" }, step = 1f)
    }
    item { Text(tr("CURSOR", "光标"), color = MutedInk, fontSize = 12.sp) }
    CursorToolType.entries.forEach { type ->
        item {
            val shapes = cursorShapes(type)
            PropertyChoice(cursorTypeLabel(type, language), shapes.map { cursorShapeLabel(it, language) }, shapes.indexOf(preferences.cursor(type)), onSelect = { index ->
                change(preferences.copy(cursors = preferences.cursors + (type to shapes[index])))
            })
        }
    }
    item {
        val displays = SmallCursorDisplay.entries
        PropertyChoice(tr("When the brush cursor is small", "笔刷光标较小时"), displays.map {
            when (it) { SmallCursorDisplay.NONE -> tr("None", "无"); SmallCursorDisplay.DOT -> tr("Dot", "点"); SmallCursorDisplay.LINE -> tr("Line", "线") }
        }, displays.indexOf(preferences.smallCursor), onSelect = { index -> change(preferences.copy(smallCursor = displays[index])) })
    }
    if (preferences.smallCursor != SmallCursorDisplay.NONE) item {
        PropertyBar(tr("Smaller than", "小于"), preferences.smallCursorBelowDp, 1f..32f, { change(preferences.copy(smallCursorBelowDp = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()} dp" }, step = 1f)
    }
    item { Text(tr("TOOL", "工具"), color = MutedInk, fontSize = 12.sp) }
    item {
        PropertyBar(tr("Handle size", "控制点大小"), preferences.handleSizeDp, 3f..20f, { change(preferences.copy(handleSizeDp = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()} dp" }, step = 1f)
    }
}

/** Performance's Undo interval between actions, beside Undo steps. */
internal fun LazyListScope.undoIntervalItem(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    item {
        PropertyBar(settings.language.text("Undo interval between actions", "撤销的操作间隔"), preferences.undoIntervalSeconds, 0f..5f,
            { onChange(settings.copy(canvasPreferences = preferences.copy(undoIntervalSeconds = (it * 10f).roundToInt() / 10f).encode())) }, {},
            { String.format(Locale.ROOT, "%.1f s", it) }, step = .1f)
    }
}

/** The Scale list: each scale a chip whose cross removes it, and a field to add one. */
@Composable
private fun ScaleListRow(preferences: CanvasPreferences, language: UiLanguage, onChange: (CanvasPreferences) -> Unit) {
    fun format(value: Float) = if (value == value.roundToInt().toFloat()) "${value.roundToInt()}%" else String.format(Locale.ROOT, "%.2f%%", value)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(language.text("Scale list", "缩放比例列表"), fontSize = 12.sp, modifier = Modifier.width(96.dp))
        preferences.scaleList.forEach { scale ->
            StudioFilterChip(selected = false, onClick = {}, label = { Text(format(scale), fontSize = 11.sp) },
                trailingIcon = {
                    if (preferences.scaleList.size > 2) IconButton({ onChange(preferences.copy(scaleList = preferences.scaleList - scale)) }, Modifier.size(20.dp)) {
                        Icon(InkloomIcons.Close, language.text("Remove ${format(scale)}", "移除 ${format(scale)}"), Modifier.size(14.dp))
                    }
                })
        }
        BoxedNumberField("", language.text("Add scale", "添加比例"), Modifier.width(64.dp)) { text ->
            text.replace(',', '.').removeSuffix("%").trim().toFloatOrNull()?.takeIf { it.isFinite() && it in 1f..6400f }?.let { added ->
                onChange(preferences.copy(scaleList = (preferences.scaleList + added).distinct().sorted()))
            }
        }
    }
}

/** The shapes a tool type offers: the brush outline for brush-like tools, the tool glyph for the others. */
private fun cursorShapes(type: CursorToolType): List<CursorShape> = when (type) {
    CursorToolType.BRUSH, CursorToolType.PEN, CursorToolType.ERASER, CursorToolType.CORRECT_LINE ->
        listOf(CursorShape.BRUSH_SIZE, CursorShape.SIGHT, CursorShape.DOT, CursorShape.NONE)
    CursorToolType.FIGURE, CursorToolType.FILL, CursorToolType.VIEW -> listOf(CursorShape.TOOL, CursorShape.SIGHT, CursorShape.DOT, CursorShape.NONE)
}

private fun cursorShapeLabel(shape: CursorShape, language: UiLanguage): String = when (shape) {
    CursorShape.TOOL -> language.text("Standard", "标准")
    CursorShape.BRUSH_SIZE -> language.text("Brush size", "笔刷尺寸")
    CursorShape.SIGHT -> language.text("Sight", "十字准星")
    CursorShape.DOT -> language.text("Single pixel dot", "单像素点")
    CursorShape.NONE -> language.text("None", "无")
}

private fun cursorTypeLabel(type: CursorToolType, language: UiLanguage): String = when (type) {
    CursorToolType.BRUSH -> language.text("Brush tools", "画笔类工具")
    CursorToolType.PEN -> language.text("Pen tools", "钢笔类工具")
    CursorToolType.ERASER -> language.text("Eraser", "橡皮擦")
    CursorToolType.FIGURE -> language.text("Figure tools", "图形类工具")
    CursorToolType.FILL -> language.text("Fill tools", "填充类工具")
    CursorToolType.VIEW -> language.text("View tools", "视图类工具")
    CursorToolType.CORRECT_LINE -> language.text("Correct line", "线条修正")
}
