package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.inkloom.document.AlignOperation
import app.inkloom.document.AlignReference
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.BalloonLinks
import app.inkloom.document.ObjectAlignment
import app.inkloom.document.PageElement
import app.inkloom.document.SnapBox
import app.inkloom.document.TextDrawingBounds
import app.inkloom.settings.AlignPalette
import app.inkloom.settings.AlignTarget
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.alignPalette
import app.inkloom.settings.text
import app.inkloom.settings.withAlignPalette
import java.io.File

/** What the palette works on: the page, the canvas, the chosen object and layers, and how to move objects. */
internal class AlignDistributeHost(
    val page: InkPage,
    val canvas: InkCanvasView?,
    val selectedElementIds: Set<String>,
    /** The editing layer first, then the other selected layers. */
    val layerIds: List<String>,
    val onElements: (List<PageElement>) -> Unit,
)

/** CSP's Window > Align/Distribute: align and distribute the selected layers or objects against Align to. */
@Composable
internal fun AlignDistributePanel(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, host: AlignDistributeHost) {
    val language = settings.language
    val palette = settings.alignPalette
    val fontsRoot = LocalContext.current.filesDir
    fun change(next: AlignPalette) = onSettingsChange(settings.withAlignPalette { next })
    fun run(operation: AlignOperation) = alignDistribute(operation, palette, host, fontsRoot)
    val targets = AlignTarget.entries
    val references = AlignReference.entries
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PropertyChoice(language.text("Target", "对象"), listOf(language.text("Layers", "图层"), language.text("Objects", "对象")),
            targets.indexOf(palette.target), { change(palette.copy(target = targets[it])) })
        PropertyChoice(language.text("Align to", "对齐基准"), listOf(language.text("Alignment target", "对齐对象"), language.text("Canvas", "画布"),
            language.text("Selection area", "选择范围"), language.text("Guide", "参考线"), language.text("Auto", "自动")),
            references.indexOf(palette.reference), { change(palette.copy(reference = references[it])) })
        AlignButtons(language, listOf(AlignOperation.ALIGN_LEFT, AlignOperation.ALIGN_CENTER_X, AlignOperation.ALIGN_RIGHT,
            AlignOperation.ALIGN_TOP, AlignOperation.ALIGN_CENTER_Y, AlignOperation.ALIGN_BOTTOM), ::run)
        AlignButtons(language, listOf(AlignOperation.DISTRIBUTE_LEFT, AlignOperation.DISTRIBUTE_CENTER_X, AlignOperation.DISTRIBUTE_RIGHT,
            AlignOperation.DISTRIBUTE_TOP, AlignOperation.DISTRIBUTE_CENTER_Y, AlignOperation.DISTRIBUTE_BOTTOM), ::run)
        AlignButtons(language, listOf(AlignOperation.SPACE_X, AlignOperation.SPACE_Y), ::run)
        PropertySwitch(language.text("Align to text drawing bounds", "对齐到文字描绘范围"), palette.textBounds, { change(palette.copy(textBounds = it)) })
        PropertySwitch(language.text("Align to vector centre line", "对齐到矢量中心线"), palette.vectorCenter, { change(palette.copy(vectorCenter = it)) })
    }
}

@Composable
private fun AlignButtons(language: UiLanguage, operations: List<AlignOperation>, onClick: (AlignOperation) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        operations.forEach { operation ->
            val (icon, label) = alignButton(operation, language)
            IconButton({ onClick(operation) }, Modifier.size(40.dp)) { Icon(icon, label, Modifier.size(22.dp)) }
        }
    }
}

private fun alignButton(operation: AlignOperation, language: UiLanguage): Pair<ImageVector, String> = when (operation) {
    AlignOperation.ALIGN_LEFT -> InkloomIcons.AlignLeft to language.text("Align left", "左对齐")
    AlignOperation.ALIGN_CENTER_X -> InkloomIcons.AlignCenter to language.text("Align horizontal centre", "水平居中对齐")
    AlignOperation.ALIGN_RIGHT -> InkloomIcons.AlignRight to language.text("Align right", "右对齐")
    AlignOperation.ALIGN_TOP -> InkloomIcons.AlignTop to language.text("Align top", "上对齐")
    AlignOperation.ALIGN_CENTER_Y -> InkloomIcons.AlignMiddle to language.text("Align vertical centre", "垂直居中对齐")
    AlignOperation.ALIGN_BOTTOM -> InkloomIcons.AlignBottom to language.text("Align bottom", "下对齐")
    AlignOperation.DISTRIBUTE_LEFT -> InkloomIcons.DistributeLeft to language.text("Distribute left", "左均分")
    AlignOperation.DISTRIBUTE_CENTER_X -> InkloomIcons.DistributeCenterX to language.text("Distribute horizontal centres", "水平中心均分")
    AlignOperation.DISTRIBUTE_RIGHT -> InkloomIcons.DistributeRight to language.text("Distribute right", "右均分")
    AlignOperation.DISTRIBUTE_TOP -> InkloomIcons.DistributeTop to language.text("Distribute top", "上均分")
    AlignOperation.DISTRIBUTE_CENTER_Y -> InkloomIcons.DistributeCenterY to language.text("Distribute vertical centres", "垂直中心均分")
    AlignOperation.DISTRIBUTE_BOTTOM -> InkloomIcons.DistributeBottom to language.text("Distribute bottom", "下均分")
    AlignOperation.SPACE_X -> InkloomIcons.SpaceX to language.text("Distribute horizontal spacing", "水平间距均分")
    AlignOperation.SPACE_Y -> InkloomIcons.SpaceY to language.text("Distribute vertical spacing", "垂直间距均分")
}

