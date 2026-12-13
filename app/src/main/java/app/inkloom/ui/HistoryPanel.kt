package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.engine.v5.history.HistoryList
import app.inkloom.engine.v5.history.HistoryStep
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer

private val RowShape = RoundedCornerShape(8.dp)

/**
 * History palette: the opened state, then every held step oldest first. Tapping a row undoes
 * or redoes until that step is the last one applied; undone steps stay listed, dimmed, until a new edit.
 */
@Composable
internal fun HistoryPanel(history: HistoryList, language: UiLanguage, onJump: (Int) -> Unit, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(history.position, history.steps.size) { list.scrollToItem(history.position) }
    LazyColumn(modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            HistoryRow(InkloomIcons.Document, language.text("Opened", "打开时"), "History 0", history.position == 0, false) { onJump(0) }
        }
        items(history.steps.size) { index ->
            val step = history.steps[index]
            val position = index + 1
            HistoryRow(historyStepIcon(step), historyStepName(step, language), "History $position",
                current = history.position == position, undone = position > history.position) { onJump(position) }
        }
    }
}

@Composable
private fun HistoryRow(icon: ImageVector, name: String, description: String, current: Boolean, undone: Boolean, onClick: () -> Unit) {
    val tint = if (undone) MutedInk else Ink
    Row(
        Modifier.fillMaxWidth().height(30.dp).clip(RowShape)
            .background(if (current) SageContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description; selected = current }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = tint)
        Spacer(Modifier.width(8.dp))
        Text(name, color = tint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun historyStepIcon(step: HistoryStep): ImageVector = when (step) {
    HistoryStep.EDIT -> InkloomIcons.Pen
    HistoryStep.STROKE -> InkloomIcons.Brush
    HistoryStep.ERASE -> InkloomIcons.Eraser
    HistoryStep.FILL -> InkloomIcons.Fill
    HistoryStep.GRADIENT -> InkloomIcons.Gradient
    HistoryStep.BLEND -> InkloomIcons.Smudge
    HistoryStep.LIQUIFY -> InkloomIcons.Liquify
    HistoryStep.TRANSFORM -> InkloomIcons.Transform
    HistoryStep.SELECTION -> InkloomIcons.Lasso
    HistoryStep.PASTE -> InkloomIcons.Copy
    HistoryStep.DELETE -> InkloomIcons.Trash
    HistoryStep.VECTOR -> InkloomIcons.CorrectLine
    HistoryStep.RULER -> InkloomIcons.Ruler
    HistoryStep.MASK -> InkloomIcons.Mask
    HistoryStep.LAYER -> InkloomIcons.Layers
    HistoryStep.FILTER -> InkloomIcons.Filter
    HistoryStep.PAPER -> InkloomIcons.Document
    HistoryStep.PAGE -> InkloomIcons.Pages
    HistoryStep.GROWTH -> InkloomIcons.Pages
}

internal fun historyStepName(step: HistoryStep, language: UiLanguage): String = when (step) {
    HistoryStep.EDIT -> language.text("Edit", "编辑")
    HistoryStep.STROKE -> language.text("Draw", "绘制")
    HistoryStep.ERASE -> language.text("Erase", "擦除")
    HistoryStep.FILL -> language.text("Fill", "填充")
    HistoryStep.GRADIENT -> language.text("Gradient", "渐变")
    HistoryStep.BLEND -> language.text("Blend", "色彩混合")
    HistoryStep.LIQUIFY -> language.text("Liquify", "液化")
    HistoryStep.TRANSFORM -> language.text("Transform", "变形")
    HistoryStep.SELECTION -> language.text("Selection", "选区")
    HistoryStep.PASTE -> language.text("Paste", "粘贴")
    HistoryStep.DELETE -> language.text("Delete", "删除")
    HistoryStep.VECTOR -> language.text("Vector edit", "矢量编辑")
    HistoryStep.RULER -> language.text("Ruler", "尺规")
    HistoryStep.MASK -> language.text("Mask", "蒙版")
    HistoryStep.LAYER -> language.text("Layer", "图层")
    HistoryStep.FILTER -> language.text("Filter", "滤镜")
    HistoryStep.PAPER -> language.text("Paper", "纸张")
    HistoryStep.PAGE -> language.text("Page", "页面")
    HistoryStep.GROWTH -> language.text("Canvas grew", "画布扩展")
}
