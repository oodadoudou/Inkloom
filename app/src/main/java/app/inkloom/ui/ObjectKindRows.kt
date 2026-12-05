package app.inkloom.ui

import androidx.compose.foundation.layout.Box
import app.inkloom.document.BalloonShape
import app.inkloom.document.FrameGutterKeep
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerGenerator
import app.inkloom.document.LayerRulers
import app.inkloom.document.PageElement
import app.inkloom.document.RulerScale
import app.inkloom.document.RulerShape
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ObjectToolSettings
import app.inkloom.settings.SelectableObject
import app.inkloom.settings.text

/**
 * The Object tool's rows for what is selected, as CSP shows them: the balloon's line and fill, the
 * frame border folder's border and snapping, the ruler's Snap and Scale, the image material's
 * properties and the file object's source.
 */
internal fun objectKindRows(input: ToolSettingsInput): List<ToolSetting> {
    val rows = mutableListOf<ToolSetting>()
    when (val element = input.selectedElement) {
        is PageElement.Balloon -> rows += selectedBalloonRows(input, element)
        is PageElement.Image -> if (element.source != null) rows += ToolSetting("object.fileObject", input.language.text("File object", "文件对象")) { modifier ->
            Box(modifier) { FileObjectControls(element) { input.onSelectedElement(it) } }
        }
        else -> Unit
    }
    val page = input.page ?: return rows
    val layerId = input.activeLayerId ?: return rows
    activeFrameFolder(page.layers, layerId)?.let { rows += frameFolderRows(input, it) }
    val layer = page.layers.firstOrNull { it.id == layerId } ?: return rows
    if (layer.generator is LayerGenerator.ImageMaterial) rows += commandSetting("object.imageMaterial",
        listOf(input.language.text("Image material property…", "图像素材属性…") to { input.onEditGenerated(layerId) }))
    val selectable = CanvasPreferences.decode(input.settings.canvasPreferences).objectTool.selectable
    layer.rulers?.takeIf { SelectableObject.RULER in selectable }?.let { rows += rulerRows(input, layerId, it) }
    (layer.generator as? LayerGenerator.EffectLines)?.takeIf { SelectableObject.EFFECT_LINES in selectable }?.let { rows += effectLineObjectRows(input, layerId, it) }
    return rows
}

private fun selectedBalloonRows(input: ToolSettingsInput, b: PageElement.Balloon): List<ToolSetting> {
    val language = input.language
    fun set(next: PageElement.Balloon) = input.onSelectedElement(next)
    val fillAlpha = ((b.fillArgb ushr 24) and 0xFF) / 255f
    val rows = mutableListOf(
        pixelSetting("object.balloon.lineWidth", language.text("Brush size", "笔刷尺寸"), b.lineWidth, 0f..app.inkloom.settings.BalloonToolSettings.MAX_LINE) { set(b.copy(lineWidth = it)) },
        colorSetting("object.balloon.line", language.text("Line color", "线条颜色"), b.lineArgb.toInt(), language) { set(b.copy(lineArgb = (it.toLong() and 0xFFFFFFL) or 0xFF000000L)) },
        colorSetting("object.balloon.fill", language.text("Fill color", "填充颜色"), (b.fillArgb or 0xFF000000L).toInt(), language) {
            set(b.copy(fillArgb = (b.fillArgb and 0xFF000000L) or (it.toLong() and 0xFFFFFFL)))
        },
        percentSetting("object.balloon.fillOpacity", language.text("Fill opacity", "填充不透明度"), fillAlpha, 0f..1f) {
            set(b.copy(fillArgb = (Math.round(it * 255f).toLong() shl 24) or (b.fillArgb and 0xFFFFFFL)))
        },
        ToolSetting("object.balloon.antiAlias", language.text("Anti-aliasing", "抗锯齿")) { modifier -> AntiAliasRow(b.antiAlias, { set(b.copy(antiAlias = it)) }, modifier) },
    )
    if (b.shape == BalloonShape.ROUNDED || b.shape == BalloonShape.RECTANGLE) {
        val corner = if (b.shape == BalloonShape.RECTANGLE) 0f else b.cornerRoundness ?: DEFAULT_ROUNDED
        rows += percentSetting("object.balloon.corner", language.text("Roundness of corner", "角的圆度"), corner, 0f..1f) { r ->
            set(if (r <= 0f) b.copy(shape = BalloonShape.RECTANGLE, cornerRoundness = null) else b.copy(shape = BalloonShape.ROUNDED, cornerRoundness = r))
        }
    }
    return rows
}

