package app.inkloom.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.inkloom.document.AssistLayerEdits
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.LayerHierarchy
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.document.isPaintSurfaceLayer
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.ColorizeSettings
import app.inkloom.engine.v5.tools.LineArtColorize
import app.inkloom.engine.v5.tools.ShadingAssist
import app.inkloom.engine.v5.tools.ShadingPreset
import app.inkloom.engine.v5.tools.ShadingSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val PREVIEW_WIDTH = 420

private fun PixelTileSurfaceSnapshot.bitmap(): Bitmap =
    app.inkloom.engine.v5.android.PixelTileBitmapAdapter.render(this, PixelRect(0, 0, logicalWidth, logicalHeight))

private fun pixelsBitmap(pixels: IntArray, width: Int, height: Int): Bitmap =
    androidx.core.graphics.createBitmap(width, height).also { it.setPixels(pixels, 0, width, 0, 0, width, height); it.isPremultiplied = true }

/** The preview: the layer under, and the result drawn over it (multiplied for shading), fitted in a fixed box. */
@Composable
private fun AssistPreview(base: Bitmap?, over: Bitmap?, multiply: Boolean, lines: Bitmap?) {
    Box(Modifier.fillMaxWidth().height(220.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest).border(1.dp, MaterialTheme.colorScheme.outline)) {
        Canvas(Modifier.fillMaxSize()) {
            val reference = base ?: over ?: lines ?: return@Canvas
            val scale = minOf(size.width / reference.width, size.height / reference.height)
            val target = IntSize((reference.width * scale).toInt(), (reference.height * scale).toInt())
            val offset = IntOffset(((size.width - target.width) / 2f).toInt(), ((size.height - target.height) / 2f).toInt())
            drawRect(Color.White, topLeft = androidx.compose.ui.geometry.Offset(offset.x.toFloat(), offset.y.toFloat()),
                size = androidx.compose.ui.geometry.Size(target.width.toFloat(), target.height.toFloat()))
            base?.let { drawImage(it.asImageBitmap(), dstOffset = offset, dstSize = target) }
            over?.let { drawImage(it.asImageBitmap(), dstOffset = offset, dstSize = target, blendMode = if (multiply) BlendMode.Multiply else BlendMode.SrcOver) }
            lines?.let { drawImage(it.asImageBitmap(), dstOffset = offset, dstSize = target) }
        }
    }
}

