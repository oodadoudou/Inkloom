package app.inkloom.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import app.inkloom.color.ColorTriangle
import app.inkloom.color.EvenLightnessField
import app.inkloom.color.OkLch
import app.inkloom.engine.v5.diagnostics.ColorPickerInteractionTrace
import app.inkloom.settings.text
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.theme.*
import kotlin.math.*

internal data class ColorPairControls(val foreground: Int, val background: Int, val secondarySelected: Boolean, val select: (Boolean) -> Unit)

/** What stands inside the hue ring, in the order the shape button steps through them. */
internal enum class WheelShape {
    /** HLS: white, the pure hue and black at the corners. */
    TRIANGLE,
    /** HSV: saturation across, value up. */
    SQUARE,
    /** OKLCH: chroma across, lightness up; turning the hue leaves the lightness the eye sees. */
    EVEN_LIGHTNESS;

    val next: WheelShape get() = entries[(ordinal + 1) % entries.size]

    companion object {
        /** The shape saved as [name]; before there were three, [triangle] told the first two apart. */
        fun saved(name: String?, triangle: Boolean): WheelShape = entries.firstOrNull { it.name == name } ?: if (triangle) TRIANGLE else SQUARE
    }
}

/** The wheel, marker and pointer inverse share one model per [WheelShape]. */
@Composable
internal fun ColorWheelPanel(
    color: Int,
    onColorPreview: (Int) -> Unit,
    onColorCommit: (Int) -> Unit,
    onResizeWidth: ((Float) -> Unit)? = null,
    initialDraft: ColorPickerDraft? = null,
    onDraftChange: (ColorPickerDraft) -> Unit = {},
    maximumHeight: Dp = 420.dp,
    colorPair: ColorPairControls? = null,
    onSwapColors: (() -> Unit)? = null,
    language: UiLanguage = UiLanguage.ENGLISH,
    onOpenQuickPicker: (Int) -> Unit = {},
    /** False when the wheel is folded away: only the colour chips and their buttons show. */
    showWheel: Boolean = true,
) {
    SideEffect { ColorPickerInteractionTrace.panelComposition() }
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    val density = LocalDensity.current
    val preferences = remember(context) { context.getSharedPreferences("inkloom_color_palette", Context.MODE_PRIVATE) }
    // A compact column starts on the saturation/value square; a choice the user made is kept everywhere.
    val defaultTriangle = panelMetrics.wheelTriangle
    var shape by remember { mutableStateOf(WheelShape.saved(preferences.getString("wheelShape", null), preferences.getBoolean("wheelHlsTriangle", defaultTriangle))) }
    val triangleMode = shape == WheelShape.TRIANGLE
    val even = shape == WheelShape.EVEN_LIGHTNESS
    var rgbValues by remember { mutableStateOf(preferences.getBoolean("wheelRgbValues", true)) }
    var draft by remember { mutableStateOf(initialDraft ?: ColorPickerDraft.fromColor(color)) }
    var editStart by remember { mutableStateOf<ColorPickerDraft?>(null) }
    val preview by rememberUpdatedState(onColorPreview)
    val commit by rememberUpdatedState(onColorCommit)
    val draftChange by rememberUpdatedState(onDraftChange)
    LaunchedEffect(color) { draft = draft.withColor(color) }
    fun update(next: ColorPickerDraft) {
        val changed = draft.color != next.color
        draft = next; draftChange(next)
        if (changed) { ColorPickerInteractionTrace.previewWrite(); preview(next.color) }
    }
    fun publish(next: ColorPickerDraft) {
        ColorPickerInteractionTrace.workspaceCommit(); commit(next.color)
    }
    val updateLatest by rememberUpdatedState<(ColorPickerDraft) -> Unit>(::update)
    val publishLatest by rememberUpdatedState<(ColorPickerDraft) -> Unit>(::publish)
    // Under a CMYK colour profile preview the wheel shows colours as they print.
    val proof = app.inkloom.color.ColorPreviewProof.active
    fun shown(color: Int) = Color(proof?.proof(color) ?: color)
    val hueColor = shown(AndroidColor.HSVToColor(floatArrayOf(draft.hue, 1f, 1f)))
    val spectrum = remember(proof, even) {
        ColorPickerInteractionTrace.hueRingAllocation()
        if (even) Brush.sweepGradient((0..36).map { shown(EvenLightnessField.ring(it * 10f)) })
        else if (proof == null) Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red))
        else Brush.sweepGradient((0..24).map { shown(AndroidColor.HSVToColor(floatArrayOf(it * 15f, 1f, 1f))) })
    }
    val saturation = remember(hueColor, proof) {
        ColorPickerInteractionTrace.saturationGradientAllocation()
        Brush.horizontalGradient(listOf(shown(AndroidColor.WHITE), hueColor))
    }
    val darkness = remember(proof) { Brush.verticalGradient(listOf(Color.Transparent, shown(AndroidColor.BLACK))) }
    // Hues a quarter of a degree apart look the same: the field is made again only past that.
    val fieldHue = (draft.lch.hue * 4f).roundToInt() / 4f
    val evenField = if (!even) null else remember(fieldHue, proof) {
        val size = if (proof == null) 96 else 32
        android.graphics.Bitmap.createBitmap(EvenLightnessField.pixels(fieldHue, size) { proof?.proof(it) ?: it }, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val evenReach = if (!even) 1f else remember(fieldHue) { EvenLightnessField.reach(fieldHue) }
    val checkerLight = Color(LocalCanvasPreferences.current.checkerColor1.toInt())
    val checkerDark = Color(LocalCanvasPreferences.current.checkerColor2.toInt())
    val vertexPaint = remember { Paint().apply { this.color = Color.White } }
    val ringLabel = tr("Hue ring", "色相环")
    val fieldLabel = if (even) tr("Chroma and lightness field", "彩度和明度区域") else tr("Saturation and brightness field", "饱和度和明度区域")
    val screenDensity = LocalDensity.current
    var panelWidth by remember { mutableStateOf(Dp.Unspecified) }
    val narrow = panelWidth != Dp.Unspecified && panelWidth < PanelMetrics.NarrowWheelWidth
    // Short as well as narrow (a palette stacked under the wheel): the wheel keeps the room and the
    // values stay one tap away on the edit button.
    val valuesLine = narrow && maximumHeight >= SHORT_VALUES_HEIGHT
    Column(Modifier.fillMaxWidth().background(Paper).onSizeChanged { panelWidth = with(screenDensity) { it.width.toDp() } }) {
        var visibleWheelSize by remember { mutableStateOf(IntSize.Zero) }
        val wheelInput = Modifier.onSizeChanged { visibleWheelSize = it }.pointerInput(shape, visibleWheelSize) {
            if (size.width == 0 || size.height == 0) return@pointerInput
            val side = size.height.toFloat()
            val ringCenter = Offset(size.width / 2f, side / 2f)
            val outer = side / 2f - 3.dp.toPx()
            val radius = side * .392f
            val fieldWidth = (radius * if (triangleMode) 1.5f else 1.36f).roundToInt().toFloat()
            val fieldHeight = if (triangleMode) (radius * sqrt(3f)).roundToInt().toFloat() else fieldWidth
            val fieldOrigin = Offset((size.width - fieldWidth) / 2f + if (triangleMode) (radius * .25f).roundToInt() else 0,
                (side - fieldHeight) / 2f)
            val triangle = ColorTriangle(fieldWidth, fieldHeight)
            var hueGesture = false
            pickerGesture({ draft }, { point ->
                hueGesture = (point - ringCenter).getDistance() in outer * .80f..outer + 5.dp.toPx()
                val local = point - fieldOrigin
                hueGesture || if (triangleMode) triangle.distanceTo(local.x, local.y) <= 4.dp.toPx()
                    else local.x in 0f..fieldWidth && local.y in 0f..fieldHeight
            }, { base, point ->
                if (hueGesture) {
                    val relative = point - ringCenter
                    val angle = atan2(relative.y, relative.x) * 180f / PI.toFloat()
                    if (even) base.withLch(hue = angle - EvenLightnessField.RING_TURN)
                    else base.withHsv(hue = ((angle - 210f) % 360f + 360f) % 360f)
                } else {
                    val local = point - fieldOrigin
                    if (triangleMode) {
                        val weights = triangle.weights(local.x, local.y)
                        base.withHsv(saturation = if (weights.value > 0f) weights.saturation else base.saturation, value = weights.value)
                    } else if (even) base.withLch(lightness = 1f - local.y / fieldHeight,
                        chroma = (local.x / fieldWidth).coerceIn(0f, 1f) * EvenLightnessField.reach(base.lch.hue))
                    else base.withHsv(saturation = local.x / fieldWidth, value = 1f - local.y / fieldHeight)
                }
            }, { updateLatest(it) }, { publishLatest(it) })
        }
        if (showWheel) ColorWheelLayout((maximumHeight - if (valuesLine) 62.dp else 42.dp).coerceAtLeast(if (narrow) 72.dp else 132.dp), triangleMode, wheelInput) {
                Canvas(Modifier.semantics { contentDescription = ringLabel }) {
                    val outer = size.minDimension / 2f - 3.dp.toPx()
                    val thickness = outer * .17f
                    rotate(if (even) EvenLightnessField.RING_TURN else 210f) { drawCircle(spectrum, outer - thickness / 2f, style = Stroke(thickness)) }
                    drawCircle(Color(0xff222222), outer, style = Stroke(.75.dp.toPx()))
                    drawCircle(Color(0xff222222), outer - thickness, style = Stroke(.75.dp.toPx()))
                    rotate(if (even) draft.lch.hue + EvenLightnessField.RING_TURN else draft.hue + 210f) {
                        val marker = Offset(center.x + outer - thickness - 1.dp.toPx(), center.y - 3.dp.toPx())
                        drawRect(Color.Black, marker, Size(thickness + 2.dp.toPx(), 6.dp.toPx()))
                        drawRect(Color.White, marker + Offset(1.dp.toPx(), 1.dp.toPx()), Size(thickness, 4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    }
                }
                Canvas(Modifier.semantics { contentDescription = fieldLabel }) {
                    val marker: Offset
                    if (triangleMode) {
                        val points = listOf(Offset.Zero, Offset(size.width, size.height / 2f), Offset(0f, size.height))
                        drawContext.canvas.drawVertices(Vertices(VertexMode.Triangles, points, textureCoordinates = points, colors = listOf(shown(AndroidColor.WHITE), hueColor, shown(AndroidColor.BLACK)), indices = listOf(0, 1, 2)), BlendMode.Modulate, vertexPaint)
                        val outline = Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2f); lineTo(0f, size.height); close() }
                        drawPath(outline, Color(0xff222222), style = Stroke(.8.dp.toPx()))
                        val p = ColorTriangle(size.width, size.height).position(draft.saturation, draft.value)
                        marker = Offset(p.x, p.y)
                    } else if (evenField != null) {
                        // Where the screen has no such colour the field is a checkerboard, as for transparency.
                        val cell = 5.dp.toPx()
                        drawRect(checkerLight)
                        for (y in 0..(size.height / cell).toInt()) for (x in 0..(size.width / cell).toInt()) if ((x + y) % 2 == 0)
                            drawRect(checkerDark, Offset(x * cell, y * cell), Size(minOf(cell, size.width - x * cell), minOf(cell, size.height - y * cell)))
                        drawImage(evenField, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                        drawRect(Color(0xff222222), style = Stroke(.8.dp.toPx()))
                        marker = Offset((draft.lch.chroma / evenReach).coerceIn(0f, 1f) * size.width, (1f - draft.lch.lightness) * size.height)
                    } else {
                        drawRect(saturation); drawRect(darkness)
                        drawRect(Color(0xff222222), style = Stroke(.8.dp.toPx()))
                        marker = Offset(draft.saturation * size.width, (1f - draft.value) * size.height)
                    }
                    drawCircle(Color.Black, 5.dp.toPx(), marker, style = Stroke(2.dp.toPx()))
                    drawCircle(Color.White, 4.dp.toPx(), marker, style = Stroke(1.dp.toPx()))
                }
        }
        // The channel values; beside the swatches when there is room, on their own line under them in a narrow column.
        @Composable fun channelValues(modifier: Modifier) {
            Row(modifier.semantics { contentDescription = tr("Color channel values", "颜色通道数值") }
                .combinedClickable(onClick = { rgbValues = !rgbValues; preferences.edit { putBoolean("wheelRgbValues", rgbValues) } }, onLongClick = { editStart = draft }),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val values = if (rgbValues) listOf("R" to AndroidColor.red(draft.color).toString(), "G" to AndroidColor.green(draft.color).toString(), "B" to AndroidColor.blue(draft.color).toString())
                    else if (even) listOf("L" to "${(draft.lch.lightness * 100).roundToInt()}", "C" to "${(draft.lch.chroma / OkLch.FULL_CHROMA * 100).roundToInt()}", "H" to "${draft.lch.hue.roundToInt()}°")
                    else if (triangleMode) listOf("H" to "${draft.hue.roundToInt()}°", "L" to "${(draft.lightness * 100).roundToInt()}", "S" to "${(draft.hlsSaturation * 100).roundToInt()}")
                    else listOf("H" to "${draft.hue.roundToInt()}°", "S" to "${(draft.saturation * 100).roundToInt()}", "V" to "${(draft.value * 100).roundToInt()}")
                values.forEach { (label, value) -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = MutedInk, fontSize = 10.sp); Spacer(Modifier.width(4.dp)); Text(value, color = Ink, fontSize = 11.sp)
                } }
            }
        }
        Row(Modifier.fillMaxWidth().height(PanelMetrics.ColorChipRowHeight).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val pair = colorPair
            Row(Modifier.width(68.dp).height(32.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (pair != null) {
                    val primary = if (!pair.secondarySelected) draft.color else pair.foreground
                    val secondary = if (pair.secondarySelected) draft.color else pair.background
                    Box(Modifier.size(32.dp).background(Color(primary), RoundedCornerShape(2.dp))
                        .border(if (!pair.secondarySelected) 2.dp else 1.dp, if (!pair.secondarySelected) Ink else MutedInk, RoundedCornerShape(2.dp))
                        .combinedClickable(onClick = { pair.select(false) }, onLongClick = { pair.select(false); onOpenQuickPicker(pair.foreground) })
                        .semantics { contentDescription = tr("Edit primary color", "编辑主色"); selected = !pair.secondarySelected })
                    Box(Modifier.size(32.dp).background(Color(secondary), RoundedCornerShape(2.dp))
                        .border(if (pair.secondarySelected) 2.dp else 1.dp, if (pair.secondarySelected) Ink else MutedInk, RoundedCornerShape(2.dp))
                        .combinedClickable(onClick = { pair.select(true) }, onLongClick = { pair.select(true); onOpenQuickPicker(pair.background) })
                        .semantics { contentDescription = tr("Edit secondary color", "编辑副色"); selected = pair.secondarySelected })
                } else Box(Modifier.size(32.dp).background(Color(draft.color)).border(1.dp, MutedInk)
                    .combinedClickable(onClick = { onOpenQuickPicker(draft.color) }, onLongClick = { onOpenQuickPicker(draft.color) }))
            }
            if (pair != null && onSwapColors != null) IconButton(onClick = onSwapColors, modifier = Modifier.size(32.dp)) {
                Icon(InkloomIcons.Swap, tr("Swap foreground and background colors", "交换前景色和背景色"), Modifier.size(17.dp), tint = Ink)
            }
            if (!narrow) channelValues(Modifier.weight(1f).fillMaxHeight()) else Spacer(Modifier.weight(1f))
            IconButton(onClick = { editStart = draft }, modifier = Modifier.size(28.dp)) {
                Icon(InkloomIcons.Properties, tr("Edit color values", "编辑颜色数值"), Modifier.size(17.dp), tint = MutedInk)
            }
            IconButton(onClick = { shape = shape.next; preferences.edit { putString("wheelShape", shape.name) } }, modifier = Modifier.size(28.dp)) {
                val (icon, label) = when (shape.next) {
                    WheelShape.TRIANGLE -> InkloomIcons.Triangle to tr("Use HLS triangle", "切换 HLS 三角形")
                    WheelShape.SQUARE -> InkloomIcons.Square to tr("Use HSV square", "切换 HSV 方形")
                    WheelShape.EVEN_LIGHTNESS -> InkloomIcons.EvenLightness to tr("Use even-lightness wheel (LCH)", "切换等明度色轮（LCH）")
                }
                Icon(icon, label, Modifier.size(18.dp), tint = MutedInk)
            }
            if (onResizeWidth != null) Box(Modifier.size(20.dp, 30.dp).semantics { contentDescription = tr("Resize color picker", "调整色环大小") }
                .pointerInput(onResizeWidth) { detectDragGestures { change, amount -> change.consume(); onResizeWidth(amount.x / density.density) } }, contentAlignment = Alignment.Center) {
                Icon(InkloomIcons.Grip, null, Modifier.size(14.dp), tint = MutedInk)
            }
        }
        if (valuesLine && showWheel) channelValues(Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 4.dp))
    }
    editStart?.let { original ->
        fun cancel() {
            draft = original
            draftChange(original)
            ColorPickerInteractionTrace.previewWrite()
            preview(original.color)
            editStart = null
        }
        StudioDialog(onDismissRequest = ::cancel, modifier = Modifier.imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            title = { Text(tr("Color values", "颜色数值")) }, text = {
            Column(Modifier.dialogContentWidth(320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rgbValues) {
                    listOf("R" to 16, "G" to 8, "B" to 0).forEach { (label, shift) ->
                        ColorValueInput(label, (draft.color ushr shift and 255).toFloat(), 255f) { value ->
                            update(draft.withColor((draft.color and (255 shl shift).inv()) or (value.roundToInt() shl shift)))
                        }
                    }
                } else if (even) {
                    ColorValueInput("L", draft.lch.lightness * 100, 100f) { update(draft.withLch(lightness = it / 100)) }
                    ColorValueInput("C", draft.lch.chroma / OkLch.FULL_CHROMA * 100, OkLch.MAX_CHROMA / OkLch.FULL_CHROMA * 100) { update(draft.withLch(chroma = it / 100 * OkLch.FULL_CHROMA)) }
                    ColorValueInput("H", draft.lch.hue, 360f) { update(draft.withLch(hue = it)) }
                } else {
                    ColorValueInput("H", draft.hue, 360f) { update(draft.withHsv(hue = it)) }
                    if (triangleMode) {
                        ColorValueInput("L", draft.lightness * 100, 100f) { update(draft.withHls(lightness = it / 100)) }
                        ColorValueInput("S", draft.hlsSaturation * 100, 100f) { update(draft.withHls(saturation = it / 100)) }
                    } else {
                        ColorValueInput("S", draft.saturation * 100, 100f) { update(draft.withHsv(saturation = it / 100)) }
                        ColorValueInput("V", draft.value * 100, 100f) { update(draft.withHsv(value = it / 100)) }
                    }
                }
                ColorValueInput("A", AndroidColor.alpha(draft.color).toFloat(), 255f) { value ->
                    update(draft.withColor((draft.color and 0x00ffffff) or (value.roundToInt() shl 24)))
                }
            }
        }, confirmButton = {
            ColorDialogButton(tr("Done", "完成")) { publish(draft); editStart = null }
        }, dismissButton = { ColorDialogButton(tr("Cancel", "取消"), ::cancel) })
    }
}

