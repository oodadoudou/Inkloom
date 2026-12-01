package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationExportFormat
import app.inkloom.document.AnimationExportFrames
import app.inkloom.document.AnimationExportOptions
import app.inkloom.document.SequenceImageFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * CSP's Export animation settings for one file type: the output width (the height follows), the frames
 * to export and the frame rate for every type; Loop count, Dithering and Export transparency for GIF;
 * transparency and Prioritize quality / file size for WebP; the file type, JPEG quality, File prefix,
 * Separator, File suffix and Start number for an image sequence.
 */
@Composable
internal fun AnimationExportDialog(format: AnimationExportFormat, pageWidth: Float, pageHeight: Float, pixelArt: Boolean,
                                   frames: Int, sourceRate: Int, tr: (String, String) -> String, hasCamera: Boolean = false,
                                   onDismiss: () -> Unit, onExport: (AnimationExportOptions) -> Unit) {
    val native = pageWidth.roundToInt().coerceAtLeast(1)
    var width by rememberSaveable { mutableStateOf(if (pixelArt) (native * 4).coerceAtMost(2048) else 720) }
    var start by rememberSaveable { mutableStateOf(1) }
    var end by rememberSaveable { mutableStateOf(frames.coerceAtLeast(1)) }
    var rate by rememberSaveable { mutableStateOf(sourceRate) }
    var unlimited by rememberSaveable { mutableStateOf(true) }
    var loops by rememberSaveable { mutableStateOf(1) }
    var dithering by rememberSaveable { mutableStateOf(false) }
    var transparency by rememberSaveable { mutableStateOf(false) }
    var imageFormat by rememberSaveable { mutableStateOf(SequenceImageFormat.PNG) }
    var jpegQuality by rememberSaveable { mutableStateOf(90) }
    var prefix by rememberSaveable { mutableStateOf("") }
    var suffix by rememberSaveable { mutableStateOf("") }
    var separator by rememberSaveable { mutableStateOf("") }
    var startNumber by rememberSaveable { mutableStateOf(1) }
    var webpQualityFirst by rememberSaveable { mutableStateOf(true) }
    var webpQuality by rememberSaveable { mutableStateOf(80) }
    var applyCamera by rememberSaveable { mutableStateOf(true) }
    val options = AnimationExportOptions(width, start - 1, end - 1, rate.takeIf { it != sourceRate }, if (unlimited) 0 else loops, dithering, transparency,
        imageFormat, jpegQuality, prefix, suffix, separator, startNumber, webpQualityFirst, webpQuality, applyCamera)
    val title = when (format) {
        AnimationExportFormat.PNG_SEQUENCE -> tr("Image sequence", "连续图像")
        AnimationExportFormat.GIF -> tr("Animated GIF", "动画 GIF")
        AnimationExportFormat.APNG -> tr("Animated sticker (APNG)", "动画贴图（APNG）")
        AnimationExportFormat.WEBP -> tr("Animated WebP", "动画 WebP")
        AnimationExportFormat.MP4 -> tr("Movie", "影片")
        AnimationExportFormat.SHEET -> tr("Sprite sheet", "精灵图")
    }
    @Composable fun number(label: String, value: Int, range: IntRange, onValue: (Int) -> Unit) =
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            StudioNumberField(value.toFloat(), range.first.toFloat()..range.last.toFloat(), { onValue(it.roundToInt()) }, label = label)
        }
    @Composable fun text(label: String, value: String, onValue: (String) -> Unit) =
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            StudioTextField(value, { onValue(it.filter { c -> c !in "\\/:*?\"<>|" }.take(32)) }, label, Modifier.width(120.dp))
        }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (format == AnimationExportFormat.PNG_SEQUENCE) {
                text(tr("File prefix", "文件前缀"), prefix) { prefix = it }
                text(tr("File suffix", "文件后缀"), suffix) { suffix = it }
                text(tr("Separator", "分隔符"), separator) { separator = it.take(4) }
                number(tr("Start number", "开始编号"), startNumber, 0..99999) { startNumber = it }
                StudioNote(AnimationExportFrames.fileName(options, 0, (end - start + 1).coerceAtLeast(1)))
                StudioSegmented(SequenceImageFormat.entries.map { it.name }, imageFormat.ordinal, { imageFormat = SequenceImageFormat.entries[it] },
                    label = tr("Type", "类型"))
                if (imageFormat == SequenceImageFormat.JPEG) number(tr("Quality", "品质"), jpegQuality, 1..100) { jpegQuality = it }
            }
            // Width and height keep the page's proportions.
            number(tr("Width", "宽度"), width, 16..2048) { width = it }
            StudioNote(String.format(Locale.ROOT, "%d × %d px", width, (width * pageHeight / pageWidth.coerceAtLeast(1f)).roundToInt()))
            number(tr("Start frame", "开始帧"), start, 1..frames.coerceAtLeast(1)) { start = it; end = maxOf(end, it) }
            number(tr("End frame", "结束帧"), end, 1..frames.coerceAtLeast(1)) { end = it; start = minOf(start, it) }
            number(tr("Frame rate", "帧率"), rate, 1..60) { rate = it }
            if (hasCamera) StudioCheckRow(tr("Apply 2D camera effects", "应用 2D 摄像机效果"), applyCamera, { applyCamera = it })
            if (format == AnimationExportFormat.GIF || format == AnimationExportFormat.WEBP) {
                StudioCheckRow(tr("Unlimited loops", "无限循环"), unlimited, { unlimited = it })
                if (!unlimited) number(tr("Number of loops", "循环次数"), loops, 1..999) { loops = it }
            }
            if (format == AnimationExportFormat.GIF) StudioCheckRow(tr("Dithering", "抖动"), dithering, { dithering = it })
            val transparentType = format != AnimationExportFormat.MP4 &&
                !(format == AnimationExportFormat.PNG_SEQUENCE && imageFormat in setOf(SequenceImageFormat.BMP, SequenceImageFormat.JPEG))
            if (transparentType) StudioCheckRow(tr("Export transparency", "输出透明"), transparency, { transparency = it })
            if (format == AnimationExportFormat.WEBP) {
                StudioSegmented(listOf(tr("Prioritize quality", "画质优先"), tr("Prioritize file size", "文件大小优先")), if (webpQualityFirst) 0 else 1,
                    { webpQualityFirst = it == 0 }, label = tr("Compression", "压缩方法"))
                if (!webpQualityFirst) number(tr("Quality", "品质"), webpQuality, 0..100) { webpQuality = it }
            }
        }
    }, confirmButton = { TextButton({ onExport(options); onDismiss() }, enabled = frames > 0) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
