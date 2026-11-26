package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft

private val FieldShape = RoundedCornerShape(8.dp)

/**
 * A small boxed text field for a typed value. It shows [shown] unless being typed in, and hands
 * the typed text to [onDone] on the keyboard's Done or when focus leaves.
 */
@Composable
internal fun BoxedNumberField(shown: String, description: String, modifier: Modifier = Modifier,
                               keyboardType: KeyboardType = KeyboardType.Decimal, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(shown) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(shown, focused) { if (!focused) text = shown }
    fun finish() { if (text != shown) onDone(text) }
    BasicTextField(
        text, { text = it.take(12) },
        modifier.height(24.dp).clip(FieldShape).background(Field).border(1.dp, OutlineSoft, FieldShape)
            .onFocusChanged { state -> if (focused && !state.isFocused) finish(); focused = state.isFocused }
            .semantics { contentDescription = description },
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 12.sp, textAlign = TextAlign.End),
        cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        // Leaving the field hands the text over.
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { inner -> Box(Modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.CenterEnd) { inner() } },
    )
}
