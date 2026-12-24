package app.inkloom.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientColors
import app.inkloom.document.GradientDefinition
import app.inkloom.document.GradientEdgeMode
import app.inkloom.document.GradientKind
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BuiltInGradients
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.GradientEnds
import app.inkloom.settings.GradientExtras
import app.inkloom.settings.NamedGradientPreset
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import kotlin.math.roundToInt

/** The editor's side of the gradient tool: the drawing colours and the preset file pickers. */
internal class GradientSettingsInput(
    val brushColor: Int,
    val secondaryColor: Int,
    val onBrushColor: (Int) -> Unit,
    val onImport: () -> Unit,
    val onExport: () -> Unit,
)

/** The gradient tool's settings: the gradient itself, then edge, blending and the switches. */
internal fun gradientToolSettings(input: ToolSettingsInput, gradient: GradientSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    // Contour line paint takes its colours from the drawn lines: only how it blends applies.
    if (s.gradientContourPaint) return contourPaintSettings(input)
    val edges = GradientEdgeMode.entries
    val result = mutableListOf(
        ToolSetting(Ids.GRADIENT_COLORS, language.text("Gradient", "渐变")) { modifier ->
            GradientPresetRow(s, gradient, input.onSettings, modifier)
        },
        ToolSetting("gradient.stops", language.text("Color stops", "颜色节点")) { modifier ->
            GradientStopsEditor(s, gradient, input.onSettings, modifier)
        },
        choiceSetting(Ids.GRADIENT_EDGE, language.text("Edge process", "边缘处理"), edges.map { gradientEdgeLabel(it, language) },
            edges.indexOf(s.gradientEdgeMode)) { input.change { copy(gradientEdgeMode = edges[it]) } },
        switchSetting(Ids.GRADIENT_REVERSE, language.text("Reverse", "反转"), s.gradientReverse) { input.change { copy(gradientReverse = it) } },
        switchSetting("gradient.smooth", language.text("S curve", "S 形过渡"), CanvasPreferences.decode(s.canvasPreferences).gradient.smooth) { on ->
            input.change { GradientExtras.change(this) { it.copy(smooth = on) } }
        },
        blendSetting("gradient.blend", s.gradientBlendMode, language) { input.change { copy(gradientBlendMode = it) } },
        switchSetting("gradient.dither", language.text("Dither", "抖动"), s.gradientDither) { input.change { copy(gradientDither = it) } },
        gradientAntiAliasSetting(input),
        switchSetting("gradient.layer", language.text("Create gradient layer", "创建渐变图层"), s.gradientCreatesLayer) { input.change { copy(gradientCreatesLayer = it) } },
        switchSetting("gradient.snap", language.text("Angle snap", "角度吸附"), s.gradientAngleSnapEnabled) { input.change { copy(gradientAngleSnapEnabled = it) } },
    )
    if (s.gradientAngleSnapEnabled) result += barSetting("gradient.snapStep", language.text("Snap angle", "吸附角度"),
        ToolSettingValue(s.gradientAngleSnapDegrees.coerceIn(1f, 90f), 1f..90f, { "${it.roundToInt()}°" }, { input.change { copy(gradientAngleSnapDegrees = it.roundToInt().toFloat()) } }))
    if (s.gradientKind == GradientKind.LINEAR) result += switchSetting("gradient.center", language.text("Start from center", "从中心开始"),
        s.gradientStartFromCenter) { input.change { copy(gradientStartFromCenter = it) } }
    if (s.gradientKind == GradientKind.ELLIPSE) result += percentSetting("gradient.ellipse", language.text("Ellipse thickness", "椭圆厚度"),
        s.gradientEllipseRatio, .1f..1f) { input.change { copy(gradientEllipseRatio = it) } }
    return result
}

internal fun gradientEdgeLabel(edge: GradientEdgeMode, language: UiLanguage): String = when (edge) {
    GradientEdgeMode.CLAMP -> language.text("No repeat", "不重复")
    GradientEdgeMode.REPEAT -> language.text("Repeat", "重复")
    GradientEdgeMode.MIRROR -> language.text("Reverse repeat", "反向重复")
    GradientEdgeMode.TRANSPARENT -> language.text("Do not draw", "不绘制")
}

