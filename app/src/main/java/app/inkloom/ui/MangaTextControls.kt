package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.PageElement
import app.inkloom.document.RubySpans

/** Wrapping, fit, vertical writing, text edge and ruby for a text object. */
@Composable
internal fun MangaTextControls(text: PageElement.Text, onChange: (PageElement.Text) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioFilterChip(selected = text.wrap, onClick = { onChange(text.copy(wrap = !text.wrap)) }, label = { Text(tr("Wrap", "换行")) })
            StudioFilterChip(selected = text.autoFit, onClick = { onChange(text.copy(autoFit = !text.autoFit)) }, label = { Text(tr("Fit", "自适应")) })
            StudioFilterChip(selected = text.vertical, onClick = { onChange(text.copy(vertical = !text.vertical)) }, label = { Text(tr("Vertical", "竖排")) })
        }
        StudioSliderRow(tr("Skew", "倾斜"), text.skewDegrees, -app.inkloom.document.TextElementRenderer.SKEW_LIMIT..app.inkloom.document.TextElementRenderer.SKEW_LIMIT,
            { onChange(text.copy(skewDegrees = it)) }, unit = "°", decimals = 0)
        StudioSliderRow(tr("Edge", "描边"), text.edgeWidth, 0f..16f, { onChange(text.copy(edgeWidth = it)) })
        if (text.edgeWidth > 0f) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Edge color", "描边颜色"), Modifier.weight(1f))
            BrushColorPicker(text.edgeArgb.toInt(), onColor = { onChange(text.copy(edgeArgb = it.toUInt().toLong())) })
        }
        RubyControls(text, onChange)
    }
}

@Composable
private fun RubyControls(text: PageElement.Text, onChange: (PageElement.Text) -> Unit) {
    var base by remember(text.id) { mutableStateOf("") }
    var ruby by remember(text.id) { mutableStateOf("") }
    RubySpans.valid(text.text, text.ruby).forEach { span ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text.text.substring(span.start, span.end), Modifier.weight(1f))
            Text(span.text, Modifier.weight(1f))
            IconButton(onClick = { onChange(text.copy(ruby = text.ruby - span)) }, modifier = Modifier.size(36.dp)) {
                Icon(InkloomIcons.Trash, tr("Delete ruby", "删除注音"), Modifier.size(18.dp))
            }
        }
    }
    val added = RubySpans.add(text.text, RubySpans.valid(text.text, text.ruby), base, ruby)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioOutlinedTextField(base, { base = it }, Modifier.weight(1f), label = { Text(tr("Base", "基字")) }, singleLine = true)
        StudioOutlinedTextField(ruby, { ruby = it }, Modifier.weight(1f), label = { Text(tr("Ruby", "注音")) }, singleLine = true)
        IconButton(enabled = added != null, onClick = { added?.let { onChange(text.copy(ruby = it)); base = ""; ruby = "" } }, modifier = Modifier.size(36.dp)) {
            Icon(InkloomIcons.Plus, tr("Add ruby", "添加注音"), Modifier.size(18.dp))
        }
    }
}
