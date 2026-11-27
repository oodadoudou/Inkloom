package app.inkloom.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationClock
import app.inkloom.document.AnimationEdits
import app.inkloom.document.CameraFraming
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageTimeline
import app.inkloom.document.AnimationNames
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The timeline of an animation folder: cels in playing order with their durations, the frame
 * rate, the shown cel, and a playback preview. Every change is one undoable page edit.
 */
@Composable
internal fun AnimationTimelineDialog(page: InkPage, folderId: String, assets: DocumentAssetService, language: UiLanguage,
                                     onEdit: ((InkPage) -> InkPage?) -> Unit, onSelectCel: (String) -> Unit, onDismiss: () -> Unit,
                                     /** A page edit prepared off the UI thread (new cels with pixels), applied as one undo step. */
                                     runPrepared: ((InkPage) -> app.inkloom.document.PreparedPageGeometry) -> Unit = {},
                                     /** The layer selected in the layer list; its keyframes can be edited here. */
                                     selectedLayerId: String? = null,
                                     /** The camera frame's corners in fractions of the page at the playhead, or null; shown on the canvas. */
                                     onCameraFrame: (FloatArray?) -> Unit = {},
                                     /** Opens the page's timesheet in place of the timeline. */
                                     onTimesheet: (() -> Unit)? = null) {
    val export = LocalAnimationExport.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val sheetPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runPrepared { current ->
            val bitmap = requireNotNull(context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }) { "Unreadable image" }
            try {
                val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
                app.inkloom.document.AnimationGenerate.sheet(assets, current, folderId, pixels, bitmap.width, bitmap.height, language.text("Frame", "帧"))
            } finally { bitmap.recycle() }
        }
    }
    fun tr(en: String, zh: String) = language.text(en, zh)
    val folder = page.layers.firstOrNull { it.id == folderId }
    val animation = folder?.animation ?: run { onDismiss(); return }
    val names = AnimationNames(tr("Animation", "动画"), tr("Cel", "赛璐"))
    var playing by remember { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(0) }
    // One folder, or every animation folder on the page clock.
    var wholePage by remember { mutableStateOf(false) }
    val clip = if (wholePage) AnimationClock.WHOLE_PAGE else folderId
    val length = AnimationClock.length(page, clip)
    val rate = AnimationClock.frameRate(page, clip)
    // The whole page, keyframes and the camera preview as exports render them.
    val staged = wholePage || AnimationClock.hasMotion(page)
    LaunchedEffect(page.camera, frame, page.width, page.height, page.crop) {
        onCameraFrame(page.camera?.takeIf { it.keys.isNotEmpty() }?.let {
            CameraFraming.frameCorners(it.at(frame), PageCropTransform.visibleWidth(page), PageCropTransform.visibleHeight(page))
        })
    }
    DisposableEffect(Unit) { onDispose { onCameraFrame(null) } }
    val frames by produceState<Map<String, Bitmap>>(emptyMap(), page, playing, staged) {
        if (!playing || staged) return@produceState
        value = withContext(Dispatchers.IO) {
            animation.cels.associate { cel ->
                // Pixel art previews at its own size and is enlarged without smoothing below.
                val width = if (page.pixelArt) app.inkloom.document.PageCropTransform.visibleWidth(page).toInt().coerceAtLeast(1) else 320
                val surface = assets.renderRasterLayerSurface(page, cel.layerId, width).snapshot()
                cel.layerId to app.inkloom.engine.v5.android.PixelTileBitmapAdapter.render(surface, PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))
            }
        }
    }
    LaunchedEffect(playing, if (staged) rate else animation.frameRate, staged, length) {
        while (playing) {
            delay(1000L / (if (staged) rate else animation.frameRate))
            frame = (frame + 1) % (if (staged) length else animation.playedFrames).coerceAtLeast(1)
        }
    }
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.SIDE, title = { Text(tr("Animation timeline — ${folder.name}", "动画时间轴 — ${folder.name}")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmented(listOf(folder.name, tr("Whole page", "整页")), if (wholePage) 1 else 0, { wholePage = it == 1; frame = 0 })
            if (staged) AnimationFramePreview(page, clip, frame.coerceIn(0, (length - 1).coerceAtLeast(0)), assets, tr("Animation preview", "动画预览"))
            else if (playing) Box(Modifier.fillMaxWidth().height(220.dp).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outline)
                .semantics { contentDescription = tr("Animation preview", "动画预览") }, contentAlignment = Alignment.Center) {
                AnimationEdits.celAt(animation, frame)?.let { cel -> frames[cel.layerId]?.let {
                    Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                        filterQuality = if (page.pixelArt) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Low)
                } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioButton(if (playing) tr("Stop", "停止") else tr("Play", "播放"), { playing = !playing }, enabled = length > 0)
                AnimationCelButtons(animation, ::tr) { command -> runTimelineCelCommand(onEdit, folderId, command, names, onSelectCel) }
                onTimesheet?.let { StudioButton(tr("Timesheet", "摄影表"), it) }
                val total = if (staged) length else animation.totalFrames
                val seconds = String.format(java.util.Locale.ROOT, "%.1f", total / (if (staged) rate else animation.frameRate).toFloat())
                StudioNote(tr("$total frames · $seconds s", "$total 帧 · $seconds 秒"))
            }
            // The playhead, numbered from 1; keyframes are set here.
            if (length > 1) StudioSliderRow(tr("Frame", "帧"), frame + 1f, 1f..length.toFloat(), { frame = it.toInt() - 1 }, decimals = 0)
            // Pixel art: loops made from the shown cel, and frames cut from a sprite sheet.
            if (page.pixelArt) {
                StudioSection(tr("Motion", "动作"))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        app.inkloom.pixel.MotionHelpers.Kind.BOB to tr("Bob", "上下浮动"),
                        app.inkloom.pixel.MotionHelpers.Kind.BREATHE to tr("Breathe", "呼吸"),
                        app.inkloom.pixel.MotionHelpers.Kind.SHAKE to tr("Shake", "抖动"),
                        app.inkloom.pixel.MotionHelpers.Kind.SQUASH to tr("Squash & stretch", "挤压拉伸"),
                        app.inkloom.pixel.MotionHelpers.Kind.DRIFT to tr("Drift", "平移"),
                        app.inkloom.pixel.MotionHelpers.Kind.BOIL to tr("Boil", "线条抖动"),
                    ).forEach { (kind, label) ->
                        StudioButton(label, { runPrepared { current -> app.inkloom.document.AnimationGenerate.motion(assets, current, folderId, kind, label) } },
                            enabled = page.layers.firstOrNull { it.id == animation.current }?.rasterTileSurface != null)
                    }
                    // Cycles the colours of the active colour set through the shown cel.
                    StudioButton(tr("Color cycle", "颜色循环"), {
                        val ramp = app.inkloom.settings.ColorSetLibraryStore(context).load().activeSet?.swatches.orEmpty().map { it.color }
                        runPrepared { current -> app.inkloom.document.AnimationGenerate.colorCycle(assets, current, folderId, ramp, tr("Cycle", "循环")) }
                    }, enabled = page.layers.firstOrNull { it.id == animation.current }?.rasterTileSurface != null)
                    StudioButton(tr("Import sprite sheet…", "导入精灵图…"), { sheetPicker.launch(arrayOf("image/*")) })
                }
            }
            // Tags: named runs of cels. The chosen one is what the preview and exports play.
            StudioSection(tr("Tags", "标签"))
            fun tags(change: (List<app.inkloom.document.AnimationTag>) -> List<app.inkloom.document.AnimationTag>) =
                onEdit { current -> AnimationEdits.update(current, folderId) { folder -> change(folder.tags).let { next ->
                    folder.copy(tags = next, playTag = folder.playTag?.takeIf { name -> next.any { it.name == name } }) } } }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioFilterChip(animation.playTag == null, { onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(playTag = null) } } },
                    label = { Text(tr("All", "全部")) })
                animation.tags.forEach { tag ->
                    StudioFilterChip(animation.activeTag == tag, { onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(playTag = tag.name) } } },
                        label = { Text(tag.name) })
                }
                StudioButton(tr("New tag", "新建标签"), {
                    val at = animation.cels.indexOfFirst { it.layerId == animation.current }.coerceAtLeast(0)
                    tags { list -> list + app.inkloom.document.AnimationTag(generateSequence(1) { it + 1 }.map { tr("Tag $it", "标签 $it") }.first { n -> list.none { it.name == n } }, at, at) }
                }, enabled = animation.cels.isNotEmpty())
            }
            animation.tags.forEachIndexed { index, tag ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tag.name, Modifier.weight(1f), fontSize = 13.sp)
                    val last = animation.cels.size
                    fun set(from: Int = tag.from, to: Int = tag.to, order: app.inkloom.document.AnimationPlayOrder = tag.playOrder) =
                        tags { list -> list.mapIndexed { i, t -> if (i == index) t.copy(from = from.coerceIn(0, last - 1), to = to.coerceIn(from.coerceIn(0, last - 1), last - 1), playOrder = order) else t } }
                    // Cel numbers from 1, as the timeline shows them.
                    StudioButton("−", { set(from = tag.from - 1) }); Text("${tag.from + 1}", fontSize = 13.sp); StudioButton("+", { set(from = tag.from + 1, to = maxOf(tag.to, tag.from + 1)) })
                    Text("–", fontSize = 13.sp)
                    StudioButton("−", { set(to = tag.to - 1) }); Text("${tag.to + 1}", fontSize = 13.sp); StudioButton("+", { set(to = tag.to + 1) })
                    StudioButton(listOf("→", "←", "↔")[tag.playOrder.ordinal], { set(order = app.inkloom.document.AnimationPlayOrder.entries[(tag.playOrder.ordinal + 1) % 3]) })
                    StudioButton("×", { tags { list -> list.filterIndexed { i, _ -> i != index } } })
                }
            }
            StudioSegmented(listOf(tr("Forward", "正放"), tr("Reverse", "倒放"), tr("Ping-pong", "往返")), animation.playOrder.ordinal,
                { order -> onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(playOrder = app.inkloom.document.AnimationPlayOrder.entries[order]) } } })
            if (wholePage) {
                fun timeline(change: (PageTimeline) -> PageTimeline) = onEdit { current ->
                    current.copy(timeline = change(current.timeline ?: PageTimeline(AnimationClock.frameRate(current, clip), AnimationClock.length(current, clip).coerceAtLeast(1))))
                }
                StudioSliderRow(tr("Frame rate", "帧率"), rate.toFloat(), 1f..60f, { v -> timeline { it.copy(frameRate = v.toInt().coerceIn(1, 60)) } }, unit = "fps", decimals = 0)
            } else StudioSliderRow(tr("Frame rate", "帧率"), animation.frameRate.toFloat(), 1f..60f, { rate ->
                onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(frameRate = rate.toInt().coerceIn(1, 60)) } } }, unit = "fps", decimals = 0)
            // The page clock's length: how long the whole page and keyframed motion run.
            if (staged) StudioSliderRow(tr("Length", "长度"), (page.timeline?.frames ?: length).toFloat(), 1f..PageTimelineMaxFrames, { v -> onEdit { current ->
                current.copy(timeline = (current.timeline ?: PageTimeline(AnimationClock.frameRate(current, AnimationClock.WHOLE_PAGE))).copy(frames = v.toInt().coerceAtLeast(1)))
            } }, decimals = 0)
            // CSP Timeline › Enable onion skin: neighbouring cels show faintly while you draw.
            val skin = animation.onionSkin
            fun onion(change: (app.inkloom.document.OnionSkin?) -> app.inkloom.document.OnionSkin?) =
                onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(onionSkin = change(it.onionSkin)) } }
            StudioCheckRow(tr("Onion skin", "洋葱皮"), skin != null, { on -> onion { if (on) it ?: app.inkloom.document.OnionSkin() else null } })
            if (skin != null) {
                val most = app.inkloom.document.OnionSkin.MAX_CELS.toFloat()
                StudioSliderRow(tr("Cels before", "之前的赛璐"), skin.before.toFloat(), 0f..most, { v -> onion { it?.copy(before = v.toInt()) } }, decimals = 0)
                StudioSliderRow(tr("Cels after", "之后的赛璐"), skin.after.toFloat(), 0f..most, { v -> onion { it?.copy(after = v.toInt()) } }, decimals = 0)
                StudioSliderRow(tr("Onion skin opacity", "洋葱皮不透明度"), skin.opacity * 100f, 5f..100f, { v -> onion { it?.copy(opacity = v / 100f) } }, unit = "%", decimals = 0)
                OnionSkinColors(skin, ::tr) { next -> onion { next } }
            }
            // CSP's light table: chosen drawings stay faintly under every cel.
            AnimationLightTableSection(page, folderId, animation, ::tr, onEdit)
            StudioSection(tr("Cels", "赛璐"))
            animation.cels.forEachIndexed { index, cel ->
                val layer = page.layers.firstOrNull { it.id == cel.layerId } ?: return@forEachIndexed
                val current = cel.layerId == animation.current
                val linked = animation.cels.count { it.layerId == cel.layerId } > 1
                Row(Modifier.fillMaxWidth().background(if (current) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                    .clickable { onEdit { AnimationEdits.show(it, folderId, cel.layerId) }; onSelectCel(cel.layerId) }.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // A linked cel: the same drawing in more than one place.
                    if (linked) androidx.compose.material3.Icon(InkloomIcons.Link, tr("Linked cel", "链接赛璐"), Modifier.size(16.dp))
                    Text(layer.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    StudioButton("−", { onEdit { AnimationEdits.setFramesAt(it, folderId, index, cel.frames - 1) } }, enabled = cel.frames > 1)
                    Text("${cel.frames}", Modifier.width(28.dp), style = MaterialTheme.typography.bodySmall)
                    StudioButton("+", { onEdit { AnimationEdits.setFramesAt(it, folderId, index, cel.frames + 1) } })
                    StudioButton("↑", { onEdit { AnimationEdits.moveAt(it, folderId, index, -1) } })
                    StudioButton("↓", { onEdit { AnimationEdits.moveAt(it, folderId, index, 1) } })
                    androidx.compose.material3.IconButton({ onEdit { AnimationEdits.linkAt(it, folderId, index) } }, Modifier.size(32.dp)) {
                        androidx.compose.material3.Icon(InkloomIcons.Copy, tr("Linked copy", "链接副本"), Modifier.size(16.dp))
                    }
                    LightTablePinButton(cel.layerId in animation.lightTable.layerIds, ::tr) {
                        onEdit { app.inkloom.document.AnimationLightTable.toggle(it, folderId, cel.layerId) }
                    }
                    StudioButton("×", { onEdit { AnimationEdits.removeAt(it, folderId, index) } })
                }
            }
            // CSP's keyframes for the folder or the selected layer, and the 2D camera.
            val keyTargets = listOfNotNull(folder, selectedLayerId?.takeIf { it != folderId }?.let { id -> page.layers.firstOrNull { it.id == id } })
            LayerKeyframeSection(page, keyTargets, frame, ::tr, onEdit) { frame = it }
            CameraKeyframeSection(page, frame, ::tr, onEdit) { frame = it }
            // CSP File › Export animation › Animated GIF: the page with each cel in turn, looping.
            StudioSection(tr("Export", "导出"))
            // Pixel art exports at whole multiples of its size; drawings at a width in pixels.
            val nativeWidth = app.inkloom.document.PageCropTransform.visibleWidth(page).toInt().coerceAtLeast(1)
            val choices = if (page.pixelArt) PixelExportScales.map { nativeWidth * it }.filter { it <= 2048 } else listOf(480, 720, 1080)
            var gifWidth by remember { mutableIntStateOf(choices.getOrElse(if (page.pixelArt) 2 else 1) { choices.last() }) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                choices.forEach { w ->
                    StudioFilterChip(selected = gifWidth == w, onClick = { gifWidth = w },
                        label = { Text(if (page.pixelArt) "${w / nativeWidth}×" else "$w px") })
                }
            }
            val any = length > 0
            val name = if (wholePage) page.title.ifBlank { folder.name } else folder.name
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton("GIF", { export(clip, gifWidth, name, app.inkloom.document.AnimationExportFormat.GIF) }, enabled = any)
                StudioButton("APNG", { export(clip, gifWidth, name, app.inkloom.document.AnimationExportFormat.APNG) }, enabled = any)
                StudioButton(tr("Sprite sheet", "精灵图"), { export(clip, gifWidth, name, app.inkloom.document.AnimationExportFormat.SHEET) }, enabled = any)
                StudioButton("MP4", { export(clip, gifWidth, name, app.inkloom.document.AnimationExportFormat.MP4) }, enabled = any)
                StudioButton(tr("PNG sequence", "PNG 序列"), { export(clip, gifWidth, name, app.inkloom.document.AnimationExportFormat.PNG_SEQUENCE) }, enabled = any)
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}

private const val PageTimelineMaxFrames = 600f

/** Starts exporting an animation folder (or [AnimationClock.WHOLE_PAGE]) at a width; provided by the app shell, which owns the file pickers. */
internal val LocalAnimationExport = androidx.compose.runtime.staticCompositionLocalOf<(folderId: String, width: Int, name: String, format: app.inkloom.document.AnimationExportFormat) -> Unit> { { _, _, _, _ -> } }

/** The animation folder that [layerId] is, or lies in. */
internal fun activeAnimationFolder(layers: List<app.inkloom.document.InkLayer>, layerId: String): app.inkloom.document.InkLayer? {
    var layer = layers.firstOrNull { it.id == layerId }
    while (layer != null) {
        if (layer.animation != null) return layer
        layer = layer.parentId?.let { id -> layers.firstOrNull { it.id == id } }
    }
    return null
}
