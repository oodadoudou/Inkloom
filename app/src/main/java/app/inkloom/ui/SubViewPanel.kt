package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import app.inkloom.document.ReferenceImage
import app.inkloom.document.ReferenceImageStore
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * CSP's Sub view: reference pictures beside the canvas, kept by the app and never part of a
 * notebook. Step through them, look closer, turn and flip them, and pick the drawing colour from
 * them; a picture on the clipboard can be brought in.
 */
@Composable
internal fun SubViewPanel(language: UiLanguage, onPickColor: (Int) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { ReferenceImageStore(context.filesDir) }
    var images by remember { mutableStateOf(store.list()) }
    var index by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    val bridge = LocalEditorBridge.current
    val image = images.getOrNull(index.coerceIn(0, (images.size - 1).coerceAtLeast(0)))
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val failures = withContext(Dispatchers.IO) {
                uris.count { uri ->
                    runCatching {
                        val name = uri.lastPathSegment.orEmpty().substringAfterLast('/').substringBeforeLast('.').ifBlank { "Image" }
                        val extension = context.contentResolver.getType(uri)?.substringAfter('/') ?: "img"
                        context.contentResolver.openInputStream(uri)!!.use { store.add(name, extension, it) }
                    }.isFailure
                }
            }
            val before = images.size
            images = store.list()
            if (images.size > before) index = before
            message = if (failures > 0) tr("$failures image(s) could not be added.", "有 $failures 张图片无法添加。") else null
        }
    }
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ index = (index - 1).mod(images.size.coerceAtLeast(1)) }, Modifier.size(32.dp), enabled = images.size > 1) {
                Icon(InkloomIcons.ChevronLeft, tr("Previous image", "上一张"))
            }
            // CSP's image list pop-up: the shown picture's name opens every picture's thumbnail.
            if (image == null) Text(tr("No images", "没有图片"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            else StudioDropdownField("${image.name} · ${index + 1}/${images.size}", listOpen, { listOpen = it }, Modifier.weight(1f)) {
                SubViewImageItems(images, store, index) { listOpen = false; index = it }
            }
            IconButton({ index = (index + 1).mod(images.size.coerceAtLeast(1)) }, Modifier.size(32.dp), enabled = images.size > 1) {
                Icon(InkloomIcons.ChevronRight, tr("Next image", "下一张"))
            }
            IconButton({ importer.launch(arrayOf("image/*")) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Image, tr("Import images", "导入图片")) }
            IconButton({
                // CSP's Import from clipboard: the picture on the clipboard joins the list.
                val manager = context.getSystemService(android.content.ClipboardManager::class.java)
                val uri = manager?.primaryClip?.takeIf { manager.primaryClipDescription?.hasMimeType("image/*") == true }?.getItemAt(0)?.uri
                if (uri == null) message = tr("The clipboard has no image.", "剪贴板中没有图片。")
                else scope.launch {
                    val added = withContext(Dispatchers.IO) {
                        runCatching {
                            val extension = context.contentResolver.getType(uri)?.substringAfter('/') ?: "png"
                            context.contentResolver.openInputStream(uri)!!.use { store.add(tr("Clipboard", "剪贴板"), extension, it) }
                        }.isSuccess
                    }
                    if (added) { images = store.list(); index = images.lastIndex }
                    message = if (added) null else tr("The clipboard image could not be added.", "无法添加剪贴板中的图片。")
                }
            }, Modifier.size(32.dp)) { Icon(InkloomIcons.Clipboard, tr("Import from clipboard", "从剪贴板导入")) }
            IconButton({ image?.let { images = store.remove(it.id); index = index.coerceAtMost((images.size - 1).coerceAtLeast(0)) } },
                Modifier.size(32.dp), enabled = image != null) { Icon(InkloomIcons.Trash, tr("Remove image", "移除图片")) }
        }
        if (image == null) {
            StudioButton(tr("Import images…", "导入图片…"), { importer.launch(arrayOf("image/*")) })
        } else ReferenceViewer(image, store, language, onPickColor, Modifier.weight(1f),
            // CSP's Open the image on the canvas: the picture becomes a canvas of its own.
            onOpen = bridge?.let { b -> { b.shell.openImage(android.net.Uri.fromFile(store.file(image)), image.name + "." + image.file.substringAfterLast('.', "png")) } })
        message?.let { StudioNote(it) }
    }
}