/** BalloonGeometry's corner radius for a rounded balloon with no roundness of its own, as a share of the half side. */
private const val DEFAULT_ROUNDED = .44f

private fun frameFolderRows(input: ToolSettingsInput, folder: InkLayer): List<ToolSetting> {
    val language = input.language
    val border = folder.frame ?: return emptyList()
    val o = CanvasPreferences.decode(input.settings.canvasPreferences).objectTool
    fun setObject(next: ObjectToolSettings) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(objectTool = next).encode()) }
    fun restyle(draw: Boolean = border.drawBorder, width: Float = border.lineWidth, color: Int = border.colorArgb) =
        input.onFrameEdit(folder.id, FrameEditRequest.Restyle(draw, width, color))
    val rows = mutableListOf(
        switchSetting("object.frameSnap", language.text("Snap to other frame borders", "吸附到其他分格框"), o.frameSnap) { setObject(o.copy(frameSnap = it)) },
        choiceSetting("object.keepGutters", language.text("Keep gutters aligned", "保持间隔对齐"), FrameGutterKeep.entries.map {
            when (it) {
                FrameGutterKeep.NONE -> language.text("None", "无")
                FrameGutterKeep.HORIZONTAL_ADJACENT -> language.text("Horizontal & adjacent", "水平与相邻")
                FrameGutterKeep.ALL -> language.text("All", "全部")
            }
        }, input.settings.frameGutterKeep.ordinal) { input.change { copy(frameGutterKeep = FrameGutterKeep.entries[it]) } },
        switchSetting("object.frameDraw", language.text("Draw border", "描绘框线"), border.drawBorder) { restyle(draw = it) },
    )
    if (border.drawBorder) {
        rows += pixelSetting("object.frameWidth", language.text("Brush size", "笔刷尺寸"), border.lineWidth, .5f..app.inkloom.settings.FrameToolExtras.MAX_WIDTH) { restyle(width = it) }
        rows += colorSetting("object.frameColor", language.text("Line color", "线条颜色"), border.colorArgb, language) { restyle(color = it or 0xFF000000.toInt()) }
    }
    return rows
}

private fun rulerRows(input: ToolSettingsInput, layerId: String, rulers: LayerRulers): List<ToolSetting> {
    val index = ObjectLayerRules.pickedRuler?.takeIf { it.first == layerId }?.second?.takeIf { it in rulers.shapes.indices }
        ?: rulers.shapes.indexOfFirst { it !is RulerShape.Guide }.takeIf { it >= 0 } ?: return emptyList()
    val shape = rulers.shapes[index]
    val language = input.language
    fun change(update: (RulerShape) -> RulerShape) = input.onLayerRulers(layerId) { r ->
        r.copy(shapes = r.shapes.mapIndexed { i, s -> if (i == index) update(s) else s })
    }
    val scale = when (shape) { is RulerShape.Straight -> shape.scale; is RulerShape.Path -> shape.scale; else -> null }
    return listOf(switchSetting("object.rulerSnap", language.text("Snap", "吸附"), shape.snaps) { on ->
        change { s -> when (s) { is RulerShape.Straight -> s.copy(snap = on); is RulerShape.Path -> s.copy(snap = on); else -> s } }
    }) + rulerScaleRows("object.ruler", scale != null, scale?.unit ?: RulerScale().unit, scale?.divisions ?: RulerScale().divisions, language) { on, unit, n ->
        change { s -> RulerCreation.scaled(s, if (on) RulerScale(unit, n).normalized() else null) }
    }
}
