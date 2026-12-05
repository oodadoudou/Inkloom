package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorLinePick
import app.inkloom.settings.ObjectSelectionMode

/**
 * CSP's Object tool on a vector layer: the lines picked on one layer. A tap picks the line under
 * it as the Selection mode says (adding toggles it), a tap away from lines clears in New selection.
 * A drag from a picked line's control point moves that point, a drag from a line moves it (with the
 * other picked lines when it is picked), and with Select area by dragging a drag from nothing picks
 * the lines the rectangle touches. Remove from selection never moves: its drags pick by area.
 * Picked lines draw highlighted with their control points as handles.
 */
internal class VectorLinePicker {
    private var layerId: String? = null
    private var ids: Set<String> = emptySet()
    /** Handle size in dp (Preferences > Tool > Handle size); 6 is the size the handles had. */
    var handleDp = 6f
    /** Told the picked ids whenever they change. */
    var onChanged: (Set<String>) -> Unit = {}
    /** The Object tool's Selection mode and Select area by dragging. */
    var objectTool: () -> app.inkloom.settings.ObjectToolSettings = { ActiveCanvasPreferences.value.objectTool }

    /** Select area by dragging with Layer as its target: told the rectangle (page fractions) and the add modifier. */
    var onLayerArea: (FloatArray, Boolean) -> Unit = { _, _ -> }
    /** Control points picked by area (Control point target), as frame pixel positions keyed "x:y". */
    private var points: Set<String> = emptySet()

    private enum class Drag { POINT, POINTS, MOVE, AREA }
    private class Contact(val layer: String, val drag: Drag, val ids: Set<String>, val startX: Float, val startY: Float, val slop: Float, val adding: Boolean) {
        var x = startX; var y = startY
        val moved get() = kotlin.math.hypot(x - startX, y - startY) > slop
    }
    private var contact: Contact? = null

    /** A contact starts at (px, py) in frame pixels on [layer]'s lines. */
    fun begin(layer: String, content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, slop: Float, adding: Boolean) {
        val picked = current(layer, content)
        val onHandle = VectorLinePick.handles(content, frame, picked).any { (x, y) -> kotlin.math.hypot(x - px, y - py) <= slop }
        val hit = VectorLinePick.hit(content, frame, px, py, slop)
        val mode = objectTool().selectionMode
        val moving = hit != null && mode != ObjectSelectionMode.REMOVE
        val onPicked = picked.isNotEmpty() && VectorAreaPoints.positions(points).any { (x, y) -> kotlin.math.hypot(x - px, y - py) <= slop }
        if (!onPicked) points = emptySet()
        contact = when {
            onPicked && mode != ObjectSelectionMode.REMOVE -> Contact(layer, Drag.POINTS, picked, px, py, slop, adding)
            onHandle -> Contact(layer, Drag.POINT, picked, px, py, slop, adding)
            moving -> Contact(layer, Drag.MOVE, if (hit in picked) picked else mode.applied(picked, setOf(hit!!), adding) + hit, px, py, slop, adding)
            else -> Contact(layer, Drag.AREA, picked, px, py, slop, adding)
        }
    }

    fun move(px: Float, py: Float) { contact?.let { it.x = px; it.y = py } }

    val dragging: Boolean get() = contact != null

    /** The lines as the contact would leave them; [content] when it moves nothing. */
    private fun edited(contact: Contact, content: VectorLayerContent, frame: VectorFrame): VectorLayerContent = when {
        !contact.moved -> content
        contact.drag == Drag.MOVE -> VectorLinePick.translated(content, frame, contact.ids, contact.x - contact.startX, contact.y - contact.startY)
        contact.drag == Drag.POINTS -> VectorAreaPoints.moved(content, frame, contact.ids, VectorAreaPoints.positions(points), contact.x - contact.startX, contact.y - contact.startY)
        contact.drag == Drag.POINT -> snappedPoint(contact, content, frame).let { (x, y) -> VectorLinePick.movedPoint(content, frame, contact.ids,
            app.inkloom.document.VectorGesturePath(listOf(contact.startX, contact.startY, 1f, x, y, 1f)), contact.slop) }
        else -> content
    }

    /** View > Snap > Snap between control points: a dragged point lands on another line's control point near it. */
    private fun snappedPoint(contact: Contact, content: VectorLayerContent, frame: VectorFrame): Pair<Float, Float> {
        if (!ActiveViewSnap.value.snapBetweenControlPoints) return contact.x to contact.y
        val points = VectorLinePick.handles(content, frame, content.strokes.mapTo(hashSetOf()) { it.id })
            .filter { (x, y) -> kotlin.math.hypot(x - contact.startX, y - contact.startY) > contact.slop }
        val near = points.minByOrNull { (x, y) -> kotlin.math.hypot(x - contact.x, y - contact.y) } ?: return contact.x to contact.y
        return if (kotlin.math.hypot(near.first - contact.x, near.second - contact.y) <= contact.slop * 2f) near.first to near.second else contact.x to contact.y
    }