@Composable
private fun ReferenceViewer(image: ReferenceImage, store: ReferenceImageStore, language: UiLanguage, onPickColor: (Int) -> Unit, modifier: Modifier,
                            onOpen: (() -> Unit)?) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var bitmap by remember(image.id) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(image.id) { mutableStateOf(false) }
    LaunchedEffect(image.id) {
        bitmap = withContext(Dispatchers.IO) { runCatching { decodeReference(store, image) }.getOrNull() }
        failed = bitmap == null
    }
    var zoom by remember(image.id) { mutableFloatStateOf(1f) }
    var pan by remember(image.id) { mutableStateOf(Offset.Zero) }
    var flipped by remember(image.id) { mutableStateOf(false) }
    var flippedVertically by remember(image.id) { mutableStateOf(false) }
    var rotation by remember(image.id) { mutableFloatStateOf(0f) }
    // CSP's "Switch to eyedropper automatically": on, the pen over the picture picks; off, it pans.
    var picking by rememberSaveable { mutableStateOf(true) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val current by rememberUpdatedState(bitmap)
    val pickColor by rememberUpdatedState(onPickColor)
    val pick: (Offset, IntSize) -> Unit = pick@{ at, size ->
        val source = current ?: return@pick
        val (px, py) = SubViewGeometry.imagePoint(at.x, at.y, size.width.toFloat(), size.height.toFloat(), source.width, source.height,
            zoom, pan.x, pan.y, rotation, flipped, flippedVertically) ?: return@pick
        val color = source[px, py]
        if (color ushr 24 == 0) return@pick
        picked = color or (0xFF shl 24)
        pickColor(color or (0xFF shl 24))
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(app.inkloom.ui.theme.Workspace)
            .semantics { contentDescription = tr("Sub view image", "子视图图片"); stateDescription = if (picking) tr("Eyedropper", "取色") else "" }
            // Over the picture the pen shows what it will do: pick, or move the picture.
            .pointerHoverIcon(if (picking) PointerIcon.Crosshair else PointerIcon.Hand)
            .pointerInput(image.id, picking) {
                // One pointer picks (eyedropper on) or pans; two pinch and pan whichever it is.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (picking) pick(down.position, size)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(SUB_VIEW_MIN_ZOOM, SUB_VIEW_MAX_ZOOM)
                            pan += event.calculatePan()
                        } else pressed.firstOrNull()?.let { change -> if (picking) pick(change.position, size) else pan += change.positionChange() }
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }) {
            bitmap?.let { source ->
                Canvas(Modifier.fillMaxSize()) {
                    val fit = minOf(size.width / source.width, size.height / source.height)
                    withTransform({
                        translate(size.width / 2f + pan.x, size.height / 2f + pan.y)
                        rotate(rotation, Offset.Zero)
                        scale(if (flipped) -fit * zoom else fit * zoom, if (flippedVertically) -fit * zoom else fit * zoom, Offset.Zero)
                    }) {
                        drawImage(source.asImageBitmap(), dstOffset = IntOffset(-source.width / 2, -source.height / 2), dstSize = IntSize(source.width, source.height))
                    }
                }
            }
            if (failed) StudioNote(tr("This image could not be opened.", "无法打开此图片。"), Modifier.align(Alignment.Center))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            val on = MaterialTheme.colorScheme.primary
            val off = MaterialTheme.colorScheme.onSurface
            IconButton({ picking = !picking }, Modifier.size(32.dp)) {
                Icon(InkloomIcons.Eyedropper, tr("Switch to eyedropper automatically", "自动切换为吸管"), tint = if (picking) on else off)
            }
            picked?.let { Box(Modifier.size(16.dp).background(Color(it))) }
            IconButton({ zoom = 1f; pan = Offset.Zero }, Modifier.size(32.dp)) { Icon(InkloomIcons.Target, tr("Fit", "适合")) }
            IconButton({ rotation = SubViewGeometry.turned(rotation, -1) }, Modifier.size(32.dp)) {
                Icon(InkloomIcons.Rotate, tr("Rotate left", "向左旋转"), Modifier.graphicsLayer(scaleX = -1f))
            }
            IconButton({ rotation = SubViewGeometry.turned(rotation, 1) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Rotate, tr("Rotate right", "向右旋转")) }
            IconButton({ rotation = 0f }, Modifier.size(32.dp), enabled = rotation != 0f) { Icon(InkloomIcons.Reset, tr("Reset rotation", "重置旋转")) }
            IconButton({ flipped = !flipped }, Modifier.size(32.dp)) {
                Icon(InkloomIcons.Flip, tr("Flip horizontally", "左右翻转"), tint = if (flipped) on else off)
            }
            IconButton({ flippedVertically = !flippedVertically }, Modifier.size(32.dp)) {
                Icon(InkloomIcons.FlipVertical, tr("Flip vertically", "上下翻转"), tint = if (flippedVertically) on else off)
            }
            onOpen?.let { IconButton(it, Modifier.size(32.dp)) { Icon(InkloomIcons.External, tr("Open the image on the canvas", "在画布上打开图像")) } }
        }
        // CSP's Sub view zoom and rotation sliders, each with its typed value.
        SubViewZoomRow(tr("Zoom", "缩放"), zoom) { zoom = it.coerceIn(SUB_VIEW_MIN_ZOOM, SUB_VIEW_MAX_ZOOM) }
        StudioSliderRow(tr("Rotate", "旋转"), rotation, -180f..180f, { rotation = it }, unit = "°", labelWidth = 52.dp)
    }
}