/** Release the dialog's IME owner before disposing it, so the palette does not inherit its resize. */
@Composable
private fun ColorDialogButton(label: String, action: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    TextButton(onClick = { focus.clearFocus(force = true); keyboard?.hide(); action() }) { Text(label) }
}

@Composable
private fun ColorValueInput(label: String, value: Float, maximum: Float, onValue: (Float) -> Unit) {
    var entry by remember { mutableStateOf(value.roundToInt().toString()) }
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    // A preview update must not overwrite a newer keystroke or an intentionally empty entry.
    LaunchedEffect(value, focused) { if (!focused && entry.toFloatOrNull()?.let { abs(it - value) > .005f } != false) entry = value.roundToInt().toString() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StudioOutlinedTextField(entry, { text -> entry = text; text.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..maximum }?.let(onValue) },
            Modifier.width(88.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Color value $label" }, label = { Text(label) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }))
        Spacer(Modifier.width(12.dp))
        BrushParameterSlider(value, { entry = it.roundToInt().toString(); onValue(it) }, Modifier.weight(1f), valueRange = 0f..maximum)
    }
}

/** Explicit intrinsic sizes let this real palette live in Material popup or dock hosts. */
@Composable
private fun ColorWheelLayout(preferredSize: Dp, triangle: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val preferred = with(LocalDensity.current) { preferredSize.roundToPx() }
    val policy = remember(preferred, triangle) { object : MeasurePolicy {
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val width = constraints.constrainWidth(preferred)
            val side = min(width, preferred).coerceAtLeast(1)
            val ring = measurables[0].measure(Constraints.fixed(side, side))
            val radius = side * .392f
            val fieldWidth = (radius * if (triangle) 1.5f else 1.36f).roundToInt().coerceAtLeast(1)
            val fieldHeight = if (triangle) (radius * sqrt(3f)).roundToInt().coerceAtLeast(1) else fieldWidth
            val field = measurables[1].measure(Constraints.fixed(fieldWidth, fieldHeight))
            return layout(width, side) {
                ring.place((width - side) / 2, 0)
                field.place((width - fieldWidth) / 2 + if (triangle) (radius * .25f).roundToInt() else 0, (side - fieldHeight) / 2)
            }
        }
        override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = min(preferred, height)
        override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = min(preferred, height)
        override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = min(preferred, width)
        override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = min(preferred, width)
    } }
    Layout(content, modifier.fillMaxWidth(), measurePolicy = policy)
}

/** A cancelled palette gesture restores its transient preview without a workspace write. */
private suspend fun PointerInputScope.pickerGesture(
    current: () -> ColorPickerDraft,
    accepts: (Offset) -> Boolean,
    at: (ColorPickerDraft, Offset) -> ColorPickerDraft,
    preview: (ColorPickerDraft) -> Unit,
    commit: (ColorPickerDraft) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    if (!accepts(down.position)) return@awaitEachGesture
    val original = current()
    var latest = original
    var committed = false
    try {
        fun update(point: Offset) { ColorPickerInteractionTrace.pointerSample(); latest = at(original, point); preview(latest) }
        down.consume(); update(down.position)
        while (true) {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } > 1) break
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (change.isConsumed) break
            if (!change.pressed) {
                update(change.position); commit(latest); committed = true; break
            }
            change.consume(); update(change.position)
        }
    } finally { if (!committed) preview(original) }
}

/** Below this width the swatch row has no room left for the channel values, so they get their own line. */

/** Below this height a narrow wheel drops its line of channel values. */
private val SHORT_VALUES_HEIGHT = 200.dp
