package app.inkloom.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    private var memory: PanelMemory? = null
    private var values by mutableStateOf(SelectionDialogMemory())
    private fun change(next: SelectionDialogMemory) { values = next; memory?.selectionDialogs = next }

    /** Loads what the dialogs last used, before a restart too. */
    fun attach(context: android.content.Context) {
        if (memory != null) return
        val loaded = PanelMemory(context)
        values = loaded.selectionDialogs.let { it.copy(modifyWidth = it.modifyWidth.coerceIn(.1f, MAX_MODIFY_PX)) }
        memory = loaded
    }

    /** Expand / Shrink selected area: width in page pixels and corner shape. */
    var modifyWidth: Float get() = values.modifyWidth; set(value) = change(values.copy(modifyWidth = value))
    var modifyFromPageEdge: Boolean get() = values.modifyFromPageEdge; set(value) = change(values.copy(modifyFromPageEdge = value))
    var modifyPreview: Boolean get() = values.modifyPreview; set(value) = change(values.copy(modifyPreview = value))
    var modifyRounded: Boolean get() = values.modifyRounded; set(value) = change(values.copy(modifyRounded = value))
    var gamutMargin: Float get() = values.gamutMargin; set(value) = change(values.copy(gamutMargin = value))
    var gamutMode: SelectionMode get() = values.gamutMode; set(value) = change(values.copy(gamutMode = value))
    var gamutReferMultiple: Boolean get() = values.gamutReferMultiple; set(value) = change(values.copy(gamutReferMultiple = value))
}

/**
 * The open selection dialogs over the canvas: Expand / Shrink selected area, Select color gamut
 * (with the canvas taking taps for it) and Advanced fill.
 */
@Composable
internal fun SelectionDialogLayer(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, canvas: InkCanvasView?,
    mainColor: Int, modifier: Modifier = Modifier) {
    SelectionDialogState.attach(androidx.compose.ui.platform.LocalContext.current)
    SelectionDialogState.modify?.let { modify ->
        ModifySelectionPanel(modify, canvas, modifier) { SelectionDialogState.modify = null }
    }
    if (SelectionDialogState.colorGamut) ColorGamutPanel(settings, canvas, modifier) { SelectionDialogState.colorGamut = false }
    if (SelectionDialogState.advancedFill) AdvancedFillDialog(settings, onSettingsChange, onApply = {
        canvas?.advancedFill(AdvancedFillState.request(mainColor, canvas.secondaryInkColor)) == true
    }) { SelectionDialogState.advancedFill = false }
    if (RevertState.open) RevertDialog(canvas) { RevertState.open = false }
}

/** Width and corner shape of an expand or shrink: the launcher's pop-up and the menu dialogs share them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModifySelectionFields() {
    SelectionDialogState.attach(androidx.compose.ui.platform.LocalContext.current)
    // The bar covers the usual widths; the field below takes any.
    PropertyBar(tr("Width", "宽度"), SelectionDialogState.modifyWidth.coerceIn(MODIFY_BAR_PX), MODIFY_BAR_PX,
        { SelectionDialogState.modifyWidth = (it * 10f).roundToInt() / 10f }, {}, { "${(it * 10f).roundToInt() / 10f} px" })
    GridNumberField(tr("Width", "宽度"), SelectionDialogState.modifyWidth, "px", .1f..MAX_MODIFY_PX) { SelectionDialogState.modifyWidth = it }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioFilterChip(selected = SelectionDialogState.modifyRounded, onClick = { SelectionDialogState.modifyRounded = true },
            label = { Text(tr("Rounded", "圆角")) })
        StudioFilterChip(selected = !SelectionDialogState.modifyRounded, onClick = { SelectionDialogState.modifyRounded = false },
            label = { Text(tr("Sharp", "尖角")) })
    }
}

/**
 * Expand / Shrink over the canvas, whose selection shows the result while the width changes. OK makes
 * it one undoable step; Cancel, and anything else that takes the panel away, puts the selection back.
 */
@Composable
private fun ModifySelectionPanel(modify: SelectionModify, canvas: InkCanvasView?, modifier: Modifier, onClose: () -> Unit) {
    val before = remember(canvas, modify) { canvas?.selectionSnapshot() }
    val state = SelectionDialogState
    val sign = if (modify == SelectionModify.EXPAND) 1f else -1f
    fun show(pixels: Float) { if (before != null) canvas?.previewModifiedSelection(before, pixels, state.modifyRounded, state.modifyFromPageEdge) }
    var shown by remember(canvas, modify) { mutableStateOf(false) }
    fun restore() { if (shown) { shown = false; show(0f) } }
    LaunchedEffect(before, state.modifyWidth, state.modifyRounded, state.modifyFromPageEdge, state.modifyPreview) {
        if (!state.modifyPreview) restore() else {
            // A dragged bar asks for the last width only.
            kotlinx.coroutines.delay(40)
            shown = true
            show(sign * state.modifyWidth)
        }
    }
    DisposableEffect(before) { onDispose { restore() } }
    Box(modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        SelectionPanelSurface(Modifier.align(Alignment.TopCenter)) {
            Text(if (modify == SelectionModify.EXPAND) tr("Expand selected area", "扩大选择范围") else tr("Shrink selected area", "缩小选择范围"))
            ModifySelectionFields()
            if (modify == SelectionModify.SHRINK) PropertySwitch(tr("Shrink from the canvas edge too", "应用到画布边界线"), state.modifyFromPageEdge, { state.modifyFromPageEdge = it })
            PropertySwitch(tr("Preview", "预览"), state.modifyPreview, { state.modifyPreview = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { restore(); onClose() }) { Text(tr("Cancel", "取消")) }
                TextButton(onClick = {
                    restore()
                    if (modify == SelectionModify.EXPAND) canvas?.expandSelection(state.modifyWidth, state.modifyRounded)
                    else canvas?.shrinkSelection(state.modifyWidth, state.modifyRounded, state.modifyFromPageEdge)
                    onClose()
                }) { Text(tr("OK", "确定")) }
            }
        }
    }
}

/** The card a selection dialog shows over the canvas; taps on it stay off the canvas. */
@Composable
private fun SelectionPanelSurface(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.padding(top = 28.dp).width(300.dp).pointerInput(Unit) { detectTapGestures { } }, shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 8.dp) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap), content = content)
    }
}

/**
 * Select color gamut: while it is open a tap on the canvas selects the colour there with the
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

private const val MAX_MODIFY_PX = 10_000f
private val MODIFY_BAR_PX = 1f..25f