/** The gradient as a strip, a boxed field naming the preset that opens the presets, and "…" for the library. */
@Composable
private fun GradientPresetRow(settings: AppSettings, gradient: GradientSettingsInput, onSettings: (AppSettings) -> Unit, modifier: Modifier) {
    val language = settings.language
    val context = LocalContext.current
    var chosenId by remember { mutableStateOf<String?>(null) }
    // The gradients of the drawing colours are kept as such, so they stay named after a restart.
    val selectedId = BuiltInGradients.idOf(CanvasPreferences.decode(settings.canvasPreferences).gradient.ends)
        ?: chosenId.takeIf { BuiltInGradients.endsOf(it) == GradientEnds.OWN }
    var choosing by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    val stops = GradientExtras.stops(settings, gradient.brushColor, gradient.secondaryColor)
    val builtIns = BuiltInGradients.all(gradient.brushColor, gradient.secondaryColor)
    val mine = settings.gradientPresets.presets
    val registerMaterial = rememberPaletteMaterialRegistration()
    val selected = mine.firstOrNull { it.id == selectedId }
    fun current() = GradientDefinition(settings.gradientKind, settings.gradientEdgeMode, settings.gradientReverse, settings.gradientDither,
        settings.gradientEllipseRatio, stops)
    fun apply(preset: NamedGradientPreset) {
        choosing = false; chosenId = preset.id
        gradient.onBrushColor(preset.definition.stops.first().colorArgb.toInt())
        onSettings(GradientExtras.withPreset(settings, preset))
    }
    fun edit(change: () -> app.inkloom.settings.GradientPresetLibrary) {
        runCatching(change).onSuccess { onSettings(settings.copy(gradientPresets = it)) }
            .onFailure { Toast.makeText(context, it.message ?: "Gradient preset operation failed", Toast.LENGTH_LONG).show() }
    }
    naming?.let { action -> GradientNameDialog(action, name, { name = it }, language, onDismiss = { naming = null }) {
        when (action) {
            "rename" -> selected?.let { preset -> edit { settings.gradientPresets.rename(preset.id, name) } }
            "duplicate" -> selected?.let { preset -> edit { settings.gradientPresets.duplicate(preset.id, name) } }
            else -> edit { settings.gradientPresets.add(name, current()) }
        }
        naming = null
    } }
    val shape = RoundedCornerShape(8.dp)
    val shownName = selected?.name ?: builtIns.firstOrNull { it.id == selectedId }?.let { builtInGradientName(it.id, language) }
        ?: language.text("Custom", "自定义")
    Row(modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().height(32.dp).clip(shape).background(Field).border(1.dp, OutlineSoft, shape)
                .clickable(role = Role.DropdownList) { choosing = true }.testTag("gradient-preset-choose").padding(start = 4.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp, 22.dp).clip(RoundedCornerShape(6.dp))
                    .background(Brush.horizontalGradient(stops.map { Color(it.colorArgb.toInt()) }.ifEmpty { listOf(Color.Black, Color.White) }.let { if (it.size == 1) it + it else it })))
                Text(shownName, Modifier.weight(1f).padding(horizontal = 8.dp), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(InkloomIcons.ChevronDown, null, Modifier.size(16.dp), tint = MutedInk)
            }
            DropdownMenu(choosing, { choosing = false }, shape = RoundedCornerShape(10.dp)) {
                builtIns.forEach { preset -> StudioMenuItem(text = { Text(builtInGradientName(preset.id, language)) }, onClick = { apply(preset) }) }
                if (mine.isNotEmpty()) HorizontalDivider()
                mine.forEach { preset -> StudioMenuItem(text = { Text(preset.name) }, onClick = { apply(preset) }) }
            }
        }
        Box {
            IconButton({ actions = true }, Modifier.size(32.dp)) { Icon(InkloomIcons.More, language.text("Gradient presets", "渐变预设"), Modifier.size(18.dp), tint = Ink) }
            DropdownMenu(actions, { actions = false }, shape = RoundedCornerShape(10.dp)) {
                StudioMenuItem(text = { Text(language.text("Save as preset…", "存为预设…")) }, modifier = Modifier.testTag("gradient-preset-save"),
                    onClick = { actions = false; name = ""; naming = "save" })
                if (mine.isNotEmpty()) registerMaterial?.let { register ->
                    StudioMenuItem(text = { Text(language.text("Register gradient set as material", "将渐变组登记为素材")) },
                        onClick = { actions = false; register { library, hooks -> MaterialPayloads.registerGradients(library, hooks, language.text("Gradient set", "渐变组")) } })
                }
                if (selected != null) {
                    StudioMenuItem(text = { Text(language.text("Update preset", "更新预设")) }, onClick = { actions = false; edit { settings.gradientPresets.replace(selected.id, current()) } })
                    StudioMenuItem(text = { Text(language.text("Rename…", "重命名…")) }, onClick = { actions = false; name = selected.name; naming = "rename" })
                    StudioMenuItem(text = { Text(language.text("Duplicate…", "复制…")) }, onClick = { actions = false; name = "${selected.name} copy"; naming = "duplicate" })
                    StudioMenuItem(text = { Text(language.text("Delete", "删除")) }, onClick = { actions = false; edit { settings.gradientPresets.remove(selected.id) }; chosenId = null })
                }
                HorizontalDivider()
                StudioMenuItem(text = { Text(language.text("Import…", "导入…")) }, onClick = { actions = false; gradient.onImport() })
                StudioMenuItem(text = { Text(language.text("Export…", "导出…")) }, enabled = mine.isNotEmpty(), onClick = { actions = false; gradient.onExport() })
            }
        }
    }
}

