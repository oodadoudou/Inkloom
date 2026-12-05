package app.inkloom.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import app.inkloom.document.AnimationNames
import app.inkloom.document.MediaExport
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.MediaCommands
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picked file's name without its extension, for the track or layer it becomes. */
private fun displayName(context: Context, uri: Uri, fallback: String): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }?.take(60) ?: fallback

/** The video New from video reads, with its length once known. */
private data class VideoChoice(val uri: Uri, val name: String, val durationMs: Long)

/** Runs the audio and movie commands ([MediaCommands]) the menus and shortcuts request. */
@Composable
internal fun MediaHost(viewModel: InkloomViewModel, settings: AppSettings, onSettingsChange: (AppSettings) -> Unit) {
    val context = LocalContext.current
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    val scope = rememberCoroutineScope()
    var video by remember { mutableStateOf<VideoChoice?>(null) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importAudio(uri, displayName(context, uri, tr("Audio", "音频"))) { error -> error?.let(::toast) }
    }
    val moviePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importMovie(uri, displayName(context, uri, tr("Movie", "影片")), EditorFocus.layerId) { error -> error?.let(::toast) }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { readVideoLength(context, uri) } }
                .onSuccess { video = VideoChoice(uri, displayName(context, uri, tr("Video", "视频")), it) }
                .onFailure { toast(it.message ?: tr("Could not read the video", "无法读取视频")) }
        }
    }
    val audioSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        val page = viewModel.currentPage()
        if (uri != null && page != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { MediaExport.writeAudio(page, it) } ?: error(tr("Could not write the file", "无法写入文件"))
            } }.onSuccess { toast(tr("Audio exported", "音频已导出")) }
                .onFailure { toast(it.message ?: tr("Could not export the audio", "无法导出音频")) }
        }
    }
    val pending = MediaState.pending
    LaunchedEffect(pending) {
        val id = pending ?: return@LaunchedEffect
        MediaState.pending = null
        when (id) {
            MediaCommands.IMPORT_AUDIO, MediaCommands.NEW_AUDIO_LAYER ->
                if (viewModel.currentPage() == null) toast(tr("Open a canvas first", "请先打开画布")) else audioPicker.launch(arrayOf("audio/*"))
            MediaCommands.IMPORT_MOVIE ->
                if (viewModel.currentPage() == null) toast(tr("Open a canvas first", "请先打开画布")) else moviePicker.launch(arrayOf("video/*"))
            MediaCommands.NEW_FROM_VIDEO -> videoPicker.launch(arrayOf("video/*"))
            MediaCommands.EXPORT_AUDIO -> {
                val page = viewModel.currentPage()
                if (page == null || page.audioTracks.isEmpty()) toast(tr("There is no audio track", "没有音频轨道"))
                else audioSaver.launch("${viewModel.currentDocument()?.title ?: "audio"}.wav")
            }
            MediaCommands.PLAY_AUDIO_WHEN_MOVING -> {
                val preferences = CanvasPreferences.decode(settings.canvasPreferences)
                val menu = preferences.animation.menu
                onSettingsChange(settings.copy(canvasPreferences = preferences.copy(animation = preferences.animation.copy(
                    menu = menu.copy(playAudioWhenMovingFrames = !menu.playAudioWhenMovingFrames))).encode()))
            }
        }
    }
    video?.let { chosen ->
        NewFromVideoDialog(chosen, progress, language, onDismiss = { if (progress == null) video = null }) { rate, fromMs, toMs ->
            progress = 0 to 1
            viewModel.newFromVideo(chosen.uri, chosen.name, rate, fromMs, toMs, AnimationNames(tr("Animation", "动画"), tr("Cel", "赛璐")),
                onProgress = { done, total -> scope.launch { progress = done to total } }) { error ->
                progress = null; video = null
                error?.let(::toast)
            }
        }
    }
}

private fun readVideoLength(context: Context, uri: Uri): Long {
    val retriever = android.media.MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val duration = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        require(duration > 0L && retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") { "This file has no picture to show" }
        return duration
    } finally { runCatching { retriever.release() } }
}

/** CSP's New from video settings: the frame rate and the part of the video taken. */
@Composable
private fun NewFromVideoDialog(video: VideoChoice, progress: Pair<Int, Int>?, language: UiLanguage, onDismiss: () -> Unit,
                               onConfirm: (Int, Long, Long) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val lengthSeconds = video.durationMs / 1000.0
    var rate by remember { mutableStateOf("24") }
    var from by remember { mutableStateOf("0") }
    var to by remember { mutableStateOf("%.2f".format(java.util.Locale.ROOT, lengthSeconds)) }
    val rateValue = rate.toIntOrNull()?.takeIf { it in 1..60 }
    val fromMs = from.toDoubleOrNull()?.takeIf { it >= 0.0 && it < lengthSeconds }?.let { (it * 1000).toLong() }
    val toMs = to.toDoubleOrNull()?.let { (it.coerceAtMost(lengthSeconds) * 1000).toLong() }?.takeIf { fromMs != null && it > fromMs }
    val frames = if (rateValue != null && fromMs != null && toMs != null) MediaExport.frameTimes(fromMs, toMs, rateValue).size else null
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("New from video", "从视频新建")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            StudioOutlinedTextField(rate, { rate = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("Frame rate", "帧速率")) }, isError = rateValue == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            StudioOutlinedTextField(from, { from = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("Start (s)", "开始（秒）")) }, isError = fromMs == null, keyboardOptions = number)
            StudioOutlinedTextField(to, { to = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr("End (s)", "结束（秒）")) }, isError = toMs == null, keyboardOptions = number)
            frames?.let { Text(tr("$it frames", "$it 帧")) }
            progress?.let { (done, total) -> LinearProgressIndicator(progress = { done / total.coerceAtLeast(1).toFloat() }, modifier = Modifier.fillMaxWidth()) }
        }
    }, confirmButton = {
        TextButton(enabled = progress == null && rateValue != null && fromMs != null && toMs != null, onClick = { onConfirm(rateValue!!, fromMs!!, toMs!!) }) {
            Text(tr("OK", "确定"))
        }
    }, dismissButton = { TextButton(onDismiss, enabled = progress == null) { Text(tr("Cancel", "取消")) } })
}
