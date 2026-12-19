package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.inkloom.color.ColorRelations
import app.inkloom.color.MixingBoard
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import androidx.compose.ui.graphics.toArgb

/** How many steps the intermediate bar is drawn with; each is a colour [ColorRelations.between] gives. */
private const val INTERMEDIATE_STEPS = 32

/**
 * The intermediate colour bar: an end colour at each side and every colour between them. Tapping an
 * end sets it to the current colour, a long press edits it; a tap on the bar, or a slide along it
 * that ends where the pen lifts, picks the colour there.
 */
@Composable
internal fun IntermediateColorBar(current: Int, language: UiLanguage, availableHeight: Dp, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val memory = remember(context) { PanelMemory(context) }
    // The ends stay after the palette closes and across a restart.
    var ends by remember { mutableStateOf(memory.intermediateEnds ?: listOf(current, 0xffffffff.toInt())) }
    LaunchedEffect(ends) { memory.intermediateEnds = ends }
    var endToEdit by remember { mutableStateOf<Int?>(null) }
    var marker by remember { mutableStateOf<Float?>(null) }
    val pick by rememberUpdatedState(onPick)
    val currentEnds by rememberUpdatedState(ends)
    fun tr(en: String, zh: String) = language.text(en, zh)
    @Composable
    fun End(index: Int) = Box(Modifier.width(PanelMetrics.IntermediateBarHeight).fillMaxHeight().background(Color(ends[index])).border(.5.dp, OutlineSoft)
        .semantics { contentDescription = tr("Intermediate bar end ${index + 1}", "中间色条端点 ${index + 1}") }
        .combinedClickable(onClick = { ends = ends.toMutableList().also { it[index] = current } }, onLongClick = { endToEdit = index }))
    Row(Modifier.fillMaxWidth().height(availableHeight.coerceIn(PanelMetrics.IntermediateBarHeight, PanelMetrics.IntermediateBarMaxHeight))
        .padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        End(0)
        Spacer(Modifier.width(4.dp))
        Canvas(Modifier.weight(1f).fillMaxHeight().border(.5.dp, OutlineSoft)
            .semantics { contentDescription = tr("Intermediate colors", "中间色") }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun at(x: Float) = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    var fraction = at(awaitFirstDown().position.x)
                    marker = fraction
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull() ?: break
                        fraction = at(change.position.x); marker = fraction
                        change.consume()
                        if (!change.pressed) break
                    }
                    pick(ColorRelations.between(currentEnds[0], currentEnds[1], fraction))
                }
            }) {
            val steps = List(INTERMEDIATE_STEPS + 1) { Color(ColorRelations.between(ends[0], ends[1], it / INTERMEDIATE_STEPS.toFloat())) }
            drawRect(Brush.horizontalGradient(steps))
            marker?.let { fraction ->
                val x = fraction * size.width
                drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                drawLine(Ink, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
        }
        Spacer(Modifier.width(4.dp))
        End(1)
    }
    endToEdit?.let { index -> StandardColorPickerDialog(ends[index], language,
        onConfirm = { chosen -> ends = ends.toMutableList().also { it[index] = chosen }; endToEdit = null },
        onDismiss = { endToEdit = null }) }
}

/**
 * The colour scratch pad: a small board kept with the open file to paint, blend and pick colours
 * on. It is white like paper and takes the editor's current brush at its own size, so colours mix
 * on it as they do on the canvas, and the eraser, eyedropper and pen buttons work on it too.
 */
@Composable
internal fun ColorScratchPalette(
    color: Int, language: UiLanguage, onPick: (Int) -> Unit, session: ColorMixingSession,
    tool: MixingBoard.Tool, onTool: (MixingBoard.Tool) -> Unit, radius: Float, availableHeight: Dp,
    erasing: Boolean = false, pen: BoardPen? = null,
) {
    val context = LocalContext.current
    val view = remember(session) { ColorMixingView(context, session) }
    var canUndo by remember(session) { mutableStateOf(view.board.canUndo) }
    var canRedo by remember(session) { mutableStateOf(view.board.canRedo) }
    var storageError by remember(session) { mutableStateOf(false) }
    val surround = Paper.toArgb()
    fun tr(en: String, zh: String) = language.text(en, zh)
    Column {
        // Another file's pad is another view: the one shown is never left painting on the file before.
        key(session) { AndroidView(factory = { view },
            modifier = Modifier.fillMaxWidth().height((availableHeight - PanelMetrics.ScratchToolRowHeight).coerceAtLeast(24.dp))
                .clipToBounds().semantics { contentDescription = tr("Color scratch pad", "颜色草稿") },
            update = {
                it.ink = color; it.tool = tool; it.erasing = erasing; it.brushRadius = radius; it.onPick = onPick
                it.pen = pen; it.followsBrush = true
                it.backgroundTone = 0xffffffff.toInt(); it.surroundTone = surround
                it.contentDescription = tr("Color scratch pad", "颜色草稿")
                it.onHistory = { undo, redo -> canUndo = undo; canRedo = redo }
                it.onStorageError = { storageError = true }
            }) }
        Row(Modifier.fillMaxWidth().height(PanelMetrics.ScratchToolRowHeight), verticalAlignment = Alignment.CenterVertically) {
            listOf(if (erasing) Triple(MixingBoard.Tool.PAINT, InkloomIcons.Eraser, tr("Erase on scratch pad", "在草稿上擦除"))
                else Triple(MixingBoard.Tool.PAINT, InkloomIcons.Brush, tr("Paint on scratch pad", "在草稿上涂抹")),
                Triple(MixingBoard.Tool.BLEND, InkloomIcons.Drop, tr("Blend on scratch pad", "在草稿上混色")),
                Triple(MixingBoard.Tool.PICK, InkloomIcons.Eyedropper, tr("Pick from scratch pad", "从草稿取色"))).forEach { (value, icon, label) ->
                ScratchTool(icon, label, selected = tool == value) { onTool(value) }
            }
            Spacer(Modifier.weight(1f))
            ScratchTool(InkloomIcons.Undo, tr("Undo on scratch pad", "撤销草稿"), enabled = canUndo) { view.undo() }
            ScratchTool(InkloomIcons.Redo, tr("Redo on scratch pad", "重做草稿"), enabled = canRedo) { view.redo() }
            ScratchTool(InkloomIcons.Trash, tr("Clear scratch pad", "清空草稿")) { view.clear() }
        }
        if (storageError) androidx.compose.material3.Text(tr("Scratch pad could not be saved or restored", "颜色草稿保存或恢复失败"), color = Ink,
            fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp))
    }
}

/** One tool under the scratch pad: the chosen one is filled in, as the palette switches over the wheel are. */
@Composable
private fun ScratchTool(icon: ImageVector, label: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.size(PanelMetrics.ScratchToolSize).clip(shape).background(if (selected) SageContainer else Color.Transparent)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label; this.selected = selected }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (selected) Ink else MutedInk)
    }
}