@Composable
private fun GradientNameDialog(action: String, name: String, onName: (String) -> Unit, language: UiLanguage, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (action) { "rename" -> language.text("Rename gradient", "重命名渐变"); "duplicate" -> language.text("Duplicate gradient", "复制渐变")
            else -> language.text("Save gradient", "保存渐变") }) },
        text = { StudioOutlinedTextField(name, { onName(it.take(64)) }, Modifier.testTag("gradient-preset-name"), singleLine = true,
            label = { Text(language.text("Name", "名称")) }) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("gradient-preset-confirm"), enabled = name.trim().isNotEmpty()) {
            Text(language.text("Save", "保存")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(language.text("Cancel", "取消")) } },
    )
}

internal fun builtInGradientName(id: String, language: UiLanguage): String = when (id.removePrefix(BuiltInGradients.ID_PREFIX)) {
    "main-to-secondary" -> language.text("Drawing color to background color", "描绘色到背景色")
    "main-to-transparent" -> language.text("Drawing color to transparent", "描绘色到透明色")
    "sky" -> language.text("Sky", "天空")
    "sunset" -> language.text("Sunset", "晚霞")
    "night-sky" -> language.text("Night sky", "夜空")
    "rainbow" -> language.text("Rainbow", "彩虹")
    "stripe" -> language.text("Stripe", "条纹")
    "background-stripe" -> language.text("Background stripe", "背景条纹")
    "sphere" -> language.text("Sphere", "球体")
    "daytime-sky" -> language.text("Daytime sky", "白天的天空")
    else -> language.text("Black to white", "黑到白")
}

/** Each stop: its position as a bar (the ends stay put), its colour, and delete; a plus adds one in the widest gap. */
@Composable
private fun GradientStopsEditor(settings: AppSettings, gradient: GradientSettingsInput, onSettings: (AppSettings) -> Unit, modifier: Modifier) {
    val language = settings.language
    val stops = GradientExtras.stops(settings, gradient.brushColor, gradient.secondaryColor)
    fun update(changed: List<GradientColorStop>) = onSettings(GradientExtras.withStops(settings, changed))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        stops.forEachIndexed { index, stop ->
            val movable = index in 1 until stops.lastIndex
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.weight(1f)) {
                    if (movable) PropertyBar(language.text("Stop ${index + 1}", "节点 ${index + 1}"), stop.position, 0f..1f,
                        { position -> update(stops.toMutableList().also { it[index] = stop.copy(position = position) }) }, {},
                        { "${(it * 100).roundToInt()}%" })
                    else Text("${(stop.position * 100).roundToInt()}%", Modifier.padding(start = 10.dp), color = MutedInk, fontSize = 12.sp)
                }
                BrushColorPicker(stop.colorArgb.toInt(), { color ->
                    if (index == 0) gradient.onBrushColor(color)
                    update(stops.toMutableList().also { it[index] = stop.copy(colorArgb = color.toUInt().toLong()) })
                }, square = true)
                IconButton({ update(stops.filterIndexed { candidate, _ -> candidate != index }) }, Modifier.size(28.dp), enabled = movable) {
                    Icon(InkloomIcons.Trash, language.text("Delete color stop", "删除颜色节点"), Modifier.size(15.dp), tint = if (movable) Ink else OutlineSoft)
                }
            }
        }
        if (stops.size < 8) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton({
                val gap = stops.zipWithNext().maxByOrNull { (left, right) -> right.position - left.position } ?: return@IconButton
                val position = (gap.first.position + gap.second.position) / 2f
                update(stops + GradientColorStop(position, GradientColors.sample(stops, position, GradientEdgeMode.CLAMP).toUInt().toLong()))
            }, Modifier.size(28.dp)) { Icon(InkloomIcons.Plus, language.text("Add color stop", "添加颜色节点"), Modifier.size(16.dp), tint = Ink) }
            Spacer(Modifier.width(0.dp))
        }
    }
}
