package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.MaterialShelf
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Ways to register the current layer, page or folder as a material; null where the current layer cannot be one. */
internal class MaterialRegistration(
    val onLayer: (String) -> Unit,
    val onPage: (String) -> Unit,
    val onAnimation: ((String) -> Unit)? = null,
    val onFrames: ((String) -> Unit)? = null,
    val onObjects: ((String) -> Unit)? = null,
    /** The current fill, gradient, tone or effect-line layer, with its kind's name. */
    val onTone: Pair<String, (String) -> Unit>? = null,
    /** The selection's pixels as a tiling image material. */
    val onSelection: ((String) -> Unit)? = null,
    /** Palette contents that register as materials. */
    val palettes: MaterialPaletteRegistration? = null,
)

/** CSP's Register … as material from the Tool, Gradient, Color Set and Auto Action palettes: what can be chosen, and registering it. */
internal class MaterialPaletteRegistration(
    val brushes: List<Pair<String, String>>,
    val colorSets: List<Pair<String, String>>,
    val autoActionSets: List<Pair<String, String>>,
    val onBrush: (id: String, name: String) -> Unit,
    val onGradients: (name: String) -> Unit,
    val onColorSet: (id: String, name: String) -> Unit,
    val onAutoActions: (id: String, name: String) -> Unit,
)

/**
 * CSP's material palette as a window: register the current layer, page, animation folder, frame
 * folder, balloons and text, or tone layer; then browse, search and place materials.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MaterialsDialog(shelf: MaterialShelf, language: UiLanguage, busy: Boolean, message: String?,
    register: MaterialRegistration, actions: MaterialLibraryActions, onDismiss: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var name by remember { mutableStateOf("") }
    fun named(fallback: String, action: (String) -> Unit) = { action(name.trim().ifBlank { fallback }); name = "" }
    StudioDialog(onDismissRequest = onDismiss, wide = true, title = { Text(tr("Materials", "素材")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioTextField(name, { name = it.take(80) }, tr("Material name", "素材名称"), Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(tr("Current layer", "当前图层"), named(tr("Image", "图像"), register.onLayer), enabled = !busy)
                StudioButton(tr("This page", "本页"), named(tr("Template", "模板"), register.onPage), enabled = !busy)
                register.onAnimation?.let { StudioButton(tr("Animation", "动画"), named(tr("Animation", "动画"), it), enabled = !busy) }
                register.onFrames?.let { StudioButton(tr("Frames", "分格"), named(tr("Frames", "分格"), it), enabled = !busy) }
                register.onObjects?.let { StudioButton(tr("Balloons and text", "对白框和文字"), named(tr("Balloon", "对白框"), it), enabled = !busy) }
                register.onTone?.let { (label, action) -> StudioButton(label, named(label, action), enabled = !busy) }
                register.onSelection?.let { StudioButton(tr("Selection", "选区"), named(tr("Pattern", "图案"), it), enabled = !busy) }
                register.palettes?.let { palettes ->
                    PaletteChoice(tr("Sub tool", "辅助工具"), palettes.brushes, !busy) { (id, label) -> palettes.onBrush(id, name.trim().ifBlank { label }); name = "" }
                    StudioButton(tr("Gradient set", "渐变组"), named(tr("Gradient set", "渐变组"), palettes.onGradients), enabled = !busy)
                    PaletteChoice(tr("Color set", "颜色组"), palettes.colorSets, !busy) { (id, label) -> palettes.onColorSet(id, name.trim().ifBlank { label }); name = "" }
                    PaletteChoice(tr("Auto action set", "自动动作组"), palettes.autoActionSets, !busy) { (id, label) -> palettes.onAutoActions(id, name.trim().ifBlank { label }); name = "" }
                }
            }
            message?.let { StudioNote(it) }
            MaterialLibraryPane(shelf, ::tr, actions, bodyModifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 340.dp))
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}

/** A register button that first asks which of [choices] (id, name) to register. */
@Composable
private fun PaletteChoice(label: String, choices: List<Pair<String, String>>, enabled: Boolean, onChoose: (Pair<String, String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        StudioButton(label, { open = true }, enabled = enabled && choices.isNotEmpty())
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            choices.forEach { choice -> StudioMenuItem(text = { Text(choice.second) }, onClick = { open = false; onChoose(choice) }) }
        }
    }
}
