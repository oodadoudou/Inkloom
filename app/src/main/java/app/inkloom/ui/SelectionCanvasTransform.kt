package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import app.inkloom.engine.v5.tools.*
import kotlin.math.*

internal enum class SelectionAlignmentReference { CANVAS, ACTIVE_LAYER, SELECTION, GUIDES, AUTO }

internal data class SelectionTransformUiState(val pose: SelectionTransformPose, val mode: SelectionTransformMode, val snapping: Boolean = false, val magnetics: Boolean = false, val snapDistance: Float = 12f, val mixed: Boolean = false, val layerCount: Int = 1, val alignmentReference: SelectionAlignmentReference = SelectionAlignmentReference.CANVAS, val pivotX: Float = pose.centerX, val pivotY: Float = pose.centerY, val pivotEditing: Boolean = false, val resolvedAlignmentReference: SelectionAlignmentReference = alignmentReference,
    val original: SelectionTransformPose = pose, val keepOriginal: Boolean = false, val frameOnly: Boolean = false)

/** Geometry owns the draft; its callback always samples the original raster and selection. */
internal class SelectionCanvasTransform(
    val original: SelectionTransformPose,
    private val rasterWidth: Int,
    private val rasterHeight: Int,
    private val density: Float,
    private val changed: (SelectionTransformPose) -> Unit,
    private val rejected: () -> Unit = {},
    private val pivotChanged: () -> Unit = {},
) {
    var pose = original
        private set
    var mode = SelectionTransformMode.FREEFORM
    /** Handle radius in dp (Preferences > Tool > Handle size). */
    var handleDp = 6f
    var pivotEditing = false
    /** Turning turns the box alone: the picture stays, and scaling then follows the box's sides. */
    var frameOnly = false
    /** [frameOnly] while its key is held. */
    var frameKeyHeld = false
    private var frameTurn = false
    /** The size 100 % stands for along the box's sides; a turned box has its own. */
    var fullSize = original.width to original.height
        private set
    private var startFullSize = fullSize
    var snapping = false
    var magnetics = false
    var snapDistance = 12f
    var contentTargets: List<Pair<Float,Float>> = emptyList()
    var pivotX = original.centerX
        private set
    var pivotY = original.centerY
        private set
    private var startPivotX = pivotX
    private var startPivotY = pivotY
    private var pivotDragging = false
    private var guideX: Float? = null
    private var guideY: Float? = null
    private var meshNode = -1
    private val puppetPins = linkedSetOf<Int>()
    private var start = original
    private var node = SelectionTransformNode.MOVE
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    /** A drag that began outside the box: it turns the box (Free transform, Rotate) or does nothing (Scale). */
    private var outsideTurn = false
    private var outsideIdle = false
    private var navigating = false
    /** A handle, the box or the space around it is being dragged. */
    val gestureActive: Boolean get() = dragging
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun replace(next: SelectionTransformPose) {
        if (next == pose) return
        // Pins are mesh node numbers: a mesh of another size has other nodes under them.
        if (next.meshColumns != pose.meshColumns || next.meshRows != pose.meshRows) puppetPins.clear()
        pose = next
        changed(next)
    }
    /** What the scale fields measure against. */
    val scaleOriginal: SelectionTransformPose get() = original.copy(width = fullSize.first, height = fullSize.second)
    /** Whether ([x], [y]) in raster pixels lies inside what is shown round the picture. */
    fun covers(x: Float, y: Float) = if (mode.cornerHandles || mode.meshHandles) pose.contains(x, y) else pose.frameContains(x, y)
    fun reset() { fullSize = original.width to original.height; pivotX = original.centerX; pivotY = original.centerY; replace(original); pivotChanged() }
    /** Rotate 90°: a quarter turn about the box's centre; the reference point turns with the box. */
    fun rotate90(clockwise: Boolean) {
        val next = pose.rotated90(clockwise)
        val turned = SelectionTransformPose.rotate(pivotX - pose.centerX, pivotY - pose.centerY, if (clockwise) 90f else -90f)
        pivotX = next.centerX + turned.first; pivotY = next.centerY + turned.second
        replace(next)
        pivotChanged()
    }
    /**
     * Flip horizontal or vertical, as seen on the screen, about the box's centre: a turned box
     * mirrors left to right (or top to bottom) and its turn reverses.
     */
    fun flip(horizontal: Boolean) {
        val mirrored = pose.copy(angle = (360f - pose.angle).mod(360f))
        replace(pose.withPose(if (horizontal) mirrored.copy(flippedX = !pose.flippedX) else mirrored.copy(flippedY = !pose.flippedY)))
    }
    fun resetPivot() { pivotX = pose.centerX; pivotY = pose.centerY; pivotChanged() }
    fun setGeometry(x: Float, y: Float, width: Float, height: Float, angle: Float) {
        if (!listOf(x, y, width, height, angle).all(Float::isFinite) || width < 1f || height < 1f) return
        val anchored = anchoredPose(pose, pose.copy(width = width, height = height, angle = angle.mod(360f)), pivotX, pivotY)
        val dx = x - (anchored.centerX - anchored.width / 2f)
        val dy = y - (anchored.centerY - anchored.height / 2f)
        val moved = anchored.withPose(anchored.copy(centerX = anchored.centerX + dx,
            centerY = anchored.centerY + dy))
        pivotX += dx; pivotY += dy
        replace(moved)
        pivotChanged()
    }
    private fun anchoredPose(start: SelectionTransformPose, next: SelectionTransformPose,
                             anchorX: Float, anchorY: Float): SelectionTransformPose {
        val local = SelectionTransformPose.rotate(start.centerX - anchorX, start.centerY - anchorY, -start.angle)
        val rotated = SelectionTransformPose.rotate(local.first * next.width / start.width,
            local.second * next.height / start.height, next.angle)
        // A distorted quad (or mesh) follows from where it started, so turning or resizing carries it along.
        return start.withPose(next.copy(centerX = anchorX + rotated.first, centerY = anchorY + rotated.second))
    }
    /** Typed scale ratio (percent of the original) and angle, about the reference point. */
    fun setScale(widthPercent: Float, heightPercent: Float, angle: Float) {
        val next = pose.scaledAbout(pivotX, pivotY, fullSize.first * widthPercent / 100f, fullSize.second * heightPercent / 100f, angle) ?: return
        replace(next)
    }
    fun setMeshDensity(columns: Int, rows: Int) = replace(pose.withMeshDensity(columns, rows))
    /** Turns to [next]; a mesh or lattice opens with [divisions] along a side unless the picture already has its points. */
    fun changeMode(next: SelectionTransformMode, divisions: Int) {
        mode = next
        if (!next.meshHandles) return
        val surface = if (next == SelectionTransformMode.LATTICE) SelectionMeshSurface.PULLED else SelectionMeshSurface.THROUGH
        val turned = pose.withMeshSurface(surface)
        replace(if (turned.mesh == null && next != SelectionTransformMode.PUPPET) turned.withMeshDensity(divisions + 1, divisions + 1) else turned)
    }
    fun skewBy(horizontalPixels: Float, verticalPixels: Float): Boolean {
        if (!horizontalPixels.isFinite() || !verticalPixels.isFinite()) return false
        val horizontal = pose.skew(SelectionTransformNode.TOP, horizontalPixels, 0f) ?: return false
        val next = horizontal.skew(SelectionTransformNode.LEFT, 0f, verticalPixels) ?: return false
        replace(next)
        return true
    }
    fun clearPuppetPins() { puppetPins.clear(); reset() }
    fun alignToBounds(alignment: SelectionAlignment, referenceLeft: Float, referenceTop: Float,
                      referenceRight: Float, referenceBottom: Float) {
        val corners = pose.sourceCorners()
        val left = corners.minOf { it.first }; val right = corners.maxOf { it.first }
        val top = corners.minOf { it.second }; val bottom = corners.maxOf { it.second }
        val dx = when (alignment) {
            SelectionAlignment.LEFT -> referenceLeft - left
            SelectionAlignment.HORIZONTAL_CENTER -> (referenceLeft + referenceRight - left - right) / 2f
            SelectionAlignment.RIGHT -> referenceRight - right
            else -> 0f
        }
        val dy = when (alignment) {
            SelectionAlignment.TOP -> referenceTop - top
            SelectionAlignment.VERTICAL_CENTER -> (referenceTop + referenceBottom - top - bottom) / 2f
            SelectionAlignment.BOTTOM -> referenceBottom - bottom
            else -> 0f
        }
        nudge(dx, dy)
        guideX = when (alignment) {
            SelectionAlignment.LEFT -> referenceLeft
            SelectionAlignment.HORIZONTAL_CENTER -> (referenceLeft + referenceRight) / 2f
            SelectionAlignment.RIGHT -> referenceRight
            else -> null
        }
        guideY = when (alignment) {
            SelectionAlignment.TOP -> referenceTop
            SelectionAlignment.VERTICAL_CENTER -> (referenceTop + referenceBottom) / 2f
            SelectionAlignment.BOTTOM -> referenceBottom
            else -> null
        }
    }
    fun nudge(dx: Float, dy: Float) {
        pivotX += dx; pivotY += dy
        replace(pose.withPose(pose.copy(centerX=pose.centerX+dx, centerY=pose.centerY+dy)))
    }
    fun cancelGesture() {
        if (dragging) { dragging = false; fullSize = startFullSize; pivotX = startPivotX; pivotY = startPivotY; replace(start); pivotChanged() }
    }

    /** Takes over a drag that began at ([fromX], [fromY]) and is now at ([x], [y]), in view units, as a move of the box. */
    fun beginMove(fromX: Float, fromY: Float, x: Float, y: Float, w: Int, h: Int) {
        val scaleX = rasterWidth / w.coerceAtLeast(1).toFloat(); val scaleY = rasterHeight / h.coerceAtLeast(1).toFloat()
        start = pose; startX = fromX * scaleX; startY = fromY * scaleY; dragging = true; navigating = false
        startPivotX = pivotX; startPivotY = pivotY; startFullSize = fullSize; frameTurn = false
        pivotDragging = false; meshNode = -1; outsideTurn = false; outsideIdle = false
        node = SelectionTransformNode.MOVE
        nudge((x - fromX) * scaleX, (y - fromY) * scaleY)
    }

    fun touch(event: MotionEvent, x: Float, y: Float, w: Int, h: Int, zoom: Float): Boolean {
        if (event.pointerCount > 1) { cancelGesture(); navigating = true; return false }
        if (navigating) {
            if (event.actionMasked in listOf(MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)) navigating = false
            return false
        }
        val px = x * rasterWidth / w.coerceAtLeast(1)
        val py = y * rasterHeight / h.coerceAtLeast(1)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = pose; startX = px; startY = py; dragging = true
                startPivotX = pivotX; startPivotY = pivotY; startFullSize = fullSize
                val radius = min(24f * density / zoom.coerceAtLeast(.1f),
                    min(pose.width * w / rasterWidth, pose.height * h / rasterHeight) * .3f).coerceAtLeast(6f * density / zoom.coerceAtLeast(.1f))
                pivotDragging = pivotEditing && hypot(pivotX * w / rasterWidth - x, pivotY * h / rasterHeight - y) <= radius
                meshNode = if (mode.meshHandles) pose.lattice().indices.minByOrNull {
                    val p=pose.lattice()[it]; hypot(p.first*w/rasterWidth-x,p.second*h/rasterHeight-y)
                } ?: -1 else -1
                if (mode == SelectionTransformMode.PUPPET && meshNode >= 0) puppetPins += meshNode
                node = handles(w, h, zoom).minByOrNull { hypot(it.second.first - x, it.second.second - y) }
                    ?.takeIf { hypot(it.second.first - x, it.second.second - y) <= radius }?.first ?: SelectionTransformNode.MOVE
                // Outside the box: Free transform and Rotate turn it, Scale leaves it be.
                val beyond = node == SelectionTransformNode.MOVE && !pivotDragging && !covers(px, py)
                outsideTurn = beyond && (mode == SelectionTransformMode.FREEFORM || mode == SelectionTransformMode.UNIFORM || mode == SelectionTransformMode.ROTATE)
                outsideIdle = beyond && mode == SelectionTransformMode.SCALE
                val turnsFrame = (frameOnly || frameKeyHeld) && !mode.cornerHandles && !mode.meshHandles && !pivotDragging
                if (turnsFrame && outsideIdle) { outsideIdle = false; outsideTurn = true }
                if (outsideTurn) node = SelectionTransformNode.ROTATE
                frameTurn = turnsFrame && (node == SelectionTransformNode.ROTATE || (mode == SelectionTransformMode.ROTATE && node != SelectionTransformNode.MOVE))
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (dragging) {
                val dx=px-startX; val dy=py-startY
                guideX=null; guideY=null
                if (pivotDragging) {
                    pivotX = startPivotX + dx; pivotY = startPivotY + dy
                    pivotChanged()
                    if (event.actionMasked == MotionEvent.ACTION_UP) { dragging = false; pivotDragging = false }
                    return true
                }
                val tap=event.actionMasked==MotionEvent.ACTION_UP && hypot(dx*w/rasterWidth,dy*h/rasterHeight)*zoom < 3*density
                val outside=startX < start.centerX-start.width/2 || startX > start.centerX+start.width/2 || startY < start.centerY-start.height/2 || startY > start.centerY+start.height/2
                if(tap && outside && !mode.meshHandles && (node==SelectionTransformNode.MOVE || outsideTurn)) {
                    val vx=startX-start.centerX; val vy=startY-start.centerY
                    replace(start); if(abs(vx/start.width)>abs(vy/start.height)) nudge(sign(vx),0f) else nudge(0f,sign(vy))
                } else if (frameTurn) {
                    val delta = atan2(py - start.centerY, px - start.centerX) - atan2(startY - start.centerY, startX - start.centerX)
                    val next = start.withFrameAngle(start.angle + Math.toDegrees(delta.toDouble()).toFloat())
                    // The picture was not scaled: the fields go on showing the scale they showed.
                    fullSize = next.width * startFullSize.first / start.width to next.height * startFullSize.second / start.height
                    replace(next)
                } else if (outsideIdle) {
                    // Scale: dragging around the box does nothing.
                } else if ((mode == SelectionTransformMode.WARP || mode == SelectionTransformMode.LATTICE) && meshNode >= 0) {
                    replace(start.warp(meshNode,dx,dy))
                } else if (mode == SelectionTransformMode.PUPPET && meshNode >= 0) {
                    replace(start.puppetWarp(meshNode, dx, dy, puppetPins - meshNode))
                } else if (mode.cornerHandles) {
                    val next = when (mode) {
                        SelectionTransformMode.DISTORT -> start.distort(node, px-startX, py-startY)
                        SelectionTransformMode.EDGE_DISTORT -> start.edgeDistort(node, px-startX, py-startY)
                        SelectionTransformMode.PERSPECTIVE -> start.perspective(node, px-startX, py-startY)
                        else -> start.skew(node, px-startX, py-startY)
                    }
                    if (next != null) replace(next) else if (event.actionMasked == MotionEvent.ACTION_UP) rejected()
                } else {
                    var tx=px; var ty=py
                    if(node==SelectionTransformNode.MOVE && magnetics && hypot(dx,dy)>0) {
                        val angle=round(atan2(dy,dx)/(PI/12)).toFloat()*(PI/12).toFloat()
                        val length=dx*cos(angle)+dy*sin(angle); tx=startX+length*cos(angle); ty=startY+length*sin(angle)
                    }
                    var next = if (mode == SelectionTransformMode.SCALE && node == SelectionTransformNode.ROTATE) start
                    else if (node == SelectionTransformNode.ROTATE || (mode == SelectionTransformMode.ROTATE && node != SelectionTransformNode.MOVE)) {
                        val delta = atan2(ty - startPivotY, tx - startPivotX) -
                            atan2(startY - startPivotY, startX - startPivotX)
                        anchoredPose(start, start.copy(angle = (start.angle + Math.toDegrees(delta.toDouble()).toFloat()).mod(360f)), startPivotX, startPivotY)
                    } else start.drag(node,startX,startY,tx,ty,mode)
                    if(snapping && node==SelectionTransformNode.MOVE) {
                        val q=next.mesh ?: next.sourceCorners()
                        fun snap(values: List<Float>, targets: List<Float>, threshold: Float): Pair<Float,Float>? =
                            values.flatMap { v -> targets.map { t -> (t-v) to t } }.minByOrNull { abs(it.first) }?.takeIf { abs(it.first)<=threshold }
                        // View > Snap: the canvas while Snap to canvas is on for objects, the other content while Snap between objects is.
                        val view=ActiveViewSnap.value
                        val canvasX=if(view.objectsSnapToBorders) listOf(0f,rasterWidth/2f,rasterWidth.toFloat())+ActiveViewSnap.borderXs.map { it*rasterWidth } else emptyList()
                        val canvasY=if(view.objectsSnapToBorders) listOf(0f,rasterHeight/2f,rasterHeight.toFloat())+ActiveViewSnap.borderYs.map { it*rasterHeight } else emptyList()
                        val objects=if(view.snapBetweenObjects) contentTargets else emptyList()
                        val sx=snap(listOf(q.minOf { it.first },q.maxOf { it.first },next.centerX),canvasX+objects.map { it.first },snapDistance/zoom*rasterWidth/w)
                        val sy=snap(listOf(q.minOf { it.second },q.maxOf { it.second },next.centerY),canvasY+objects.map { it.second },snapDistance/zoom*rasterHeight/h)
                        guideX=sx?.second; guideY=sy?.second
                        next=next.withPose(next.copy(centerX=next.centerX+(sx?.first ?: 0f),centerY=next.centerY+(sy?.first ?: 0f)))
                    }
                    // A normal handle drag keeps its opposite edge/corner fixed. The reference
                    // point controls rotation; resizing from it is a separate modifier gesture.
                    if (node != SelectionTransformNode.MOVE && node != SelectionTransformNode.ROTATE) {
                        val local = SelectionTransformPose.rotate(startPivotX - start.centerX,
                            startPivotY - start.centerY, -start.angle)
                        val mapped = SelectionTransformPose.rotate(
                            local.first * next.width / start.width,
                            local.second * next.height / start.height, next.angle)
                        pivotX = next.centerX + mapped.first
                        pivotY = next.centerY + mapped.second
                        pivotChanged()
                    }
                    replace(next)
                    if (node == SelectionTransformNode.MOVE) {
                        pivotX = startPivotX + next.centerX - start.centerX
                        pivotY = startPivotY + next.centerY - start.centerY
                        pivotChanged()
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) { dragging = false; outsideTurn = false; outsideIdle = false }
            }
            MotionEvent.ACTION_CANCEL -> { cancelGesture(); outsideTurn = false; outsideIdle = false }
        }
        return true
    }

    private fun handles(w: Int, h: Int, zoom: Float) = SelectionTransformNode.entries.filter { it != SelectionTransformNode.MOVE && (!mode.cornerHandles || it != SelectionTransformNode.ROTATE) }.map { node ->
        val point = if (mode.cornerHandles) {
            val q = pose.sourceCorners()
            val index = SelectionTransformNode.entries.indexOf(node)
            if (index % 2 == 0) q[index/2] else {
                val a=q[index/2]; val b=q[(index/2+1)%4]
                (a.first+b.first)/2 to (a.second+b.second)/2
            }
        } else pose.point(node.x, node.y)
        var x = point.first * w / rasterWidth; var y = point.second * h / rasterHeight
        if (node == SelectionTransformNode.ROTATE) {
            val offset = SelectionTransformPose.rotate(0f, -32f * density / zoom.coerceAtLeast(.1f), pose.angle)
            x += offset.first; y += offset.second
        }
        node to (x to y)
    }

    /** A control net's straight lines, those to the point being dragged lighter. */
    private fun drawNet(canvas: Canvas, net: List<Pair<Float, Float>>, w: Int, h: Int) {
        val ink = paint.color
        fun line(from: Int, to: Int) {
            paint.color = if (dragging && (from == meshNode || to == meshNode)) MESH_PULLED_LINE else ink
            canvas.drawLine(net[from].first * w / rasterWidth, net[from].second * h / rasterHeight,
                net[to].first * w / rasterWidth, net[to].second * h / rasterHeight, paint)
        }
        for (row in 0 until pose.meshRows) for (column in 0 until pose.meshColumns) {
            val at = row * pose.meshColumns + column
            if (column + 1 < pose.meshColumns) line(at, at + 1)
            if (row + 1 < pose.meshRows) line(at, at + pose.meshColumns)
        }
        paint.color = ink
    }

    /** A mesh point: the corners are yellow diamonds, the others green dots, the one being dragged red. */
    private fun drawMeshNode(canvas: Canvas, index: Int, x: Float, y: Float, radius: Float) {
        val column = index % pose.meshColumns; val row = index / pose.meshColumns
        val corner = (column == 0 || column == pose.meshColumns - 1) && (row == 0 || row == pose.meshRows - 1)
        val fill = if (dragging && index == meshNode) MESH_HELD else if (corner) MESH_CORNER else MESH_POINT
        for (pass in 0..1) {
            paint.style = if (pass == 0) Paint.Style.FILL else Paint.Style.STROKE
            paint.color = if (pass == 0) fill else Color.WHITE
            if (!corner) { canvas.drawCircle(x, y, radius * .8f, paint); continue }
            canvas.save(); canvas.rotate(45f, x, y)
            canvas.drawRect(x - radius * .8f, y - radius * .8f, x + radius * .8f, y + radius * .8f, paint)
            canvas.restore()
        }
    }

    fun draw(canvas: Canvas, w: Int, h: Int, zoom: Float) {
        if(mode.meshHandles) {
            val lattice=pose.lattice()
            val mapping=SelectionMeshMapping(0f,0f,1f,1f,lattice,pose.meshColumns,pose.meshRows)
            paint.style=Paint.Style.STROKE; paint.strokeWidth=1.5f*density/zoom; paint.color=Color.rgb(57,103,85)
            if(mode==SelectionTransformMode.LATTICE) drawNet(canvas,lattice,w,h) else
            for(axis in 0..1) for(line in 0 until if(axis==0) pose.meshColumns else pose.meshRows) {
                val path=Path()
                for(step in 0..48) {
                    val p=if(axis==0) mapping.forward(line/(pose.meshColumns-1f),step/48f)
                        else mapping.forward(step/48f,line/(pose.meshRows-1f))
                    val x=p.first*w/rasterWidth; val y=p.second*h/rasterHeight
                    if(step==0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                canvas.drawPath(path,paint)
            }
            lattice.forEachIndexed { index, p ->
                if (mode == SelectionTransformMode.PUPPET && index !in puppetPins) return@forEachIndexed
                drawMeshNode(canvas,index,p.first*w/rasterWidth,p.second*h/rasterHeight,handleDp*density/zoom)
            }
            return
        }
        val points = handles(w, h, zoom)
        val scale = density / zoom.coerceAtLeast(.1f)
        paint.color=Color.rgb(238,170,30); paint.strokeWidth=scale
        if (ActiveViewSnap.value.showSnapGuides) guideX?.let { canvas.drawLine(it*w/rasterWidth,0f,it*w/rasterWidth,h.toFloat(),paint) }
        if (ActiveViewSnap.value.showSnapGuides) guideY?.let { canvas.drawLine(0f,it*h/rasterHeight,w.toFloat(),it*h/rasterHeight,paint) }
        val path = Path()
        points.take(8).forEachIndexed { i, (_, p) -> if (i == 0) path.moveTo(p.first, p.second) else path.lineTo(p.first, p.second) }
        path.close()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f * scale; paint.color = Color.rgb(57, 103, 85)
        canvas.drawPath(path, paint)
        if (!mode.cornerHandles) {
            val top = points[1].second; val rotate = points.last().second
            canvas.drawLine(top.first, top.second, rotate.first, rotate.second, paint)
        }
        points.forEach { (_, point) ->
            paint.style = Paint.Style.FILL; paint.color = Color.WHITE
            canvas.drawCircle(point.first, point.second, handleDp * scale, paint)
            paint.style = Paint.Style.STROKE; paint.color = Color.rgb(57, 103, 85)
            canvas.drawCircle(point.first, point.second, handleDp * scale, paint)
        }
        val px = pivotX * w / rasterWidth; val py = pivotY * h / rasterHeight
        paint.color = Color.rgb(238, 170, 30); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f * scale
        canvas.drawCircle(px, py, 8f * scale, paint)
        canvas.drawLine(px - 12f * scale, py, px + 12f * scale, py, paint)
        canvas.drawLine(px, py - 12f * scale, px, py + 12f * scale, paint)
    }
}

private val MESH_CORNER = Color.rgb(238, 200, 40)
private val MESH_POINT = Color.rgb(60, 160, 70)
private val MESH_HELD = Color.rgb(215, 50, 45)
private val MESH_PULLED_LINE = Color.rgb(120, 190, 235)
