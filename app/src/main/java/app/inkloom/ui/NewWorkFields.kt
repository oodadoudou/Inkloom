package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.MutedInk
import app.inkloom.color.RgbOutputSpace
import app.inkloom.document.AnimatedIllustration
import app.inkloom.document.AnimationClock
import app.inkloom.document.CanvasUnit
import app.inkloom.document.InkPage
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.Material
import app.inkloom.document.NewWorkOptions
import app.inkloom.document.WorkSettings
import app.inkloom.document.WorkUse

/** File > New's settings beyond the type, size and paper, read once the file is made. */
internal object NewWorkStart {
    var unit by mutableStateOf(CanvasUnit.PIXELS)
    var expression by mutableStateOf<LayerExpressionMode?>(null)
    var frequency by mutableFloatStateOf(WorkSettings.DEFAULT_FREQUENCY)
    var templateId by mutableStateOf<String?>(null)
    var colorProfile by mutableStateOf(false)
    var profile by mutableStateOf(RgbOutputSpace.SRGB)
    /** A working profile from Preferences > Color conversion, when one is chosen. */
    var preferencesRgb by mutableStateOf(false)
    var preferencesCmyk by mutableStateOf(false)
    var timelapse by mutableStateOf(false)
    /** Illustration's Create animated illustration, or the Animation use. */
    var animated by mutableStateOf(false)
    var animationUse by mutableStateOf(false)
    var cels by mutableIntStateOf(8)
    var frameRate by mutableIntStateOf(8)
    var playbackFrames by mutableIntStateOf(24)
    /** An infinite painting canvas: it starts at the chosen size and grows as the work reaches out. */
    var infinite by mutableStateOf(false)

    fun reset() {
        infinite = false
        unit = CanvasUnit.PIXELS; expression = null; frequency = WorkSettings.DEFAULT_FREQUENCY; templateId = null
        colorProfile = false; profile = RgbOutputSpace.SRGB; timelapse = false
        // The working profile starts on Preferences' RGB profile when one is set.
        preferencesRgb = app.inkloom.color.ColorDefaults.rgbProfile != null; preferencesCmyk = false
        animated = false; animationUse = false; cels = 8; frameRate = 8; playbackFrames = 24
    }

    /** What the New dialog asks for, with the chosen template material's page. */
    fun options(template: InkPage?, picture: Boolean): NewWorkOptions = NewWorkOptions(
        expression = expression,
        frequency = frequency,
        template = template,
        colorProfile = profile.takeIf { colorProfile && !preferencesRgb && !preferencesCmyk },
        rgbProfilePath = app.inkloom.color.ColorDefaults.rgbProfile?.takeIf { colorProfile && preferencesRgb },
        cmykProfilePath = app.inkloom.color.ColorDefaults.cmykProfile?.takeIf { colorProfile && preferencesCmyk },
        timelapse = timelapse,
        infinite = infinite && picture && !animated && !animationUse,
        animation = when {
            !picture -> null
            animationUse -> AnimatedIllustration(1, frameRate, playbackFrames)
            animated -> AnimatedIllustration(cels, frameRate, cels)
            else -> null
        },
    )
}

@Composable
internal fun canvasUnitName(unit: CanvasUnit): String = when (unit) {
    CanvasUnit.PIXELS -> "px"; CanvasUnit.MILLIMETERS -> "mm"; CanvasUnit.CENTIMETERS -> "cm"
    CanvasUnit.INCHES -> "in"; CanvasUnit.POINTS -> "pt"
}

/** Use of work. */
@Composable
internal fun WorkUseRow(use: WorkUse, onUse: (WorkUse) -> Unit) {
    val labels = listOf(tr("Illustration", "插画"), tr("Webtoon", "条漫"), tr("Comic", "漫画"), tr("Animation", "动画"))
    StudioSegmented(labels, use.ordinal, { onUse(WorkUse.entries[it]) }, Modifier.fillMaxWidth())
}

/**
 * The rest of the New dialog: basic expression colour and default frequency, template, colour
 * profile, timelapse, and the animated illustration (or the animation's frame rate and length).
 */
