package app.inkloom.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushShapePreset
import app.inkloom.brushpresetv5.BrushShapes
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

private const val SHAPES_PREFERENCES = "inkloom_brush_shapes"
private const val SHAPES_KEY = "presets"

/** CSP's Brush shape: Apply brush shape from the saved presets, and Add to presets. */
@Composable
internal fun BrushShapePresetRow(preset: BrushPresetV5, language: UiLanguage, onChange: (BrushPresetV5) -> Unit) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences(SHAPES_PREFERENCES, Context.MODE_PRIVATE) }
    var presets by remember { mutableStateOf(BrushShapes.decode(preferences.getString(SHAPES_KEY, null))) }
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    fun save(next: List<BrushShapePreset>) { presets = next; preferences.edit().putString(SHAPES_KEY, BrushShapes.encode(next)).apply() }
    if (adding) RegisterPresetDialog({ adding = false }) { name -> adding = false; save(BrushShapes.added(presets, BrushShapes.capture(name, preset))) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioDropdownField(language.text("Apply brush shape", "应用笔刷形状"), menu, { menu = it && presets.isNotEmpty() }, Modifier.weight(1f)) {
            presets.forEach { shape ->
                StudioMenuItem(text = { Text(shape.name) }, onClick = { menu = false; BrushShapes.apply(shape, preset)?.let(onChange) },
                    trailingIcon = {
                        androidx.compose.material3.IconButton({ save(presets - shape) }) {
                            androidx.compose.material3.Icon(InkloomIcons.Trash, language.text("Delete ${shape.name}", "删除 ${shape.name}"))
                        }
                    })
            }
        }
        StudioButton(language.text("Add to presets", "添加到预设"), { adding = true })
    }
}
