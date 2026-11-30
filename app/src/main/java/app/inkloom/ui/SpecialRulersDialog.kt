package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkLayer
import app.inkloom.document.SpecialRuler
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.SpecialRulerSnap
import app.inkloom.document.SpecialRulerTransforms
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** CSP's Object tool rows for the layer's special rulers: Snap, Center X / Y and Angle, where CSP shows them. */
@Composable
internal fun SpecialRulersDialog(layer: InkLayer, view: InkCanvasView, language: UiLanguage, onDismiss: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val specials = layer.rulers?.specials.orEmpty()
    if (specials.isEmpty()) { onDismiss(); return }
    val width = view.pageModelWidth.coerceAtLeast(1f); val height = view.pageModelHeight.coerceAtLeast(1f)
    fun update(id: String, change: (SpecialRuler) -> SpecialRuler?) = view.editLayerRulers(layer.id) { current ->
        current?.copy(specials = current.specials.mapNotNull { if (it.id == id) change(it) else it })?.takeUnless { it.isEmpty }
    }
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.SIDE, title = { Text(tr("Special rulers", "特殊尺规")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            specials.forEach { ruler ->
                StudioSection(specialRulerLabel(ruler.mode, language))
                StudioCheckRow(tr("Snap", "吸附"), ruler.snap, { on -> view.setSpecialRulerSnap(ruler.id, on) })
                if (ruler.mode != SpecialRulerMode.PARALLEL && ruler.mode != SpecialRulerMode.MULTIPLE_CURVE) {
                    var centerX by remember(ruler.centerX) { mutableFloatStateOf(ruler.centerX * width) }
                    var centerY by remember(ruler.centerY) { mutableFloatStateOf(ruler.centerY * height) }
                    fun moveCenter() = update(ruler.id) { it.placed(SpecialRulerTransforms.withCenter(it.state(), centerX / width, centerY / height, width, height)) }
                    PropertyBar(tr("Center X", "中心 X"), centerX, -width..width * 2f, { centerX = it }, ::moveCenter, { "${it.roundToInt()} px" })
                    PropertyBar(tr("Center Y", "中心 Y"), centerY, -height..height * 2f, { centerY = it }, ::moveCenter, { "${it.roundToInt()} px" })
                }
                if (ruler.mode != SpecialRulerMode.RADIAL && ruler.mode != SpecialRulerMode.RADIAL_CURVE) {
                    var angle by remember(ruler.angleDegrees) { mutableFloatStateOf(ruler.angleDegrees) }
                    PropertyBar(tr("Angle", "角度"), angle, -180f..180f, { angle = it },
                        { update(ruler.id) { it.placed(SpecialRulerTransforms.withAngle(it.state(), angle, width, height)) } }, { "${it.roundToInt()}°" })
                }
                StudioButton(tr("Delete", "删除"), { update(ruler.id) { null } })
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}