@Composable
internal fun NewWorkFields(use: WorkUse, picture: Boolean, templates: List<Material>, canvas: Boolean = false) {
    var templateMenu by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        ExpressionFields(NewWorkStart.expression, { NewWorkStart.expression = it }, NewWorkStart.frequency, { NewWorkStart.frequency = it })
        if (templates.isNotEmpty() || NewWorkStart.templateId != null) {
            val chosen = templates.firstOrNull { it.id == NewWorkStart.templateId }
            StudioDropdownField(chosen?.name ?: tr("None", "无"), templateMenu, { templateMenu = it }, label = tr("Template", "模板")) {
                StudioMenuItem(text = { Text(tr("None", "无")) }, onClick = { NewWorkStart.templateId = null; templateMenu = false })
                templates.forEach { material ->
                    StudioMenuItem(text = { Text(material.name) }, onClick = { NewWorkStart.templateId = material.id; templateMenu = false })
                }
            }
        }
        StudioCheckRow(tr("Color profile", "颜色描述文件"), NewWorkStart.colorProfile, { NewWorkStart.colorProfile = it })
        if (NewWorkStart.colorProfile) {
            // Working profile: Preferences' RGB and CMYK profiles where set, sRGB and Display P3.
            val rgb = app.inkloom.color.ColorDefaults.rgbProfile; val cmyk = app.inkloom.color.ColorDefaults.cmykProfile
            val choices = listOfNotNull(rgb?.let { it.substringAfterLast('/') to 0 }, "sRGB" to 1, "Display P3" to 2,
                cmyk?.let { it.substringAfterLast('/') to 3 })
            val selected = when {
                NewWorkStart.preferencesRgb && rgb != null -> 0
                NewWorkStart.preferencesCmyk && cmyk != null -> 3
                NewWorkStart.profile == RgbOutputSpace.DISPLAY_P3 -> 2
                else -> 1
            }
            PropertyChoice(tr("Working profile", "工作配置"), choices.map { it.first }, choices.indexOfFirst { it.second == selected }.coerceAtLeast(0), { index ->
                val code = choices[index].second
                NewWorkStart.preferencesRgb = code == 0; NewWorkStart.preferencesCmyk = code == 3
                NewWorkStart.profile = if (code == 2) RgbOutputSpace.DISPLAY_P3 else RgbOutputSpace.SRGB
            })
        }
        StudioCheckRow(tr("Record timelapse", "记录延时摄影"), NewWorkStart.timelapse, { NewWorkStart.timelapse = it })
        if (canvas && use == WorkUse.ILLUSTRATION && !NewWorkStart.animated) {
            StudioCheckRow(tr("Infinite canvas", "无限画布"), NewWorkStart.infinite, { NewWorkStart.infinite = it })
            if (NewWorkStart.infinite) Text(tr("Starts at this size and grows in every direction as you draw; at least 1600 px wide.",
                "从此尺寸开始，绘制到边缘时向四周自动扩展；宽度至少 1600 px。"), color = MutedInk, fontSize = 11.sp)
        }
        if (picture && use == WorkUse.ILLUSTRATION && !NewWorkStart.infinite) {
            StudioCheckRow(tr("Create animated illustration", "创建动态插画"), NewWorkStart.animated, { NewWorkStart.animated = it })
            if (NewWorkStart.animated) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    GridNumberField(tr("Number of cels", "赛璐数"), NewWorkStart.cels.toFloat(), "",
                        WorkSettings.CEL_RANGE.first.toFloat()..WorkSettings.CEL_RANGE.last.toFloat(), whole = true) { NewWorkStart.cels = it.toInt() }
                }
                Column(Modifier.weight(1f)) { FrameRateField() }
            }
        }
        if (picture && use == WorkUse.ANIMATION) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { FrameRateField() }
            Column(Modifier.weight(1f)) {
                GridNumberField(tr("Playback time", "播放时间"), NewWorkStart.playbackFrames.toFloat(), tr("frames", "帧"),
                    1f..AnimationClock.MAX_FRAMES.toFloat(), whole = true) { NewWorkStart.playbackFrames = it.toInt() }
            }
        }
    }
}

@Composable
private fun FrameRateField() {
    GridNumberField(tr("Frame rate", "帧速率"), NewWorkStart.frameRate.toFloat(), "fps",
        WorkSettings.FRAME_RATE_RANGE.first.toFloat()..WorkSettings.FRAME_RATE_RANGE.last.toFloat(), whole = true) { NewWorkStart.frameRate = it.toInt() }
}

/** Basic expression color, and the Default frequency for gray and monochrome. */
@Composable
internal fun ExpressionFields(expression: LayerExpressionMode?, onExpression: (LayerExpressionMode?) -> Unit, frequency: Float, onFrequency: (Float) -> Unit) {
    val modes = listOf(null, LayerExpressionMode.GRAY, LayerExpressionMode.MONOCHROME)
    PropertyChoice(tr("Basic expression color", "基本表现色"), listOf(tr("Color", "彩色"), tr("Gray", "灰色"), tr("Monochrome", "黑白")),
        modes.indexOf(expression), { onExpression(modes[it]) })
    if (expression != null) GridNumberField(tr("Default frequency", "默认网线数"), frequency, "lpi",
        WorkSettings.FREQUENCY_RANGE, onValue = onFrequency)
}

/** Add to presets: the name for the size being registered. */
@Composable
internal fun RegisterPresetDialog(onDismiss: () -> Unit, onRegister: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Add to presets", "添加到预设")) }, text = {
        StudioOutlinedTextField(name, { name = it.take(app.inkloom.settings.CanvasPresetCodec.MAX_NAME) }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr("Preset name", "预设名称")) })
    }, confirmButton = { TextButton({ onRegister(name) }, enabled = name.isNotBlank()) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
