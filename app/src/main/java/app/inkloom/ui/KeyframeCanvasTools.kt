package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.document.CameraPose
import app.inkloom.document.LayerPose
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * A frame with CSP's handles on the canvas, dragged: inside it moves, a corner scales about its centre,
 * the knob above turns it. [drag] gives the change since the contact came down.
 */
internal class FrameHandleDrag {
    enum class Handle { MOVE, SCALE, ROTATE }

    /** The change so far: moved by [dx], [dy], scaled by [scale], turned [rotation] degrees. */
    data class Change(val dx: Float, val dy: Float, val scale: Float, val rotation: Float)

    var handle: Handle? = null
        private set
    private var frame: LightTableFrame? = null
    private var downX = 0f
    private var downY = 0f

    /** Starts a drag at [x], [y] on [frame]; false when the contact is outside the frame and its handles. */
    fun begin(frame: LightTableFrame, x: Float, y: Float, handleSize: Float): Boolean {
        fun near(p: Pair<Float, Float>) = hypot(p.first - x, p.second - y) <= handleSize * 1.5f
        handle = when {
            near(frame.point(0f, -frame.halfHeight - handleSize * 3f)) -> Handle.ROTATE
            listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).any { (sx, sy) -> near(frame.point(sx * frame.halfWidth, sy * frame.halfHeight)) } -> Handle.SCALE
            frame.contains(x, y) -> Handle.MOVE
            else -> null
        }
        this.frame = frame; downX = x; downY = y
        return handle != null
    }

    fun drag(x: Float, y: Float): Change {
        val f = frame ?: return Change(0f, 0f, 1f, 0f)
        return when (handle) {
            Handle.MOVE -> Change(x - downX, y - downY, 1f, 0f)
            Handle.SCALE -> Change(0f, 0f, hypot(x - f.cx, y - f.cy) / hypot(downX - f.cx, downY - f.cy).coerceAtLeast(1f), 0f)
            Handle.ROTATE -> Change(0f, 0f, 1f, Math.toDegrees((atan2(y - f.cy, x - f.cx) - atan2(downY - f.cy, downX - f.cx)).toDouble()).toFloat())
            null -> Change(0f, 0f, 1f, 0f)
        }
    }

    fun end() { handle = null; frame = null }
}

/**
 * CSP's Object tool on a layer with keyframes or on a 2D camera folder: a frame with handles on the
 * canvas sets the key at the current frame. Layers: the page's outline where the pose puts it, moved in
 * page pixels; the camera: its frame on the page, zooming in as it shrinks.
 */
internal object KeyframeCanvasMath {
    /**
     * Where a layer posed by [pose] lies on a page drawn [width] × [height], [unit] screen units per page pixel:
     * CSP frames the layer's content ([content] as left, top, right, bottom on screen), else the whole page.
     */
    fun layerFrame(pose: LayerPose, width: Int, height: Int, unit: Float, content: FloatArray? = null): LightTableFrame {
        val box = content?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] } ?: floatArrayOf(0f, 0f, width.toFloat(), height.toFloat())
        val mx = (box[0] + box[2]) / 2f; val my = (box[1] + box[3]) / 2f
        val center = pose.matrix(unit, width / 2f, height / 2f).let { it.mapX(mx, my) to it.mapY(mx, my) }
        return LightTableFrame(center.first, center.second, (box[2] - box[0]) / 2f * pose.scale, (box[3] - box[1]) / 2f * pose.scale, pose.rotation)
    }

    fun posed(pose: LayerPose, change: FrameHandleDrag.Change, unit: Float): LayerPose = pose.copy(
        x = pose.x + change.dx / unit.coerceAtLeast(1e-4f), y = pose.y + change.dy / unit.coerceAtLeast(1e-4f),
        scale = (pose.scale * change.scale).coerceIn(LayerPose.MIN_SCALE, LayerPose.MAX_SCALE), rotation = pose.rotation + change.rotation)

    fun cameraFrame(pose: CameraPose, width: Int, height: Int): LightTableFrame {
        val zoom = pose.zoom.coerceIn(CameraPose.MIN_ZOOM, CameraPose.MAX_ZOOM)
        return LightTableFrame(pose.centerX * width, pose.centerY * height, width / 2f / zoom, height / 2f / zoom, pose.rotation)
    }

    fun cameraPosed(pose: CameraPose, change: FrameHandleDrag.Change, width: Int, height: Int): CameraPose = pose.copy(
        centerX = pose.centerX + change.dx / width.coerceAtLeast(1), centerY = pose.centerY + change.dy / height.coerceAtLeast(1),
        zoom = (pose.zoom / change.scale.coerceAtLeast(1e-3f)).coerceIn(CameraPose.MIN_ZOOM, CameraPose.MAX_ZOOM), rotation = pose.rotation + change.rotation)
}

/** What the Object tool's keyframe frame acts on: a layer's pose or the camera's. */
internal sealed interface KeyframeTarget {
    /** [mask]: the layer's unlinked mask is what the frame keys (CSP's mask keyframes). */
    data class Layer(val layerId: String, val pose: LayerPose, val content: FloatArray? = null, val mask: Boolean = false) : KeyframeTarget {
        override fun equals(other: Any?) = other is Layer && other.layerId == layerId && other.pose == pose && other.mask == mask && other.content.contentEquals(content)
        override fun hashCode() = layerId.hashCode() * 31 + pose.hashCode()
    }
    data class Camera(val pose: CameraPose) : KeyframeTarget
}

/** Drives [FrameHandleDrag] for one target; [preview] while dragging, [done] once when the pen lifts. */
internal class KeyframeCanvasTool {
    private val drag = FrameHandleDrag()
    var preview: KeyframeTarget? = null
        private set

    fun frame(target: KeyframeTarget, width: Int, height: Int, unit: Float): LightTableFrame = when (target) {
        is KeyframeTarget.Layer -> KeyframeCanvasMath.layerFrame(target.pose, width, height, unit, target.content)
        is KeyframeTarget.Camera -> KeyframeCanvasMath.cameraFrame(target.pose, width, height)
    }

    fun touch(event: MotionEvent, x: Float, y: Float, target: KeyframeTarget, width: Int, height: Int, unit: Float, handleSize: Float,
              done: (KeyframeTarget) -> Unit): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (!drag.begin(frame(target, width, height, unit), x, y, handleSize)) return false.also { preview = null }
            MotionEvent.ACTION_MOVE -> if (drag.handle == null) return false
            MotionEvent.ACTION_UP -> {
                val result = preview
                drag.end(); preview = null
                if (result != null && result != target) done(result)
                return result != null
            }
            MotionEvent.ACTION_CANCEL -> { drag.end(); preview = null; return true }
            else -> return drag.handle != null
        }
        val change = drag.drag(x, y)
        preview = when (target) {
            is KeyframeTarget.Layer -> target.copy(pose = KeyframeCanvasMath.posed(target.pose, change, unit))
            is KeyframeTarget.Camera -> target.copy(pose = KeyframeCanvasMath.cameraPosed(target.pose, change, width, height))
        }
        return true
    }
}