    /**
     * Ends the contact at (px, py): a tap picks as [pick] does; a drag returns the lines it changed
     * (null when it changed none) and leaves the dragged or enclosed lines picked.
     */
    fun end(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float): VectorLayerContent? {
        val finished = contact ?: return null
        contact = null
        finished.x = px; finished.y = py
        if (!finished.moved) { pick(finished.layer, content, frame, px, py, finished.slop, finished.adding); return null }
        val tool = objectTool()
        val target = tool.areaDragTarget.takeIf { tool.areaDrag && finished.drag == Drag.AREA }
        if (target == app.inkloom.settings.ObjectAreaTarget.LAYER) {
            onLayerArea(floatArrayOf(finished.startX / frame.width, finished.startY / frame.height, px / frame.width, py / frame.height), finished.adding)
            return null
        }
        val next = when {
            target == app.inkloom.settings.ObjectAreaTarget.CONTROL_POINT -> {
                points = tool.selectionMode.applied(points, VectorAreaPoints.inRectangle(content, frame, finished.startX, finished.startY, px, py), finished.adding)
                VectorAreaPoints.lines(content, frame, points)
            }
            target != null -> tool.selectionMode.applied(finished.ids, VectorLinePick.inRectangle(content, frame, finished.startX, finished.startY, px, py), finished.adding)
            else -> finished.ids
        }
        layerId = finished.layer
        if (next != ids) { ids = next; onChanged(next) }
        val edited = edited(finished, content, frame)
        if (finished.drag == Drag.POINTS) points = VectorAreaPoints.shifted(points, px - finished.startX, py - finished.startY)
        return edited.takeUnless { it === content }
    }

    fun cancelContact() { contact = null }

    /** Picks at (px, py) in frame pixels on [layer]'s lines; returns the ids now picked. */
    fun pick(layer: String, content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, slop: Float, adding: Boolean): Set<String> {
        points = emptySet()
        val before = current(layer, content)
        val next = objectTool().selectionMode.applied(before, setOfNotNull(VectorLinePick.hit(content, frame, px, py, slop)), adding)
        layerId = layer; ids = next
        if (next != before) onChanged(next)
        return next
    }

    /** The picked lines still on [layer]; empty when another layer was picked on. */
    fun current(layer: String, content: VectorLayerContent?): Set<String> {
        if (layer != layerId || content == null) return emptySet()
        val present = content.strokes.mapTo(hashSetOf()) { it.id }
        return ids.filterTo(linkedSetOf()) { it in present }
    }

    /** Picks exactly [picked] on [layer] (Select > Select overlapping vectors, a paste). */
    fun set(layer: String, picked: Set<String>) {
        contact = null; points = emptySet()
        val changed = layer != layerId || picked != ids
        layerId = layer; ids = picked
        if (changed) onChanged(picked)
    }

    fun clear() {
        points = emptySet()
        if (ids.isEmpty()) return
        ids = emptySet(); layerId = null
        onChanged(ids)
    }

    /** Highlights the picked lines of [content] and their handles, in page view coordinates. */
    fun draw(canvas: Canvas, layer: String, content: VectorLayerContent?, frame: VectorFrame, viewWidth: Int, viewHeight: Int, scale: Float) {
        val sx = viewWidth / frame.width.toFloat(); val sy = viewHeight / frame.height.toFloat()
        contact?.takeIf { it.layer == layer && it.drag == Drag.AREA && it.moved && objectTool().areaDrag }?.let { area ->
            linePaint.strokeWidth = 1.2f * scale
            canvas.drawRect(minOf(area.startX, area.x) * sx, minOf(area.startY, area.y) * sy,
                maxOf(area.startX, area.x) * sx, maxOf(area.startY, area.y) * sy, linePaint)
        }
        val active = contact?.takeIf { it.layer == layer && it.drag != Drag.AREA }
        val shown = if (content != null && active != null) edited(active, content, frame) else content
        val picked = active?.ids ?: current(layer, content)
        val content = shown
        if (content == null || picked.isEmpty()) return
        linePaint.strokeWidth = 1.5f * scale
        content.strokes.filter { it.id in picked }.forEach { stroke ->
            val path = Path()
            for (i in 0 until stroke.pointCount) {
                val x = frame.pixelX(stroke.x(i)) * sx; val y = frame.pixelY(stroke.y(i)) * sy
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }
        val half = 3.5f * scale * handleDp / 6f
        handleOutline.strokeWidth = 1.2f * scale
        VectorLinePick.handles(content, frame, picked).forEach { (x, y) ->
            canvas.drawRect(x * sx - half, y * sy - half, x * sx + half, y * sy + half, handleFill)
            canvas.drawRect(x * sx - half, y * sy - half, x * sx + half, y * sy + half, handleOutline)
        }
        // The control points picked by area, filled; moved with the drag while one is dragged.
        val dx = if (active?.drag == Drag.POINTS && active.moved) active.x - active.startX else 0f
        val dy = if (active?.drag == Drag.POINTS && active.moved) active.y - active.startY else 0f
        VectorAreaPoints.positions(points).forEach { (x, y) ->
            canvas.drawRect((x + dx) * sx - half, (y + dy) * sy - half, (x + dx) * sx + half, (y + dy) * sy + half, linePaint.also { it.style = Paint.Style.FILL })
        }
        linePaint.style = Paint.Style.STROKE
    }

    private companion object {
        const val ACCENT = 0xFF2F80ED.toInt()
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; style = Paint.Style.STROKE }
        val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val handleOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; style = Paint.Style.STROKE }
    }
}
