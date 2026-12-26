package app.inkloom.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.ViewportGeometry
import app.inkloom.document.ViewportState
import app.inkloom.document.ViewportTransform
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.delay
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt

/** What the navigator shows: the page, how it sits in the window, and the sizes that relate the two. */
internal class NavigatorTarget(val page: InkPage, val viewport: ViewportState, val viewWidth: Float, val viewHeight: Float,
                               val windowWidth: Float, val windowHeight: Float) {
    val geometry get() = ViewportGeometry(windowWidth, windowHeight, viewWidth, viewHeight)
    /** Zoom as a share of the page's own pixels, as the zoom menu shows it. */
    val pixelPercent get() = viewport.scale * viewWidth / PageCropTransform.visibleWidth(page).coerceAtLeast(1f) * 100f
    /** The view scale at the next step of Preferences > Canvas's Scale list, as View > Zoom in / out step; null before the page has a size. */
    fun steppedScale(preferences: app.inkloom.settings.CanvasPreferences, zoomIn: Boolean): Float? =
        pixelPercent.takeIf { it.isFinite() && it > 0f }?.let { current -> viewport.scale * preferences.nextScale(current, zoomIn) / current }
}

/**
 * Navigator: the page in miniature with a frame round the part in the window. Tap or drag
 * in it to move there; zoom, rotate, flip the view, fit the page or show actual size below.
 */