/** CSP's Shading Assist: shadows for the active flat-colour layer on a new multiply layer. */
@Composable
internal fun ShadingAssistDialog(page: InkPage, layerId: String, assets: DocumentAssetService, language: UiLanguage, drawingColor: Int,
                                 onDismiss: () -> Unit, runEdit: ((InkPage) -> PreparedPageGeometry) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var settings by remember { mutableStateOf(ShadingSettings()) }
    var preset by remember { mutableStateOf(ShadingPreset.STANDARD.let { shadingPresetName(it, language) }) }
    var presetsOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(true) }
    var naming by remember { mutableStateOf<String?>(null) }
    val bridge = LocalEditorBridge.current
    val saved = bridge?.appSettings?.let { app.inkloom.settings.CanvasPreferences.decode(it.canvasPreferences).shadingPresets }.orEmpty()
    val hasReferences = page.layers.any { it.id != layerId && LayerHierarchy.effectiveReference(page.layers, it) }
    var useLineArt by remember { mutableStateOf(hasReferences) }
    val inputs by produceState<Pair<PixelTileSurfaceSnapshot, PixelTileSurfaceSnapshot?>?>(null, page.id, layerId, useLineArt) {
        value = withContext(Dispatchers.IO) { assets.renderRasterLayerSurface(page, layerId, PREVIEW_WIDTH).snapshot() to
            (if (useLineArt) AssistLayerEdits.referenceLines(assets, page, layerId, PREVIEW_WIDTH) else null) }
    }
    val base = remember(inputs) { inputs?.first?.bitmap() }
    val lineBitmap = remember(inputs) { inputs?.second?.bitmap() }
    var shade by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(inputs, settings, preview) {
        if (!preview) { shade = null; return@LaunchedEffect }
        val (colours, lines) = inputs ?: return@LaunchedEffect
        delay(120)
        shade = withContext(Dispatchers.Default) { pixelsBitmap(ShadingAssist.render(colours, lines, settings), colours.logicalWidth, colours.logicalHeight) }
    }
    // CSP's preview on the canvas, with the light source's manipulator there to drag.
    val canvasView = bridge?.canvas
    val aspect = app.inkloom.document.PageCropTransform.visibleWidth(page) / app.inkloom.document.PageCropTransform.visibleHeight(page).coerceAtLeast(1f)
    androidx.compose.runtime.DisposableEffect(canvasView) { onDispose { canvasView?.assistOverlay = null } }
    androidx.compose.runtime.SideEffect {
        canvasView?.assistOverlay = AssistOverlay(shade.takeIf { preview }, multiply = true, ShadingLightHandle.position(settings, aspect),
            lightFrom = if (settings.ballLight) null else LightPoint(.5f, .5f)) { x, y -> settings = ShadingLightHandle.moved(settings, x, y, aspect) }
    }
    naming?.let {
        SavePresetDialog(language, { naming = null }) { name ->
            bridge?.changeSettings { s -> s.copy(canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences).let { look ->
                look.copy(shadingPresets = look.shadingPresets + (name to settings)) }.encode()) }
            preset = name
        }
    }
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.CANVAS_SIDE, title = { Text(tr("Shading assist", "阴影辅助")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AssistPreview(base, shade, multiply = true, lines = lineBitmap)
            // CSP's Shading Assist dialog: preset, shadow type, colour, light source, reference lines, preview.
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioDropdownField(preset, presetsOpen, { presetsOpen = it }, Modifier.weight(1f), label = tr("Preset", "预设")) {
                    ShadingPreset.entries.forEach { p -> StudioMenuItem(text = { Text(shadingPresetName(p, language)) }, onClick = { preset = shadingPresetName(p, language); settings = p.settings; presetsOpen = false }) }
                    saved.forEach { (name, value) -> StudioMenuItem(text = { Text(name) }, onClick = { preset = name; settings = value; presetsOpen = false }) }
                }
                androidx.compose.material3.IconButton({ naming = "" }) { androidx.compose.material3.Icon(InkloomIcons.Save, tr("Save to preset", "保存到预设")) }
            }
            StudioSegmented(listOf(tr("Smooth shading", "平滑阴影"), tr("Cel shading", "赛璐璐阴影")), if (settings.cel) 1 else 0, { settings = settings.copy(cel = it == 1) },
                label = tr("Shadow type", "阴影类型"))
            if (settings.cel) CelLevelRows(settings, drawingColor, language) { settings = it }
            StudioCheckRow(tr("Reverse shadows", "反转阴影"), settings.reverse, { settings = settings.copy(reverse = it) })
            if (!settings.cel) {
                StudioSegmented(listOf(tr("Use layer color", "使用图层颜色"), tr("Use base color", "使用基本色")), if (settings.useLayerColor) 0 else 1,
                    { settings = settings.copy(useLayerColor = it == 0) }, label = tr("Color", "颜色"))
                if (settings.useLayerColor) {
                    StudioSliderRow(tr("Hue", "色相"), settings.hueShift, -180f..180f, { settings = settings.copy(hueShift = it) }, unit = "°", decimals = 0)
                    StudioSliderRow(tr("Saturation", "饱和度"), settings.saturationShift * 100f, -100f..100f, { settings = settings.copy(saturationShift = it / 100f) }, unit = "%", decimals = 0)
                } else {
                    StudioButton(tr("Shadow color: drawing color", "阴影颜色：描绘色"), { settings = settings.copy(shadowColorArgb = drawingColor or 0xFF000000.toInt()) })
                    ShadingBlendField(settings.blendModeName, language) { settings = settings.copy(blendModeName = it) }
                }
                StudioSliderRow(tr("Strength", "强度"), settings.opacity * 100f, 0f..100f, { settings = settings.copy(opacity = it / 100f) }, unit = "%")
                StudioSliderRow(tr("Blur", "模糊"), settings.blur, 0f..50f, { settings = settings.copy(blur = it) }, decimals = 0)
                StudioSliderRow(tr("Shadow balance", "阴影平衡"), settings.amount * 100f, 0f..100f, { settings = settings.copy(amount = it / 100f) }, unit = "%")
            }
            StudioSegmented(listOf(tr("Ball light", "球形光源"), tr("Directional light", "平行光源")), if (settings.ballLight) 0 else 1,
                { settings = settings.copy(ballLight = it == 0) }, label = tr("Light source type", "光源类型"))
            if (settings.ballLight) {
                StudioSliderRow(tr("Light position X", "光源位置 X"), settings.lightX * 100f, 0f..100f, { settings = settings.copy(lightX = it / 100f) }, unit = "%", decimals = 0)
                StudioSliderRow(tr("Light position Y", "光源位置 Y"), settings.lightY * 100f, 0f..100f, { settings = settings.copy(lightY = it / 100f) }, unit = "%", decimals = 0)
            } else StudioSliderRow(tr("Light angle", "光源角度"), settings.angleDegrees, 0f..360f, { settings = settings.copy(angleDegrees = it) }, unit = "°")
            StudioSliderRow(tr("Light intensity", "光源强度"), settings.elevation * 100f, 0f..100f, { settings = settings.copy(elevation = it / 100f) }, unit = "%")
            StudioCheckRow(tr("Refer to lines on reference layer", "参照参考图层的线条"), useLineArt, { useLineArt = it }, enabled = hasReferences)
            if (useLineArt && hasReferences) StudioSliderRow(tr("Strength", "强度"), settings.lineStrength * 100f, 0f..100f,
                { settings = settings.copy(lineStrength = it / 100f) }, unit = "%", decimals = 0)
            StudioCheckRow(tr("Preview", "预览"), preview, { preview = it })
        }
    }, confirmButton = { TextButton({
        runEdit { current -> AssistLayerEdits.shading(assets, current, layerId, settings, useLineArt, tr("Shading", "阴影")) }
        onDismiss()
    }) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** CSP's Save to preset: the current settings under a name of the user's. */
@Composable
private fun SavePresetDialog(language: UiLanguage, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(language.text("Save to preset", "保存到预设")) },
        text = { StudioOutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(language.text("Name", "名称")) }) },
        confirmButton = { TextButton({ onSave(name.trim()); onDismiss() }, enabled = name.isNotBlank()) { Text(language.text("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(language.text("Cancel", "取消")) } })
}

private fun shadingPresetName(preset: ShadingPreset, language: UiLanguage) = when (preset) {
    ShadingPreset.STANDARD -> language.text("Standard", "标准")
    ShadingPreset.MORNING -> language.text("Morning", "早晨")
    ShadingPreset.EVENING -> language.text("Evening", "傍晚")
    ShadingPreset.NIGHT -> language.text("Night", "夜晚")
    ShadingPreset.SIMPLE_LIGHT -> language.text("Simple light", "简单光照")
    ShadingPreset.FAINT_BACKLIGHT -> language.text("Faint backlight", "微弱逆光")
    ShadingPreset.BACKLIGHT -> language.text("Backlight", "逆光")
    ShadingPreset.STAGE_LIGHT -> language.text("Stage light", "舞台灯光")
    ShadingPreset.COLOR_LIGHT -> language.text("Color light", "彩色光")
    ShadingPreset.HIGH_CONTRAST -> language.text("High contrast", "高对比度")
}

/** CSP's Colorize, without AI: colour the active line art's regions from a hint layer or a palette. */
@Composable
internal fun ColorizeDialog(page: InkPage, lineArtId: String, assets: DocumentAssetService, language: UiLanguage, drawingColor: Int,
                            onDismiss: () -> Unit, runEdit: ((InkPage) -> PreparedPageGeometry) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val candidates = page.layers.filter { it.id != lineArtId && it.isPaintSurfaceLayer() && it.rasterTileSurface != null }
    var mode by remember { mutableIntStateOf(if (candidates.isEmpty()) 0 else 1) }
    var hintId by remember { mutableStateOf(candidates.lastOrNull()?.id) }
    var hintsOpen by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(ColorizeSettings()) }
    val lines by produceState<PixelTileSurfaceSnapshot?>(null, page.id, lineArtId) {
        value = withContext(Dispatchers.IO) { assets.renderRasterLayerSurface(page, lineArtId, PREVIEW_WIDTH).snapshot() }
    }
    val hint by produceState<PixelTileSurfaceSnapshot?>(null, page.id, hintId, mode) {
        value = if (mode == 0) null else hintId?.let { id -> withContext(Dispatchers.IO) { assets.renderRasterLayerSurface(page, id, PREVIEW_WIDTH).snapshot() } }
    }
    val hintColours = remember(hint) { hint?.let(LineArtColorize::hintColors).orEmpty() }
    var order by remember(hintColours) { mutableStateOf(hintColours) }
    val effective = when (mode) {
        0 -> settings.copy(palette = LineArtColorize.palette(drawingColor), priority = emptyList())
        1 -> settings.copy(palette = emptyList(), priority = emptyList(), analyzeColors = true)
        else -> settings.copy(palette = emptyList(), priority = order)
    }
    val lineBitmap = remember(lines) { lines?.bitmap() }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(lines, hint, effective) {
        val art = lines ?: return@LaunchedEffect
        if (mode != 0 && hint == null) { result = null; return@LaunchedEffect }
        delay(120)
        result = withContext(Dispatchers.Default) { pixelsBitmap(LineArtColorize.render(art, if (mode == 0) null else hint, effective), art.logicalWidth, art.logicalHeight) }
    }
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.SIDE, title = { Text(tr("Colorize", "自动上色")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AssistPreview(result, null, multiply = false, lines = lineBitmap)
            StudioSegmented(listOf(tr("Colorize all", "全部上色"), tr("Use hint layer", "使用提示图层"), tr("Advanced", "高级设置")), mode, { mode = it })
            when (mode) {
                0 -> Unit
                else -> {
                    StudioDropdownField(candidates.firstOrNull { it.id == hintId }?.name ?: tr("Choose the hint layer", "选择提示图层"), hintsOpen, { hintsOpen = it }, Modifier.fillMaxWidth()) {
                        candidates.forEach { layer -> StudioMenuItem(text = { Text(layer.name) }, onClick = { hintId = layer.id; hintsOpen = false }) }
                    }
                }
            }
            if (mode == 2) {
                StudioSection(tr("Color priority", "颜色优先级"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    order.forEach { c -> Box(Modifier.size(26.dp).background(Color(c)).border(1.dp, MaterialTheme.colorScheme.outline)
                        .clickable { order = listOf(c) + order.filterNot { it == c } }) }
                }
                StudioCheckRow(tr("Analyze colors (largest area wins)", "分析颜色（面积最大优先）"), settings.analyzeColors, { settings = settings.copy(analyzeColors = it) })
                StudioCheckRow(tr("Color areas without hints", "为无提示区域上色"), settings.fillUnhinted, { settings = settings.copy(fillUnhinted = it) })
            }
            StudioSection(tr("Lines", "线稿"))
            StudioSliderRow(tr("Close gaps", "封闭间隙"), settings.gapClosing.toFloat(), 0f..20f, { settings = settings.copy(gapClosing = it.toInt()) }, unit = "px", decimals = 0)
            StudioCheckRow(tr("Color under the lines", "在线条下方上色"), settings.fillUnderLines, { settings = settings.copy(fillUnderLines = it) })
            StudioSliderRow(tr("Blur", "模糊"), settings.blur.toFloat(), 0f..30f, { settings = settings.copy(blur = it.toInt()) }, unit = "px", decimals = 0)
        }
    }, confirmButton = { TextButton({
        val chosenHint = if (mode == 0) null else hintId
        runEdit { current -> AssistLayerEdits.colorize(assets, current, lineArtId, chosenHint, effective, tr("Colors", "上色")) }
        onDismiss()
    }, enabled = mode == 0 || hintId != null) { Text(tr("OK", "确定")) } }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** CSP's Cel shading scale: up to four levels, each with where it starts, its colour and blending mode. */
@Composable
private fun CelLevelRows(settings: ShadingSettings, drawingColor: Int, language: UiLanguage, onChange: (ShadingSettings) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val levels = settings.celLevels.ifEmpty { listOf(app.inkloom.engine.v5.tools.CelLevel(.5f, settings.shadowColorArgb, settings.blendModeName)) }
    fun set(next: List<app.inkloom.engine.v5.tools.CelLevel>) = onChange(settings.copy(celLevels = next.sortedBy { it.start }))
    levels.forEachIndexed { index, level ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                StudioSliderRow("${index + 1}", level.start * 100f, 0f..100f, { v -> set(levels.mapIndexed { i, l -> if (i == index) l.copy(start = v / 100f) else l }) }, unit = "%", decimals = 0)
            }
            androidx.compose.material3.IconButton({ set(levels.mapIndexed { i, l -> if (i == index) l.copy(colorArgb = drawingColor or 0xFF000000.toInt()) else l }) }) {
                androidx.compose.foundation.layout.Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                    .background(androidx.compose.ui.graphics.Color(level.colorArgb)))
            }
            if (levels.size > 1) androidx.compose.material3.IconButton({ set(levels.filterIndexed { i, _ -> i != index }) }) {
                androidx.compose.material3.Icon(InkloomIcons.Minus, tr("Remove level", "删除层级"))
            }
        }
        ShadingBlendField(level.blendModeName, language) { mode -> set(levels.mapIndexed { i, l -> if (i == index) l.copy(blendModeName = mode) else l }) }
    }
    if (levels.size < 4) StudioButton(tr("Add level", "添加层级"), {
        set(levels + app.inkloom.engine.v5.tools.CelLevel(((levels.maxOf { it.start } + 1f) / 2f).coerceAtMost(.95f), drawingColor or 0xFF000000.toInt()))
    })
}

/** The blending modes a shadow layer is likely to take. */
@Composable
private fun ShadingBlendField(name: String, language: UiLanguage, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val modes = listOf(app.inkloom.document.LayerBlendMode.MULTIPLY, app.inkloom.document.LayerBlendMode.NORMAL, app.inkloom.document.LayerBlendMode.COLOR_BURN,
        app.inkloom.document.LayerBlendMode.LINEAR_BURN, app.inkloom.document.LayerBlendMode.OVERLAY, app.inkloom.document.LayerBlendMode.SOFT_LIGHT,
        app.inkloom.document.LayerBlendMode.SCREEN, app.inkloom.document.LayerBlendMode.ADD_GLOW)
    val current = modes.firstOrNull { it.name == name } ?: app.inkloom.document.LayerBlendMode.MULTIPLY
    StudioDropdownField(LayerBlendModeDisplayName.of(current, language), open, { open = it }, Modifier.fillMaxWidth(), label = language.text("Blending mode", "合成模式")) {
        modes.forEach { mode -> StudioMenuItem(text = { Text(LayerBlendModeDisplayName.of(mode, language)) }, onClick = { onChange(mode.name); open = false }) }
    }
}
