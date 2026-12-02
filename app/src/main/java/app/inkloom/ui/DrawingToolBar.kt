package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import kotlin.math.roundToInt

/** The drawing tools (pen to decoration, eraser, blend), which carry the side size and opacity sliders. */
internal val DrawingSliderTools: Set<EditorTool> = BrushToolKind.entries.map { it.engineTool }.toSet()

/** Where the slider bar may sit in an area [areaWidth] × [areaHeight] dp, as an offset from the middle of the left edge. */
internal object DrawingToolBarPlacement {
    const val MARGIN_DP = 8f

    fun bounded(x: Float, y: Float, areaWidth: Float, areaHeight: Float, barWidth: Float, barHeight: Float): Pair<Float, Float> {
        val maxX = (areaWidth - barWidth - MARGIN_DP * 2f).coerceAtLeast(0f)
        val maxY = ((areaHeight - barHeight) / 2f - MARGIN_DP).coerceAtLeast(0f)
        return x.coerceIn(0f, maxX) to y.coerceIn(-maxY, maxY)
    }

    /** Short areas (a phone on its side) lay the two sliders side by side. */
    fun sideBySide(areaHeight: Float): Boolean = areaHeight < 330f
}

/**
 * Procreate's side sliders for the drawing tools, kept by request over Clip Studio Paint's bar-less canvas:
 * brush size above opacity. Holding a slider still before letting go saves that value on it; a later touch
 * near a saved value takes it. The grip drags the bar; View's tool options or Settings hide it.
 */
@Composable
internal fun DrawingToolBar(tool: EditorTool, settings: AppSettings, brushSize: Float, brushOpacity: Float, brushId: String?,
                            onSize: (Float) -> Unit, onOpacity: (Float) -> Unit, onSettingsChange: (AppSettings) -> Unit, locked: Boolean,
                            modifier: Modifier = Modifier) {
    val look = remember(settings.canvasPreferences) { CanvasPreferences.decode(settings.canvasPreferences) }
    if (tool !in DrawingSliderTools || !look.drawingSliders || !settings.showToolOptions || !settings.showToolbar || !settings.contextBar) return
    BoxWithConstraints(modifier) {
        val areaWidth = maxWidth.value; val areaHeight = maxHeight.value
        val density = LocalDensity.current.density
        var barSize by remember { mutableStateOf(IntSize.Zero) }
        var x by remember(look.drawingBarXDp) { mutableFloatStateOf(look.drawingBarXDp) }
        var y by remember(look.drawingBarYDp) { mutableFloatStateOf(look.drawingBarYDp) }
        fun bounded(px: Float, py: Float) = DrawingToolBarPlacement.bounded(px, py, areaWidth, areaHeight, barSize.width / density, barSize.height / density)
        val (shownX, shownY) = if (barSize == IntSize.Zero) x to y else bounded(x, y)
        val owner = "${tool.name}:${brushId ?: "default"}"
        val shape = RoundedCornerShape(12.dp)
        val gripName = tr("Drag toolbar", "拖动工具栏")
        val grip = Modifier.size(36.dp, 18.dp).semantics { contentDescription = gripName }
            .then(if (locked) Modifier else Modifier.pointerInput(areaWidth, areaHeight) {
                detectDragGestures(onDragEnd = {
                    val (bx, by) = bounded(x, y); x = bx; y = by
                    onSettingsChange(settings.copy(canvasPreferences = CanvasPreferences.decode(settings.canvasPreferences).copy(drawingBarXDp = bx, drawingBarYDp = by).encode()))
                }) { change, drag -> change.consume(); bounded(x + drag.x / density, y + drag.y / density).let { (bx, by) -> x = bx; y = by } }
            })
        val sliders = @Composable {
            BrushMasterSlider(
                progress = kotlin.math.sqrt(((brushSize.coerceIn(.5f, 400f) - .5f) / 399.5f).coerceIn(0f, 1f)),
                description = tr("Brush size", "笔刷大小"), gestureOwnerKey = owner, memoryKind = "size",
                display = { p -> val v = .5f + p * p * 399.5f; (if (v < 10f) "%.1f".format(v) else v.toInt().toString()) + " px" },
                onProgress = { onSize(.5f + it * it * 399.5f) },
                onStep = { d -> onSize((brushSize + d).coerceIn(.5f, 400f)) },
            )
            BrushMasterSlider(
                progress = (brushOpacity.coerceIn(.05f, 1f) - .05f) / .95f,
                description = tr("Brush opacity", "笔刷不透明度"), gestureOwnerKey = owner, memoryKind = "opacity",
                display = { "${((.05f + it * .95f) * 100).toInt()}%" },
                onProgress = { onOpacity(.05f + it * .95f) },
                onStep = { d -> onOpacity((brushOpacity + d * .01f).coerceIn(.05f, 1f)) },
            )
        }
        Column(Modifier.align(Alignment.CenterStart).zIndex(3f)
            .offset { IntOffset(((DrawingToolBarPlacement.MARGIN_DP + shownX) * density).roundToInt(), (shownY * density).roundToInt()) }
            .onSizeChanged { barSize = it }
            .shadow(3.dp, shape).clip(shape).background(Paper).border(1.dp, OutlineSoft, shape).padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(grip) {
                drawRoundRect(MutedInk, Offset(size.width * .25f, size.height / 2f - 1f), androidx.compose.ui.geometry.Size(size.width * .5f, 2f),
                    androidx.compose.ui.geometry.CornerRadius(1f))
            }
            if (DrawingToolBarPlacement.sideBySide(areaHeight)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { sliders() }
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { sliders() }
        }
    }
}

/** Settings > Pen buttons: the drawing tools' side sliders on or off. */
internal fun androidx.compose.foundation.lazy.LazyListScope.drawingSliderItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val look = CanvasPreferences.decode(settings.canvasPreferences)
    item {
        SettingSwitch(settings.language.text("Size and opacity sliders", "大小与不透明度滑块"), look.drawingSliders) {
            onChange(settings.copy(canvasPreferences = look.copy(drawingSliders = it).encode()))
        }
    }
}
