package app.inkloom.ui

import app.inkloom.document.FrameBorder
import app.inkloom.document.FrameCornerEdit
import app.inkloom.document.FrameCut
import app.inkloom.document.FrameGeometry
import app.inkloom.document.FrameShapes
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text
import kotlin.math.abs

/**
 * The lines frames being drawn snap to (View > Snap > Snap to canvas edge/inner border): the page
 * edges, the trim and the inner borders, as vertical and horizontal page fractions.
 */
internal fun frameSnapLines(guides: app.inkloom.document.ComicPageFrames?, enabled: Boolean): Pair<List<Float>, List<Float>> {
    if (!enabled) return emptyList<Float>() to emptyList()
    val rects = listOfNotNull(guides?.trim, guides?.inner, guides?.secondInner)
    return (listOf(0f, 1f) + rects.flatMap { listOf(it.left, it.right) }) to (listOf(0f, 1f) + rects.flatMap { listOf(it.top, it.bottom) })
}

/** How far, in page units, frames across a gutter follow a dragged corner or edge. */
internal fun frameFollowDistance(settings: AppSettings): Float = maxOf(settings.frameHorizontalGutter, settings.frameVerticalGutter) * 1.5f + 2f

/**
 * The folder's frames after a frame tool gesture on a [pageWidth] × [pageHeight] page. Throws
 * IllegalArgumentException with a message for the user when the gesture changes nothing.
 */
internal fun framesAfter(border: FrameBorder, request: FrameEditRequest, settings: AppSettings, pageWidth: Float, pageHeight: Float): FrameBorder {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    fun gutterAcross(dx: Float, dy: Float) =
        // A cut that runs across the page leaves a top–bottom gutter; a cut down the page a left–right one.
        if (abs(dx * pageWidth) >= abs(dy * pageHeight)) settings.frameVerticalGutter else settings.frameHorizontalGutter
    fun added(frame: app.inkloom.document.ComicFrame?) =
        border.copy(frames = border.frames + (frame ?: throw IllegalArgumentException(tr("The frame is too small", "分格太小"))))
    fun replaced(x: Float, y: Float, x2: Float, y2: Float, cut: (Int) -> List<app.inkloom.document.ComicFrame>?): FrameBorder {
        val index = FrameGeometry.frameAt(border.frames, x, y) ?: FrameGeometry.frameAt(border.frames, (x + x2) / 2f, (y + y2) / 2f)
            ?: throw IllegalArgumentException(tr("Start dividing inside a frame", "请从分格内开始分割"))
        val pieces = cut(index) ?: throw IllegalArgumentException(tr("The line must cross the frame", "分割线必须穿过分格"))
        return border.copy(frames = border.frames.take(index) + pieces + border.frames.drop(index + 1))
    }
    return when (request) {
        is FrameEditRequest.Divide -> replaced(request.x1, request.y1, request.x2, request.y2) { index ->
            FrameGeometry.divide(border.frames[index], request.x1, request.y1, request.x2, request.y2,
                gutterAcross(request.x2 - request.x1, request.y2 - request.y1), pageWidth, pageHeight)
        }
        is FrameEditRequest.Cut -> {
            val first = request.points.firstOrNull() ?: throw IllegalArgumentException(tr("The line must cross the frame", "分割线必须穿过分格"))
            val last = request.points.last()
            val inside = request.points.firstOrNull { (x, y) -> FrameGeometry.frameAt(border.frames, x, y) != null } ?: first
            replaced(inside.first, inside.second, last.first, last.second) { index ->
                FrameCut.split(border.frames[index], request.points, request.gap ?: gutterAcross(last.first - first.first, last.second - first.second), pageWidth, pageHeight)
            }
        }
        is FrameEditRequest.Restyle -> border.copy(drawBorder = request.drawBorder, lineWidth = request.lineWidth, colorArgb = request.colorArgb)
        is FrameEditRequest.AddRectangle -> border.copy(frames = border.frames + turned(FrameGeometry.rectangle(request.left, request.top, request.right, request.bottom).copy(rough = request.rough), request.angle, pageWidth, pageHeight))
        is FrameEditRequest.AddEllipse -> added(FrameShapes.ellipse(request.left, request.top, request.right, request.bottom, pageWidth, pageHeight)?.let { turned(it, request.angle, pageWidth, pageHeight) })
        is FrameEditRequest.AddPolygon -> added(FrameShapes.polygon(request.points, pageWidth, pageHeight))
        is FrameEditRequest.Move -> border.copy(frames = FrameCornerEdit.moved(border.frames, request.handle, request.dx, request.dy,
            frameFollowDistance(settings), pageWidth, pageHeight, settings.frameGutterKeep))
        is FrameEditRequest.ExtendToEdge -> border.copy(frames = FrameCornerEdit.extendedToEdge(border.frames, request.frameId, request.index, pageWidth, pageHeight))
        is FrameEditRequest.Rotate -> border.copy(frames = border.frames.map {
            if (it.id == request.frameId) app.inkloom.document.FrameRotation.rotated(it, request.radians, pageWidth, pageHeight) else it
        })
        is FrameEditRequest.Scale -> border.copy(frames = app.inkloom.document.FrameTransform.replaced(border.frames, request.frameId) {
            app.inkloom.document.FrameTransform.scaled(it, request.sx, request.sy, request.anchorX, request.anchorY)
        })
        is FrameEditRequest.Translate -> border.copy(frames = app.inkloom.document.FrameTransform.replaced(border.frames, request.frameId) {
            app.inkloom.document.FrameTransform.moved(it, request.dx, request.dy)
        })
    }
}

/** Adjust angle after fixed: [frame] turned by [angle] radians about its centre, or as it is. */
private fun turned(frame: app.inkloom.document.ComicFrame, angle: Float, pageWidth: Float, pageHeight: Float) =
    if (angle == 0f) frame else app.inkloom.document.FrameRotation.rotated(frame, angle, pageWidth, pageHeight)
