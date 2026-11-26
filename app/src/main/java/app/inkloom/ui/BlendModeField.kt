package app.inkloom.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Blending mode drop-down for the fill and gradient tools. */
@Composable
internal fun BlendModeField(mode: BrushBlendMode, language: UiLanguage, onMode: (BrushBlendMode) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    StudioDropdownField(mode.localizedLabel(language), expanded, { expanded = it }, modifier,
        label = language.text("Blending mode", "合成模式")) {
        BrushBlendMode.entries.forEach { entry ->
            StudioMenuItem(text = { Text(entry.localizedLabel(language)) }, onClick = { onMode(entry); expanded = false })
        }
    }
}
