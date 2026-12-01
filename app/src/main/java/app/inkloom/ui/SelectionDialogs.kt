package app.inkloom.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionMode
import app.inkloom.ui.theme.Paper
import kotlin.math.roundToInt

internal enum class SelectionModify { EXPAND, SHRINK }

/** The selection dialogs the Select and Edit menu commands open, and what they last used. */
internal object SelectionDialogState {
    var modify by mutableStateOf<SelectionModify?>(null)
    var colorGamut by mutableStateOf(false)
    var advancedFill by mutableStateOf(false)
    /** Expand / Shrink selected area: width in page pixels and corner shape. */
    var modifyWidth by mutableFloatStateOf(5f)
    var modifyRounded by mutableStateOf(true)
    var gamutMargin by mutableFloatStateOf(.1f)
    var gamutMode by mutableStateOf(SelectionMode.REPLACE)
    var gamutReferMultiple by mutableStateOf(false)
    var fillClosedArea by mutableStateOf(true)
    var fillColor by mutableStateOf(AdvancedFillColor.MAIN)
    var fillOpacity by mutableFloatStateOf(1f)
}

internal enum class AdvancedFillColor { MAIN, SUB, TRANSPARENT }

/**
 * The open selection dialogs over the canvas: Expand / Shrink selected area, Select color gamut
 * (with the canvas taking taps for it) and Advanced fill.
 */
@Composable
internal fun SelectionDialogLayer(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, canvas: InkCanvasView?,
    mainColor: Int, modifier: Modifier = Modifier) {
    SelectionDialogState.modify?.let { modify ->
        ModifySelectionDialog(modify, onApply = { width, rounded ->
            if (modify == SelectionModify.EXPAND) canvas?.expandSelection(width, rounded) else canvas?.shrinkSelection(width, rounded)
        }) { SelectionDialogState.modify = null }
    }
    if (SelectionDialogState.colorGamut) ColorGamutPanel(settings, canvas, modifier) { SelectionDialogState.colorGamut = false }
    if (SelectionDialogState.advancedFill) AdvancedFillDialog(settings, onSettingsChange, onApply = {
        val color = when (SelectionDialogState.fillColor) {
            AdvancedFillColor.MAIN -> mainColor
            AdvancedFillColor.SUB -> canvas?.secondaryInkColor ?: mainColor
            AdvancedFillColor.TRANSPARENT -> null
        }
        canvas?.advancedFill(color, SelectionDialogState.fillOpacity, SelectionDialogState.fillClosedArea) == true
    }) { SelectionDialogState.advancedFill = false }
}

