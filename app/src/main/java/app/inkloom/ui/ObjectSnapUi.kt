package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import app.inkloom.document.InkPage
import app.inkloom.document.ObjectSnap
import app.inkloom.document.PageElement
import app.inkloom.document.SnapBox
import app.inkloom.document.SnapResult
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ViewSnapSettings
import app.inkloom.settings.viewSnapSettings

/** The View > Snap switches now, for code outside composition (the transform), and the guides a dragged object snapped to. */
internal object ActiveViewSnap {
    @Volatile var value: ViewSnapSettings = ViewSnapSettings()
    /** Snapped lines in 0..1 of the page while an object is dragged; null when none. */
    var guideX by mutableStateOf<Float?>(null)
    var guideY by mutableStateOf<Float?>(null)
    /** The page's trim and default (inner) borders, 0..1 of the page, which objects snap to with the canvas. */
    @Volatile var borders: List<SnapBox> = emptyList()
    val borderXs: List<Float> get() = borders.flatMap { listOf(it.left, it.centerX, it.right) }
    val borderYs: List<Float> get() = borders.flatMap { listOf(it.top, it.centerY, it.bottom) }
}

/** The screen distance within which a dragged object snaps. */
internal const val OBJECT_SNAP_PX = 12f

/**
 * The shift that snaps [element] moved by ([dx], [dy]) (0..1 of the page) as View > Snap says: to
 * the other objects of [page] and the canvas. A text snaps only when the Text tool's Snap is on.
 */
internal fun snappedElementMove(element: PageElement, page: InkPage, dx: Float, dy: Float, settings: AppSettings, canvasWidthPx: Float): SnapResult {
    val view = settings.viewSnapSettings
    if (element is PageElement.Text && !settings.textTool.more.objectSnap) return SnapResult()
    if (!view.snapBetweenObjects && !view.objectsSnapToBorders) return SnapResult()
    fun box(e: PageElement) = SnapBox(e.x * page.width, e.y * page.height, e.x * page.width + e.width, e.y * page.height + e.height)
    val others = if (view.snapBetweenObjects) page.elements.filter { it.id != element.id }.map(::box) else emptyList()
    val canvas = SnapBox(0f, 0f, page.width, page.height).takeIf { view.objectsSnapToBorders }
    // The default border snaps like the canvas edges.
    val borders = if (view.objectsSnapToBorders) ActiveViewSnap.borders.map { SnapBox(it.left * page.width, it.top * page.height, it.right * page.width, it.bottom * page.height) } else emptyList()
    val snapped = ObjectSnap.snap(box(element).moved(dx * page.width, dy * page.height), others + borders, canvas, OBJECT_SNAP_PX / canvasWidthPx.coerceAtLeast(1f) * page.width)
    return SnapResult(snapped.dx / page.width, snapped.dy / page.height, snapped.guideX?.div(page.width), snapped.guideY?.div(page.height))
}

/** The lines a dragged object snapped to, across the page, when View > Snap > Show guides when snapping is on. */
@Composable
internal fun ObjectSnapGuideLayer(settings: AppSettings, modifier: Modifier, guides: app.inkloom.document.ComicPageFrames? = null) {
    val view = settings.viewSnapSettings
    SideEffect {
        ActiveViewSnap.value = view
        ActiveViewSnap.borders = listOfNotNull(guides?.trim, guides?.inner, guides?.secondInner).map { SnapBox(it.left, it.top, it.right, it.bottom) }
    }
    if (!view.showSnapGuides) return
    val x = ActiveViewSnap.guideX
    val y = ActiveViewSnap.guideY
    if (x == null && y == null) return
    Canvas(modifier) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
        x?.let { drawLine(GUIDE, Offset(it * size.width, 0f), Offset(it * size.width, size.height), 1.5f, pathEffect = dash) }
        y?.let { drawLine(GUIDE, Offset(0f, it * size.height), Offset(size.width, it * size.height), 1.5f, pathEffect = dash) }
    }
}

private val GUIDE = Color(0xFF3D8BFF)
