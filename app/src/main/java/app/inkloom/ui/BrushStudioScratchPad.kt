package app.inkloom.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import java.util.Locale

private val PreviewScales = .25f..4f

/** A pad that draws with the working copy at [size], the canvas size when the Studio knows it. */
@Composable
internal fun BrushStudioScratchPad(preset: BrushPresetV5, size: Float?, settings: AppSettings, modifier: Modifier) {
    var reset by remember { mutableIntStateOf(0) }
    var previewScale by remember { mutableFloatStateOf(1f) }
    var previewColor by remember { mutableIntStateOf(AndroidColor.rgb(17, 17, 17)) }
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    Column(modifier.background(Paper).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PadOptions(previewScale, { previewScale = it }, previewColor, { previewColor = it }, settings)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { reset++ }) { Text(tr("Clear", "清空")) }
        }
        val tipSize = (size ?: preset.tip.size) * previewScale
        key(reset) {
            AndroidView(factory = { ctx -> BrushDrawingPadView(ctx) },
                update = { it.configure(preset.copy(tip = preset.tip.copy(size = tipSize)), settings, previewColor) },
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(8.dp)).background(Color.White)
                    .semantics { contentDescription = tr("Brush test canvas", "笔刷测试画布") })
        }
    }
}

@Composable
private fun PadOptions(scale: Float, onScale: (Float) -> Unit, color: Int, onColor: (Int) -> Unit, settings: AppSettings) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(InkloomIcons.Properties, tr("Drawing pad settings", "试笔板设置"))
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            Column(Modifier.width(260.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                PropertyBar(tr("Preview size", "预览大小"), scale, PreviewScales, onScale, onFinished = {},
                    format = { String.format(Locale.ROOT, "%.0f%%", it * 100f) },
                    parse = { text -> text.trim().removeSuffix("%").toFloatOrNull()?.div(100f) })
                PreviewColors(color, onColor, settings)
            }
        }
    }
}

@Composable
private fun PreviewColors(selected: Int, onColor: (Int) -> Unit, settings: AppSettings) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val colors = listOf(0xFF111111.toInt(), 0xFFFFFFFF.toInt(), 0xFFD94141.toInt(), 0xFFE58A38.toInt(),
        0xFFE4C442.toInt(), 0xFF41895B.toInt(), 0xFF377DCD.toInt(), 0xFF9764BC.toInt())
    val names = listOf(tr("Black", "黑色"), tr("White", "白色"), tr("Red", "红色"), tr("Orange", "橙色"),
        tr("Yellow", "黄色"), tr("Green", "绿色"), tr("Blue", "蓝色"), tr("Purple", "紫色"))
    colors.chunked(4).forEachIndexed { row, choices ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            choices.forEachIndexed { column, color ->
                Box(Modifier.size(48.dp).clickable { onColor(color) }
                    .semantics { contentDescription = tr("Preview color ", "预览颜色 ") + names[row * 4 + column] }
                    .padding(8.dp).clip(CircleShape)
                    .background(Color(color)).border(if (color == selected) 3.dp else 1.dp,
                        if (color == selected) Ink else OutlineSoft, CircleShape))
            }
        }
    }
}