/** Width and corner shape of an expand or shrink: the launcher's pop-up and the menu dialogs share them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModifySelectionFields() {
    GridNumberField(tr("Width", "宽度"), SelectionDialogState.modifyWidth, "px", .1f..MAX_MODIFY_PX) { SelectionDialogState.modifyWidth = it }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioFilterChip(selected = SelectionDialogState.modifyRounded, onClick = { SelectionDialogState.modifyRounded = true },
            label = { Text(tr("Rounded", "圆角")) })
        StudioFilterChip(selected = !SelectionDialogState.modifyRounded, onClick = { SelectionDialogState.modifyRounded = false },
            label = { Text(tr("Sharp", "尖角")) })
    }
}

@Composable
private fun ModifySelectionDialog(modify: SelectionModify, onApply: (Float, Boolean) -> Unit, onDismiss: () -> Unit) {
    StudioDialog(onDismissRequest = onDismiss,
        title = { Text(if (modify == SelectionModify.EXPAND) tr("Expand selected area", "扩大选择范围") else tr("Shrink selected area", "缩小选择范围")) },
        text = { Column(Modifier.dialogContentWidth(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { ModifySelectionFields() } },
        confirmButton = { TextButton(onClick = { onApply(SelectionDialogState.modifyWidth, SelectionDialogState.modifyRounded); onDismiss() }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/**
 * CSP's Select color gamut: while it is open a tap on the canvas selects the colour there with the
 * error margin, selection type and reference set here. Cancel puts the selection back as it was.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorGamutPanel(settings: AppSettings, canvas: InkCanvasView?, modifier: Modifier, onClose: () -> Unit) {
    val before = remember(canvas) { canvas?.selectionSnapshot() }
    var overlay by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun tap(at: Offset) {
        val page = ViewSnapState.page ?: return
        val own = overlay ?: return
        if (!page.isAttached || !own.isAttached) return
        val local = page.localPositionOf(own, at)
        val x = local.x / page.size.width.coerceAtLeast(1); val y = local.y / page.size.height.coerceAtLeast(1)
        if (x !in 0f..1f || y !in 0f..1f) return
        val reference = if (SelectionDialogState.gamutReferMultiple)
            settings.referenceTarget.takeIf { it != ReferenceTarget.ACTIVE_LAYER } ?: ReferenceTarget.ALL_VISIBLE else null
        canvas?.selectColorGamutAt(x, y, SelectionDialogState.gamutMargin, reference, SelectionDialogState.gamutMode)
    }
    Box(modifier.fillMaxSize().onGloballyPositioned { overlay = it }.pointerInput(canvas, settings.referenceTarget) { detectTapGestures(onTap = ::tap) }) {
        // Taps on the panel itself stay off the canvas.
        Surface(Modifier.align(Alignment.TopCenter).padding(top = 28.dp).width(300.dp).pointerInput(Unit) { detectTapGestures { } }, shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 6.dp) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                Text(tr("Select color gamut", "色域选择"))
                PropertyBar(tr("Error margin", "颜色误差"), SelectionDialogState.gamutMargin, 0f..1f, { SelectionDialogState.gamutMargin = it }, {},
                    { "${(it * 100).roundToInt()}%" })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(SelectionMode.REPLACE to tr("New", "新建"), SelectionMode.ADD to tr("Add", "添加"), SelectionMode.SUBTRACT to tr("Delete", "删除"))
                        .forEach { (mode, label) ->
                            StudioFilterChip(selected = SelectionDialogState.gamutMode == mode, onClick = { SelectionDialogState.gamutMode = mode }, label = { Text(label) })
                        }
                }
                PropertySwitch(tr("Refer multiple", "参照多个图层"), SelectionDialogState.gamutReferMultiple, { SelectionDialogState.gamutReferMultiple = it })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { canvas?.restoreSelection(before); onClose() }) { Text(tr("Cancel", "取消")) }
                    TextButton(onClick = onClose) { Text(tr("OK", "确定")) }
                }
            }
        }
    }
}

/**
 * CSP's Edit > Advanced fill: fills the selection, or with Fill closed area only the areas closed
 * off inside it, with the Fill tool's close gap, area scaling and reference.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdvancedFillDialog(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, onApply: () -> Boolean, onDismiss: () -> Unit) {
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Advanced fill", "高级填充")) }, text = {
        Column(Modifier.dialogContentWidth(320.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(AdvancedFillColor.MAIN to tr("Main color", "主色"), AdvancedFillColor.SUB to tr("Sub color", "辅助色"),
                    AdvancedFillColor.TRANSPARENT to tr("Transparent", "透明色")).forEach { (color, label) ->
                    StudioFilterChip(selected = SelectionDialogState.fillColor == color, onClick = { SelectionDialogState.fillColor = color }, label = { Text(label) })
                }
            }
            PropertyBar(tr("Opacity", "不透明度"), SelectionDialogState.fillOpacity, 0f..1f, { SelectionDialogState.fillOpacity = it }, {},
                { "${(it * 100).roundToInt()}%" })
            PropertySwitch(tr("Fill closed area", "填充封闭区域"), SelectionDialogState.fillClosedArea, { SelectionDialogState.fillClosedArea = it })
            if (SelectionDialogState.fillClosedArea) {
                PropertyBar(tr("Close gap", "闭合间隙"), settings.fillCloseGapPixels, 0f..64f, { onSettingsChange(settings.copy(fillCloseGapPixels = it)) }, {},
                    { "${it.roundToInt()} px" })
                PropertyBar(tr("Area scaling", "区域缩放"), settings.fillAreaScalingPixels, -64f..64f,
                    { onSettingsChange(settings.copy(fillAreaScalingPixels = it)) }, {}, { "${it.roundToInt()} px" })
                PropertySwitch(tr("Refer multiple", "参照多个图层"), settings.referenceTarget != ReferenceTarget.ACTIVE_LAYER, { on ->
                    onSettingsChange(settings.copy(referenceTarget = if (on) ReferenceTarget.ALL_VISIBLE else ReferenceTarget.ACTIVE_LAYER))
                })
            }
        }
    }, confirmButton = { TextButton(onClick = { if (onApply()) onDismiss() }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

private const val MAX_MODIFY_PX = 10_000f