@Composable
internal fun NavigatorPanel(target: NavigatorTarget?, assets: DocumentAssetService, language: UiLanguage,
                            onViewport: (ViewportState) -> Unit, onFit: () -> Unit, onActualSize: () -> Unit,
                            /** Wrap drawing is on: the preview repeats the picture 3 × 3 to show the seams. */
                            wrapPreview: Boolean = false, onToggleFlip: () -> Unit = {}, onToggleMirror: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    if (target == null) return
    var thumbnail by remember(target.page.id) { mutableStateOf<Bitmap?>(null) }
    // An infinite page shows its drawing (page pixels); null: the whole page.
    var area by remember(target.page.id) { mutableStateOf<app.inkloom.engine.v5.surface.PixelRect?>(null) }
    LaunchedEffect(target.page) {
        // Pages change with every committed stroke; wait for a pause before re-rendering.
        if (thumbnail != null) delay(400)
        // Pixel art renders at its own size and is shown without smoothing.
        val width = if (target.page.pixelArt) app.inkloom.document.PageCropTransform.visibleWidth(target.page).toInt().coerceIn(1, 1024) else 360
        PagePreviews.draw { runCatching {
            val shown = assets.previewArea(target.page, NAVIGATOR_MARGIN)
            assets.renderPagePreview(app.inkloom.document.InfiniteCanvas.forOutput(target.page, shown), width) to shown
        }.getOrNull() }?.let { (bitmap, shown) -> thumbnail = bitmap; area = shown }
    }
    /** The navigator's fit: page-box units to preview pixels, and the preview position of the box's origin. */
    fun fit(width: Float, height: Float, t: NavigatorTarget): Pair<Float, Offset> {
        val shown = area?.takeIf { t.page.infinite }
        if (shown == null) return navigatorFit(width, height, t.viewWidth, t.viewHeight)
        val k = t.viewWidth / t.page.width.coerceAtLeast(1f)
        val (scale, offset) = navigatorFit(width, height, shown.width * k, shown.height * k)
        return scale to Offset(offset.x - shown.left * k * scale, offset.y - shown.top * k * scale)
    }
    val current by rememberUpdatedState(target)
    val moveViewport by rememberUpdatedState(onViewport)
    val bridge = LocalEditorBridge.current
    val frame = app.inkloom.ui.theme.Accent
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp).clipToBounds().background(app.inkloom.ui.theme.Workspace)
            .semantics { contentDescription = tr("Navigator preview", "导航预览"); stateDescription = "${target.pixelPercent.roundToInt()}%" }) {
            Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                fun moveTo(point: Offset) {
                    val t = current
                    val (scale, offset) = fit(size.width.toFloat(), size.height.toFloat(), t)
                    moveViewport(ViewportTransform.centerOn(t.viewport, (point.x - offset.x) / scale, (point.y - offset.y) / scale, t.viewWidth, t.viewHeight, t.geometry))
                }
                detectTapGestures { moveTo(it) }
            }.pointerInput(Unit) {
                // A three-finger tap on the Navigator resets the display.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var most = 1
                    val start = System.currentTimeMillis()
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        most = maxOf(most, event.changes.count { it.pressed })
                    } while (event.changes.any { it.pressed })
                    if (most == 3 && System.currentTimeMillis() - start < THREE_FINGER_TAP_MS)
                        bridge?.commandHost?.registry?.run(app.inkloom.settings.CommandCatalog.RESET_DISPLAY)
                }
            }.pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val t = current
                    val (scale, offset) = fit(size.width.toFloat(), size.height.toFloat(), t)
                    moveViewport(ViewportTransform.centerOn(t.viewport, (change.position.x - offset.x) / scale, (change.position.y - offset.y) / scale, t.viewWidth, t.viewHeight, t.geometry))
                }
            }) {
                val (scale, offset) = fit(size.width, size.height, target)
                // The picture covers the drawing on an infinite page, else the whole page box.
                val k = target.viewWidth / target.page.width.coerceAtLeast(1f)
                val shown = area?.takeIf { target.page.infinite }
                val left = offset.x + (shown?.left ?: 0) * k * scale; val top = offset.y + (shown?.top ?: 0) * k * scale
                val width = ((shown?.width?.times(k) ?: target.viewWidth) * scale).toInt(); val height = ((shown?.height?.times(k) ?: target.viewHeight) * scale).toInt()
                thumbnail?.takeUnless { it.isRecycled }?.let {
                    drawImage(it.asImageBitmap(), dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(width, height),
                        filterQuality = if (target.page.pixelArt) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Low)
                } ?: drawRect(Color.White, Offset(left, top), androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat()))
                val outline = ViewportTransform.visibleOutline(target.viewport, target.windowWidth, target.windowHeight, target.viewWidth, target.viewHeight)
                val path = Path().apply {
                    moveTo(offset.x + outline[0] * scale, offset.y + outline[1] * scale)
                    for (i in 1 until 4) lineTo(offset.x + outline[2 * i] * scale, offset.y + outline[2 * i + 1] * scale)
                    close()
                }
                drawPath(path, frame, style = Stroke(2.dp.toPx()))
            }
        }
        // Pixel art at real pixel sizes, 1× and 2× screen pixels, as it will look in a game.
        if (target.page.pixelArt) thumbnail?.takeUnless { it.isRecycled }?.let { art ->
            val density = androidx.compose.ui.platform.LocalDensity.current.density
            // Wide or tall pixels show stretched here too.
            val ax = if (target.page.pixelAspect >= 2f) 2 else 1; val ay = if (target.page.pixelAspect <= .5f) 2 else 1
            val cellW = art.width * ax; val cellH = art.height * ay
            val tall = if (wrapPreview) minOf(cellH * 3, 384) else minOf(cellH * 2, 256)
            Canvas(Modifier.fillMaxWidth().height((tall / density).dp).clipToBounds()
                .semantics { contentDescription = if (wrapPreview) tr("Tile preview", "平铺预览") else tr("Actual size preview", "实际像素预览") }) {
                fun draw(left: Int, top: Int, scale: Int) = drawImage(art.asImageBitmap(), dstOffset = IntOffset(left, top),
                    dstSize = IntSize(cellW * scale, cellH * scale), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
                if (wrapPreview) {
                    // The picture repeated 3 × 3 at 1×: seams between tiles show at once.
                    for (row in 0 until 3) for (column in 0 until 3) draw(column * cellW, row * cellH, 1)
                } else {
                    draw(0, 0, 1)
                    draw(cellW + 12, 0, 2)
                }
            }
        }
        NavigatorZoomRow(target, language) { scale ->
            onViewport(ViewportTransform.zoomAroundScreen(target.viewport, scale / target.viewport.scale.coerceAtLeast(.0001f), 0f, 0f, geometry = target.geometry))
        }
        StudioSliderRow(tr("Rotation", "旋转"), target.viewport.rotationDegrees, -180f..180f, {
            onViewport(ViewportTransform.rotateBy(target.viewport, it - target.viewport.rotationDegrees, target.geometry))
        }, unit = "°", decimals = 0, labelWidth = 64.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioButton(tr("Fit", "适合"), onFit)
            StudioButton("100%", onActualSize)
            StudioButton(tr("Reset rotation", "重置旋转"), { onViewport(ViewportTransform.resetRotation(target.viewport, target.geometry)) },
                enabled = target.viewport.rotationDegrees != 0f)
            IconButton(onToggleMirror, Modifier.size(36.dp)) {
                Icon(InkloomIcons.Flip, tr("Flip view horizontally", "左右翻转视图"),
                    tint = if (target.viewport.mirrored) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onToggleFlip, Modifier.size(36.dp)) {
                Icon(InkloomIcons.FlipVertical, tr("Flip view vertically", "上下翻转视图"),
                    tint = if (target.viewport.flippedVertically) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Page pixels of paper kept round an infinite page's drawing in the navigator. */
private const val NAVIGATOR_MARGIN = 256

/** Zoom on a logarithmic slider, labelled in page pixels, with step buttons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NavigatorZoomRow(target: NavigatorTarget, language: UiLanguage, onScale: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val low = ln(ViewportTransform.MINIMUM_SCALE); val high = ln(ViewportTransform.MAXIMUM_SCALE)
    // The buttons step through Preferences > Canvas's Scale list, as View > Zoom in / out do.
    val preferences = LocalCanvasPreferences.current
    fun step(zoomIn: Boolean) = target.steppedScale(preferences, zoomIn)
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ step(false)?.let(onScale) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Minus, language.text("Zoom out", "缩小")) }
        Slider(ln(target.viewport.scale.coerceIn(ViewportTransform.MINIMUM_SCALE, ViewportTransform.MAXIMUM_SCALE)), { onScale(exp(it)) },
            Modifier.weight(1f).height(28.dp).semantics { contentDescription = language.text("Zoom", "缩放") }, valueRange = low..high,
            thumb = { Box(Modifier.size(14.dp).background(colors.onSurface, CircleShape)) },
            track = { state -> SliderDefaults.Track(state, Modifier.height(2.dp),
                colors = SliderDefaults.colors(activeTrackColor = colors.onSurface, inactiveTrackColor = colors.outline)) })
        IconButton({ step(true)?.let(onScale) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Plus, language.text("Zoom in", "放大")) }
        Text("${target.pixelPercent.roundToInt()}%", Modifier.width(48.dp), style = MaterialTheme.typography.bodySmall)
    }
}

/** Scale and offset that fit the page View into a box of [width] × [height]. */
internal fun navigatorFit(width: Float, height: Float, viewWidth: Float, viewHeight: Float): Pair<Float, Offset> {
    val scale = minOf(width / viewWidth.coerceAtLeast(1f), height / viewHeight.coerceAtLeast(1f)) * .92f
    return scale to Offset((width - viewWidth * scale) / 2f, (height - viewHeight * scale) / 2f)
}

/** How long a three-finger tap on the Navigator may last. */
private const val THREE_FINGER_TAP_MS = 400L
