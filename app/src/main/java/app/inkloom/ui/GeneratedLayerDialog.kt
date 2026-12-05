package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientDefinition
import app.inkloom.document.GradientEdgeMode
import app.inkloom.document.GradientKind
import app.inkloom.document.LayerGenerator
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** CSP Layer > New layer > Fill, Gradient and Tone, and Filter > Render > Saturated or Speed lines. */
internal enum class GeneratedLayerKind { FILL, GRADIENT, TONE, EFFECT_LINES, PAPER }

/** A new generated layer's settings; a tone uses the work's default frequency ([frequency] lpi). */
internal fun defaultGenerator(kind: GeneratedLayerKind, drawing: Int, background: Int, frequency: Float = 60f): LayerGenerator = when (kind) {
    GeneratedLayerKind.FILL -> LayerGenerator.Fill(drawing.toLong() and 0xFFFFFFFFL)
    GeneratedLayerKind.GRADIENT -> LayerGenerator.Gradient(GradientDefinition(stops = listOf(
        GradientColorStop(0f, drawing.toLong() and 0xFFFFFFFFL), GradientColorStop(1f, background.toLong() and 0xFFFFFFFFL))))
    GeneratedLayerKind.TONE -> LayerGenerator.Tone(linesPerInch = frequency, colorArgb = drawing.toLong() and 0xFFFFFFFFL)
    GeneratedLayerKind.EFFECT_LINES -> LayerGenerator.EffectLines(colorArgb = drawing.toLong() and 0xFFFFFFFFL)
    // CSP's Paper starts white.
    GeneratedLayerKind.PAPER -> LayerGenerator.Fill(0xFFFFFFFF, paper = true)
}

internal fun generatedLayerName(generator: LayerGenerator, language: UiLanguage): String = when (generator) {
    is LayerGenerator.Fill -> if (generator.paper) language.text("Paper", "纸张") else language.text("Fill", "填充")
    is LayerGenerator.Gradient -> language.text("Gradient", "渐变")
    is LayerGenerator.Tone -> language.text("Tone", "网点")
    is LayerGenerator.EffectLines -> language.text("Effect lines", "效果线")
    is LayerGenerator.ImageMaterial -> language.text("Image", "图像素材")
}

