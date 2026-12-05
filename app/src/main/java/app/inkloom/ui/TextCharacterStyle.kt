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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
        }, Modifier.fillMaxWidth().onPreviewKeyEvent { event -> kernKey(event, text, field.selection, onChange) }, label = { Text(tr("Text", "文本")) }, minLines = 3)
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

/** Alt+Left / Alt+Right (Alt+Up / Alt+Down in vertical text): CSP's Manual kerning at the caret or selection. */
private fun kernKey(event: KeyEvent, text: PageElement.Text, selection: TextRange, onChange: (PageElement.Text) -> Unit): Boolean {
    if (!event.isAltPressed) return false
    val (narrow, widen) = if (text.vertical) Key.DirectionUp to Key.DirectionDown else Key.DirectionLeft to Key.DirectionRight
    val steps = when (event.key) { narrow -> -1; widen -> 1; else -> return false }
    val next = TextManualKerning.nudged(text, selection, steps) ?: return false
    if (event.type == KeyEventType.KeyDown) onChange(next)
    return true
}

/** CSP's Manual kerning row for the caret or selection. */
@Composable
private fun ManualKerningRow(text: PageElement.Text, selection: TextRange, onChange: (PageElement.Text) -> Unit) {
    val shown = TextManualKerning.kernAt(text, selection) ?: return
    StudioSliderRow(tr("Kerning", "字偶间距"), shown, TextManualKerning.RANGE, { kern ->
        TextManualKerning.withKern(text, selection, kern)?.let(onChange)
    }, decimals = 2)
}