/** Runs [operation] on the host's objects or layers, in 0..1 of the page. */
internal fun alignDistribute(operation: AlignOperation, palette: AlignPalette, host: AlignDistributeHost, fontsRoot: File) {
    val page = host.page
    val selection = host.canvas?.selectionPageBounds()?.let { SnapBox(it.left, it.top, it.right, it.bottom) }
    val guides = host.canvas?.canvasGuideState?.takeIf { it.alignmentGuidesEnabled }
    if (palette.target == AlignTarget.OBJECTS) {
        val chosen = BalloonLinks.withoutCarriedTexts(page.elements.filter { it.id in host.selectedElementIds }.ifEmpty { page.elements.filter { it.layerId in host.layerIds } })
        if (chosen.isEmpty()) return
        val boxes = chosen.map { objectBox(it, page, palette.textBounds, fontsRoot) }
        val offsets = offsetsFor(boxes, operation, palette.reference, selection, guides?.verticalGuideX, guides?.horizontalGuideY)
        host.onElements(chosen.zip(offsets).filter { (_, o) -> o.first != 0f || o.second != 0f }.map { (e, o) -> movedElement(e, o.first, o.second) })
        return
    }
    val canvas = host.canvas ?: return
    val layers = host.layerIds.mapNotNull { id -> layerBox(canvas, page.layers.firstOrNull { it.id == id }, page, palette.vectorCenter)?.let { id to it } }
    if (layers.isEmpty()) return
    val offsets = offsetsFor(layers.map { it.second }, operation, palette.reference, selection, guides?.verticalGuideX, guides?.horizontalGuideY)
    canvas.moveLayersBy(layers.map { it.first }.zip(offsets))
}

private fun offsetsFor(boxes: List<SnapBox>, operation: AlignOperation, reference: AlignReference, selection: SnapBox?, guideX: Float?, guideY: Float?): List<Pair<Float, Float>> {
    val resolved = ObjectAlignment.resolved(reference, boxes.size, selection != null, guideX != null)
    val box = ObjectAlignment.referenceBox(resolved, boxes, SnapBox(0f, 0f, 1f, 1f), selection, guideX, guideY)
    return ObjectAlignment.offsets(boxes, operation, box)
}

/** An object's box in 0..1 of the page: its frame, or a text's drawn letters with Align to text drawing bounds. */
private fun objectBox(element: PageElement, page: InkPage, textBounds: Boolean, fontsRoot: File): SnapBox {
    val pw = page.width.coerceAtLeast(1f); val ph = page.height.coerceAtLeast(1f)
    val drawn = (element as? PageElement.Text)?.takeIf { textBounds }?.let { TextDrawingBounds.of(it, pw, ph, fontsRoot) }
    return drawn?.let { SnapBox(it.left / pw, it.top / ph, it.right / pw, it.bottom / ph) }
        ?: SnapBox(element.x, element.y, element.x + element.width / pw, element.y + element.height / ph)
}

/** A layer's content box in 0..1 of the page: a vector layer's line centres with Align to vector centre line, else its drawn pixels. */
private fun layerBox(canvas: InkCanvasView, layer: InkLayer?, page: InkPage, vectorCenter: Boolean): SnapBox? {
    layer ?: return null
    val vector = layer.vector?.takeIf { vectorCenter && it.strokes.isNotEmpty() }
    if (vector != null) return vectorCentreBox(vector.strokes)
    return canvas.layerContentPageBounds(layer.id)?.let { SnapBox(it.left, it.top, it.right, it.bottom) }
}

/** The box of [strokes]' centre lines in 0..1 of the page; their points are page fractions already. */
internal fun vectorCentreBox(strokes: List<app.inkloom.document.VectorStroke>): SnapBox? {
    val xs = strokes.flatMap { s -> (0 until s.pointCount).map(s::x) }; val ys = strokes.flatMap { s -> (0 until s.pointCount).map(s::y) }
    if (xs.isEmpty()) return null
    return SnapBox(xs.min(), ys.min(), xs.max(), ys.max())
}

private fun movedElement(element: PageElement, dx: Float, dy: Float): PageElement = when (element) {
    is PageElement.Text -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Sticky -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Shape -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Image -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Fill -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Link -> element.copy(x = element.x + dx, y = element.y + dy)
    is PageElement.Balloon -> element.copy(x = element.x + dx, y = element.y + dy)
}