/**
 * The Sub view's picture as shown: fitted to the view, zoomed and panned from its centre, flipped
 * either way, then turned. CSP turns it in 5° steps.
 */
internal object SubViewGeometry {
    const val ROTATION_STEP = 5f

    /** [degrees] after [steps] turns (negative to the left), kept within -180..180. */
    fun turned(degrees: Float, steps: Int): Float = ((degrees + steps * ROTATION_STEP) % 360f + 540f) % 360f - 180f

    /** The picture's pixel under the view point ([x], [y]), or null when the point is off the picture. */
    fun imagePoint(x: Float, y: Float, viewWidth: Float, viewHeight: Float, imageWidth: Int, imageHeight: Int,
                   zoom: Float, panX: Float, panY: Float, rotation: Float, flipped: Boolean, flippedVertically: Boolean): Pair<Int, Int>? {
        if (imageWidth <= 0 || imageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) return null
        val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight) * zoom
        if (!(scale > 0f)) return null
        // Undo the view in reverse: the pan from the centre, the turn, the fitted scale, then the flips.
        val dx = x - viewWidth / 2f - panX
        val dy = y - viewHeight / 2f - panY
        val radians = Math.toRadians(-rotation.toDouble())
        val cos = kotlin.math.cos(radians).toFloat()
        val sin = kotlin.math.sin(radians).toFloat()
        var px = (dx * cos - dy * sin) / scale
        var py = (dx * sin + dy * cos) / scale
        if (flipped) px = -px
        if (flippedVertically) py = -py
        val column = kotlin.math.floor(px + imageWidth / 2f).toInt()
        val row = kotlin.math.floor(py + imageHeight / 2f).toInt()
        return if (column in 0 until imageWidth && row in 0 until imageHeight) column to row else null
    }
}

/** A software bitmap no larger than 2048 px on its longest side, so colours can be read back. */
private fun decodeReference(store: ReferenceImageStore, image: ReferenceImage): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(store.file(image))) { decoder, info, _ ->
        val longest = max(info.size.width, info.size.height)
        if (longest > 2048) decoder.setTargetSize(info.size.width * 2048 / longest, info.size.height * 2048 / longest)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