@Composable
internal fun GeneratedLayerDialog(initial: LayerGenerator, editing: Boolean, language: UiLanguage, busy: Boolean,
    onDismiss: () -> Unit, onApply: (LayerGenerator) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var value by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    var pickingColor by remember { mutableStateOf(0) }
    var shapeMenu by remember { mutableStateOf(false) }
    picking?.let { onPicked ->
        StandardColorPickerDialog(pickingColor, language, onConfirm = { onPicked(it); picking = null }, onDismiss = { picking = null })
    }
    @Composable fun colorRow(label: String, argb: Long, onColor: (Long) -> Unit) =
        StudioButton("$label…", { pickingColor = argb.toInt(); picking = { onColor(it.toLong() and 0xFFFFFFFFL) } }) {
            Box(Modifier.size(14.dp).background(Color(argb.toInt())))
        }
    val title = when (val shown = value) {
        // CSP picks a paper's colour in Color settings, when it is made and on a double tap.
        is LayerGenerator.Fill -> if (shown.paper) tr("Color settings", "颜色设置") else if (editing) tr("Fill layer", "填充图层") else tr("New fill layer", "新建填充图层")
        is LayerGenerator.Gradient -> if (editing) tr("Gradient layer", "渐变图层") else tr("New gradient layer", "新建渐变图层")
        is LayerGenerator.Tone -> if (editing) tr("Tone layer", "网点图层") else tr("New tone layer", "新建网点图层")
        is LayerGenerator.EffectLines -> if (editing) tr("Effect lines", "效果线") else tr("New effect lines", "新建效果线")
        is LayerGenerator.ImageMaterial -> tr("Image material", "图像素材")
    }
    StudioDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            when (val current = value) {
                is LayerGenerator.Fill -> colorRow(tr("Color", "颜色"), current.colorArgb) { value = current.copy(colorArgb = it) }
                is LayerGenerator.Gradient -> {
                    val d = current.definition
                    fun names(kind: GradientKind) = when (kind) {
                        GradientKind.LINEAR -> tr("Linear", "线性"); GradientKind.RADIAL -> tr("Circle", "圆形")
                        GradientKind.ELLIPSE -> tr("Ellipse", "椭圆"); GradientKind.ANGULAR -> tr("Angle", "角度")
                        GradientKind.REFLECTED -> tr("Reflected", "对称"); GradientKind.DIAMOND -> tr("Diamond", "菱形")
                    }
                    StudioDropdownField(names(d.kind), shapeMenu, { shapeMenu = it }, label = tr("Shape", "形状")) {
                        GradientKind.entries.forEach { kind -> StudioMenuItem(text = { Text(names(kind)) }, onClick = {
                            value = current.copy(definition = d.copy(kind = kind)); shapeMenu = false }) }
                    }
                    StudioSegmented(listOf(tr("Clamp", "延伸"), tr("Repeat", "重复"), tr("Mirror", "镜像"), tr("None", "透明")),
                        GradientEdgeMode.entries.indexOf(d.edgeMode), { value = current.copy(definition = d.copy(edgeMode = GradientEdgeMode.entries[it])) },
                        label = tr("Edges", "边缘"))
                    StudioCheckRow(tr("Reverse", "反转"), d.reverse, { value = current.copy(definition = d.copy(reverse = it)) })
                    AdjustmentGradientEditor(d.stops) { value = current.copy(definition = d.copy(stops = it)) }
                    // Direction and length about the gradient's centre, in page fractions.
                    val cx = (current.startX + current.endX) / 2f; val cy = (current.startY + current.endY) / 2f
                    val angle = Math.toDegrees(atan2((current.endY - current.startY).toDouble(), (current.endX - current.startX).toDouble())).toFloat()
                    val length = hypot(current.endX - current.startX, current.endY - current.startY)
                    fun placed(centerX: Float = cx, centerY: Float = cy, degrees: Float = angle, size: Float = length): LayerGenerator.Gradient {
                        val r = Math.toRadians(degrees.toDouble()); val hx = (cos(r) * size / 2).toFloat(); val hy = (sin(r) * size / 2).toFloat()
                        return current.copy(startX = centerX - hx, startY = centerY - hy, endX = centerX + hx, endY = centerY + hy)
                    }
                    StudioSliderRow(tr("Angle", "角度"), angle, -180f..180f, { value = placed(degrees = it) }, unit = "°")
                    StudioSliderRow(tr("Length", "长度"), length * 100f, 5f..200f, { value = placed(size = it / 100f) }, unit = "%")
                    StudioSliderRow(tr("Center X", "中心 X"), cx * 100f, 0f..100f, { value = placed(centerX = it / 100f) }, unit = "%")
                    StudioSliderRow(tr("Center Y", "中心 Y"), cy * 100f, 0f..100f, { value = placed(centerY = it / 100f) }, unit = "%")
                }
                is LayerGenerator.Tone -> {
                    StudioSliderRow(tr("Lines per inch", "网线数"), current.linesPerInch, 5f..120f, { value = current.copy(linesPerInch = it.roundToInt().toFloat()) }, unit = "lpi")
                    StudioSliderRow(tr("Density", "浓度"), current.density * 100f, 0f..100f, { value = current.copy(density = it / 100f) }, unit = "%")
                    StudioSliderRow(tr("Angle", "角度"), current.angleDegrees, -90f..90f, { value = current.copy(angleDegrees = it) }, unit = "°")
                    ToneDotOptions(ToneDotSettings(current.dot, current.offsetX, current.offsetY, current.noiseSize)) {
                        value = current.copy(dot = it.dot, offsetX = it.offsetX, offsetY = it.offsetY, noiseSize = it.noiseSize)
                    }
                    colorRow(tr("Color", "颜色"), current.colorArgb) { value = current.copy(colorArgb = it) }
                }
                is LayerGenerator.EffectLines -> {
                    EffectLinesControls(current, language) { value = it }
                    colorRow(tr("Color", "颜色"), current.colorArgb) { value = current.copy(colorArgb = it) }
                    if (current.fillCenter && current.kind != app.inkloom.document.EffectLineKind.SPEED)
                        colorRow(tr("Fill color", "填充色"), current.fillArgb) { value = current.copy(fillArgb = it) }
                }
                is LayerGenerator.ImageMaterial -> ImageMaterialControls(current) { value = it }
            }
        }
    }, confirmButton = { TextButton({ onApply(value) }, enabled = !busy) { Text(if (editing) tr("Apply", "应用") else tr("Create", "创建")) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(tr("Cancel", "取消")) } })
}
