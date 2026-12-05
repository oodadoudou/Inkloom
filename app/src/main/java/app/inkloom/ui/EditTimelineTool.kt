package app.inkloom.ui

import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import app.inkloom.settings.AnimationMenuPreferences
import kotlin.math.abs

/**
 * CSP's Edit timeline tool on the canvas: a click goes to the previous or next frame (Click), and
 * with Left for previous, right for next a drag steps a frame for every [STEP_DP] it travels.
 */
internal class EditTimelineGesture {
    private var downX = 0f
    private var stepped = 0
    private var moved = false

    /** Handles [event]; [step] moves the frame by its argument. True while the tool takes the contact. */
    fun touch(event: MotionEvent, view: android.view.View, settings: AnimationMenuPreferences, step: (Int) -> Unit): Boolean {
        val slop = ViewConfiguration.get(view.context).scaledTouchSlop
        val stepPx = STEP_DP * view.resources.displayMetrics.density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; stepped = 0; moved = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                if (abs(dx) > slop) moved = true
                if (moved && settings.editTimelineDrag) {
                    val target = (dx / stepPx).toInt()
                    if (target != stepped) { step(target - stepped); stepped = target }
                }
            }
            MotionEvent.ACTION_UP -> if (!moved) step(if (settings.editTimelineNext) 1 else -1)
            MotionEvent.ACTION_CANCEL -> Unit
        }
        return true
    }

    companion object {
        /** How far a drag goes per frame. Not measured in CSP: one frame width of the timeline. */
        const val STEP_DP = 24f
    }
}

/** The Edit timeline tool's switch and its Tool Property rows (Click, Drag), on the timeline. */
@Composable
internal fun EditTimelineToolRows(play: AnimationPlayState, tr: (String, String) -> String) {
    val commands = LocalEditorBridge.current?.commandHost?.animation ?: return
    val menu = LocalCanvasPreferences.current.animation.menu
    StudioCheckRow(tr("Edit timeline", "编辑时间轴"), play.editTimelineTool, { play.editTimelineTool = it })
    if (!play.editTimelineTool) return
    StudioSegmented(listOf(tr("Previous", "上一个"), tr("Next", "下一个")), if (menu.editTimelineNext) 1 else 0,
        { i -> commands.changeMenu { it.copy(editTimelineNext = i == 1) } }, label = tr("Click", "单击"))
    StudioCheckRow(tr("Left for previous, right for next", "向左为上一个，向右为下一个"), menu.editTimelineDrag,
        { on -> commands.changeMenu { it.copy(editTimelineDrag = on) } })
}
