package app.inkloom.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorLinePick
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.OutlineSoft

/** Applies [edit] to the lines the Object tool picked, as one undoable step. */
internal fun InkCanvasView.editPickedVectorLines(edit: (VectorLayerContent, Set<String>) -> VectorLayerContent): Boolean {
    val ids = pickedVectorLineIds()
    if (ids.isEmpty()) return false
    val changed = editVectorLayer { content, _ -> edit(content, ids) }
    vectorLinePicker.onChanged(pickedVectorLineIds())
    invalidate()
    return changed
}

/**
 * The Object tool's bar for picked vector lines: the drawing colour, the width, the opacity, the
 * current brush, delete and deselect. Shown while lines are picked.
 */
@Composable
internal fun VectorLinePickBar(view: InkCanvasView, drawingColor: Int, modifier: Modifier = Modifier) {
    var picked by remember(view) { mutableStateOf(view.pickedVectorLineIds()) }
    DisposableEffect(view) {
        view.vectorLinePicker.onChanged = { picked = view.pickedVectorLineIds() }
        onDispose { view.vectorLinePicker.onChanged = {} }
    }
    if (picked.isEmpty()) return
    val diameter = remember(picked) { view.vectorContent()?.strokes?.firstOrNull { it.id in picked }?.diameter ?: 1f }
    var size by remember(picked, diameter) { mutableFloatStateOf(view.brushSizeForVectorDiameter(diameter).coerceIn(ContextBarSizes)) }
    val lineOpacity = remember(picked) { view.vectorContent()?.let { VectorLinePick.opacity(it, picked) } ?: 1f }
    var opacity by remember(picked, lineOpacity) { mutableFloatStateOf(lineOpacity * 100f) }
    val colorDescription = tr("Use drawing color", "使用描绘色")
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = Chrome, border = BorderStroke(1.dp, OutlineSoft), shadowElevation = 6.dp) {
        Row(Modifier.height(52.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(Color(drawingColor)).border(1.dp, OutlineSoft, RoundedCornerShape(8.dp))
                .clickable { view.editPickedVectorLines { content, ids -> VectorLinePick.recolored(content, ids, drawingColor) } }
                .semantics { contentDescription = colorDescription })
            ValueBar(tr("Width", "线宽"), size, ContextBarSizes, { size = it }, Modifier.width(168.dp),
                format = { (if (it < 10f) "%.1f".format(it) else it.toInt().toString()) + " px" },
                onChangeFinished = { view.editPickedVectorLines { content, ids -> VectorLinePick.resized(content, ids, view.vectorDiameterForBrushSize(size)) } },
                height = 36.dp, toFraction = { ValueBarMath.sqrtFraction(it, ContextBarSizes) }, fromFraction = { ValueBarMath.sqrtValue(it, ContextBarSizes) })
            ValueBar(tr("Opacity", "不透明度"), opacity, 0f..100f, { opacity = it }, Modifier.width(140.dp),
                format = { "${it.toInt()}%" }, height = 36.dp,
                onChangeFinished = { view.editPickedVectorLines { content, ids -> VectorLinePick.opaque(content, ids, opacity / 100f) } })
            ProcreateTopButton(InkloomIcons.Brush, tr("Use current brush", "使用当前笔刷"), onClick = {
                view.editPickedVectorLines { content, ids -> VectorLinePick.restyled(content, ids, view.currentVectorPenStyle()) }
            })
            ProcreateTopButton(InkloomIcons.Trash, tr("Delete lines", "删除线条"), onClick = {
                view.editPickedVectorLines { content, ids -> VectorLinePick.deleted(content, ids) }
            })
            ProcreateTopButton(InkloomIcons.Close, tr("Deselect lines", "取消选择线条"), onClick = { view.vectorLinePicker.clear(); view.invalidate() })
        }
    }
}
