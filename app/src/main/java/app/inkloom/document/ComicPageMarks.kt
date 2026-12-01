package app.inkloom.document

import kotlin.math.max

/**
 * Comic page marks for export (CSP's Export settings > Output image: crop marks, inner border,
 * safety margins): shapes on a layer of their own on top, so every export format draws them. The
 * saved file never holds them.
 */
object ComicPageMarks {
    const val LAYER_ID = "comic-page-marks"

    /** Line width in millimetres, at least one pixel. */
    private const val LINE_MM = .1f
    private const val CROP_COLOR = 0xFF000000
    private const val INNER_COLOR = 0xFF2B3F7AL
    private const val SAFETY_COLOR = 0xFF6F86B8L

    /** [page] of [document] with [marks] drawn on it; unchanged when it is not a comic page or none is asked for. */
    fun stamped(document: InkDocument, page: InkPage, marks: ComicMarks): InkPage {
        if (!marks.cropMarks && !marks.innerBorder && !marks.safetyMargin) return page
        val setup = document.comic ?: return page
        if (document.kind == DocumentKind.PIXEL) return page
        val index = document.pages.indexOfFirst { it.id == page.id }.takeIf { it >= 0 } ?: return page
        val frames = ComicPageLayout.frames(setup, page, ComicPageLayout.bodySlot(document, index) ?: 0)
        val line = max(1f, ComicPageLayout.mmToPx(LINE_MM, page.dpi))
        val shapes = buildList {
            if (marks.cropMarks) ComicPageLayout.cropMarks(frames).forEach { (x1, y1, x2, y2) -> add(bar(page, x1, y1, x2, y2, line, CROP_COLOR)) }
            if (marks.innerBorder) listOfNotNull(frames.inner, frames.secondInner).forEach { add(outline(page, it, line, INNER_COLOR)) }
            if (marks.safetyMargin) listOfNotNull(frames.safe, frames.secondSafe).forEach { add(outline(page, it, line, SAFETY_COLOR)) }
        }.mapIndexed { i, shape -> shape.copy(id = "$LAYER_ID-${page.id}-$i") }
        if (shapes.isEmpty()) return page
        return page.copy(
            layers = page.layers.filter { it.id != LAYER_ID } + InkLayer(id = LAYER_ID, name = "Page marks", role = LayerRole.INK, locked = true),
            elements = page.elements.filter { it.layerId != LAYER_ID } + shapes,
        )
    }

    /** A straight mark from (x1, y1) to (x2, y2), page pixels, as a filled bar [width] thick. */
    private fun bar(page: InkPage, x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Long): PageElement.Shape {
        val left = minOf(x1, x2) - if (x1 == x2) width / 2f else 0f
        val top = minOf(y1, y2) - if (y1 == y2) width / 2f else 0f
        val right = max(x1, x2) + if (x1 == x2) width / 2f else 0f
        val bottom = max(y1, y2) + if (y1 == y2) width / 2f else 0f
        return PageElement.Shape(x = left / page.width, y = top / page.height, width = right - left, height = bottom - top,
            layerId = LAYER_ID, kind = ShapeKind.RECTANGLE, colorArgb = color, fillArgb = color, strokeWidth = 0f)
    }

    private fun outline(page: InkPage, rect: ComicRect, width: Float, color: Long) =
        PageElement.Shape(x = rect.left / page.width, y = rect.top / page.height, width = rect.width, height = rect.height,
            layerId = LAYER_ID, kind = ShapeKind.RECTANGLE, colorArgb = color, strokeWidth = width)
}
