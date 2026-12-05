package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.inkloom.document.PageElement
import app.inkloom.document.RubySpans
import app.inkloom.document.TextStyleSpans

/**
 * The text of a text object with CSP's style per character: select characters in the field, then
 * their size, colour or font apply to them alone. Without a selection the whole text changes.
 */
@Composable
internal fun StyledTextField(text: PageElement.Text, onChange: (PageElement.Text) -> Unit) {
    var field by remember(text.id) { mutableStateOf(TextFieldValue(text.text)) }
    if (field.text != text.text) field = field.copy(text = text.text, selection = TextRange(field.selection.start.coerceAtMost(text.text.length), field.selection.end.coerceAtMost(text.text.length)))
    val selection = field.selection.let { if (it.collapsed) null else minOf(it.start, it.end) until maxOf(it.start, it.end) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioOutlinedTextField(field, { next ->
            if (next.text != text.text) onChange(text.copy(text = next.text, ruby = RubySpans.reconcile(text.text, next.text, text.ruby),
                styles = TextStyleSpans.reconcile(text.text, next.text, text.styles)))
            field = next
        }, Modifier.fillMaxWidth(), label = { Text(tr("Text", "文本")) }, minLines = 3)
        selection?.let { range ->
            fun restyle(change: (app.inkloom.document.TextStyleSpan) -> app.inkloom.document.TextStyleSpan) =
                onChange(text.copy(styles = TextStyleSpans.apply(text.text, text.styles, range.first, range.last + 1, change)))
            val shown = TextStyleSpans.valid(text.text, text.styles).lastOrNull { range.first in it.start until it.end }
            StudioSliderRow(tr("Size of selection", "所选文字大小"), shown?.size ?: text.textSize, 8f..320f, { size -> restyle { it.copy(size = size) } }, decimals = 0)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Color of selection", "所选文字颜色"), Modifier.weight(1f))
                BrushColorPicker((shown?.colorArgb ?: text.colorArgb).toInt(), onColor = { argb -> restyle { it.copy(colorArgb = argb.toUInt().toLong()) } })
            }
            TextFontField(shown?.fontFamily ?: text.fontFamily, LocalUiLanguage.current) { font -> restyle { it.copy(fontFamily = font) } }
            StudioButton(tr("Clear style", "清除样式"), { restyle { it.copy(size = null, colorArgb = null, fontFamily = null, kern = null) } }, enabled = shown != null)
        }
        if (!text.look.kerning) ManualKerningRow(text, field.selection, onChange)
    }
}

/**
 * CSP's Manual kerning: the space after the selected characters, or at the caret (after the character
 * before it), in em of their size.
 */
@Composable
private fun ManualKerningRow(text: PageElement.Text, selection: TextRange, onChange: (PageElement.Text) -> Unit) {
    val from = if (selection.collapsed) selection.start - 1 else minOf(selection.start, selection.end)
    val to = if (selection.collapsed) selection.start else maxOf(selection.start, selection.end)
    if (from < 0 || to > text.text.length || from >= to) return
    val shown = TextStyleSpans.valid(text.text, text.styles).lastOrNull { from in it.start until it.end }?.kern ?: 0f
    StudioSliderRow(tr("Kerning", "字偶间距"), shown, KERN_RANGE, { kern ->
        onChange(text.copy(styles = TextStyleSpans.apply(text.text, text.styles, from, to) { it.copy(kern = kern.takeIf { k -> k != 0f }) }))
    }, decimals = 2)
}

private val KERN_RANGE = -.5f..1f
