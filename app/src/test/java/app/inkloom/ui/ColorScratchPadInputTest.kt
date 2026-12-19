package app.inkloom.ui

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import app.inkloom.color.MixingBoard
import app.inkloom.model.EditorTool
import app.inkloom.settings.StylusButtonAction
import app.inkloom.settings.StylusButtonBinding
import app.inkloom.settings.StylusButtonMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The colour scratch pad under the pen: it paints with the current colour, and erases when the editor erases. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ColorScratchPadInputTest {
    private val blue = 0xff1010f0.toInt()

    private fun pad(): ColorMixingView {
        val session = ColorMixingSession(object : MixingBoardStore {
            override fun load(width: Int, height: Int): IntArray? = null
            override fun save(width: Int, height: Int, pixels: IntArray) = Unit
        })
        val deadline = System.currentTimeMillis() + 5_000
        while (!session.ready && System.currentTimeMillis() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertTrue("the pad is ready", session.ready)
        return ColorMixingView(RuntimeEnvironment.getApplication(), session).apply {
            measure(384, 256); layout(0, 0, 384, 256)
        }
    }

    /** One stroke across the middle of the pad, from a pen tip or its eraser end. */
    private fun ColorMixingView.stroke(toolType: Int = MotionEvent.TOOL_TYPE_STYLUS, buttons: Int = 0) {
        val time = SystemClock.uptimeMillis()
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType })
        fun event(action: Int, x: Float) = MotionEvent.obtain(time, time, action, 1, properties,
            arrayOf(MotionEvent.PointerCoords().apply { this.x = x; y = 128f; pressure = 1f }), 0, buttons, 1f, 1f, 0, 0, 0, 0)
        listOf(event(MotionEvent.ACTION_DOWN, 60f), event(MotionEvent.ACTION_MOVE, 190f), event(MotionEvent.ACTION_MOVE, 320f),
            event(MotionEvent.ACTION_UP, 320f)).forEach { onTouchEvent(it); it.recycle() }
    }

    @Test fun thePadPaintsWithTheCurrentColour() {
        val pad = pad()
        pad.ink = blue
        pad.stroke()
        assertEquals("the middle of the stroke is the colour picked", blue, pad.board.sample(190f, 128f))
        pad.ink = 0xffffd800.toInt()
        pad.stroke()
        val mixed = pad.board.sample(190f, 128f)
        assertTrue("a new colour over the last one mixes into it (${Integer.toHexString(mixed)})",
            mixed != blue && mixed != 0xffffd800.toInt() && (mixed ushr 16 and 255) > 0x40)
    }

    /** An editor whose tool follows the pen's buttons as the canvas does. */
    private class FakePen(private val map: StylusButtonMap = StylusButtonMap()) : BoardPen {
        var tool = EditorTool.PEN
        var undone = 0
        private var held = 0
        override fun tool(event: MotionEvent) = when (map.action(event.buttonState)) {
            StylusButtonAction.ERASER -> EditorTool.ERASER
            StylusButtonAction.EYEDROPPER -> EditorTool.EYEDROPPER
            else -> tool
        }
        override fun brush(erase: Boolean): app.inkloom.color.BoardBrush? = null
        override fun pressure(raw: Float) = raw
        override fun buttons(buttonState: Int, onUndo: () -> Unit, onRedo: () -> Unit): Boolean {
            val undo = map.action(buttonState) == StylusButtonAction.UNDO
            if (undo && held != buttonState) { undone++; onUndo() }
            held = buttonState
            return undo
        }
    }

    @Test fun theHeldThirdButtonErasesAndLettingGoPaintsAgain() {
        val pad = pad().apply { ink = blue; pen = FakePen() }
        pad.stroke()
        for (tool in listOf(MixingBoard.Tool.PAINT, MixingBoard.Tool.BLEND)) {
            pad.tool = tool
            pad.stroke(buttons = MotionEvent.BUTTON_TERTIARY)
            assertEquals("$tool: the held button erases", MixingBoard.PAPER, pad.board.sample(190f, 128f))
            pad.board.undo()
        }
        pad.tool = MixingBoard.Tool.PAINT
        pad.ink = 0xffffd800.toInt()
        pad.stroke()
        assertTrue("without the button the pad paints", pad.board.sample(190f, 128f) !in listOf(MixingBoard.PAPER, blue))
    }

    @Test fun theEyedropperButtonPicksAndTheUndoButtonUndoesThePad() {
        val pad = pad().apply { ink = blue; pen = FakePen() }
        pad.stroke()
        val before = pad.board.snapshot()
        var picked = 0
        pad.onPick = { picked = it }
        pad.stroke(buttons = MotionEvent.BUTTON_STYLUS_SECONDARY)
        assertEquals(blue, picked)
        org.junit.Assert.assertArrayEquals("picking paints nothing", before, pad.board.snapshot())

        val undoPen = FakePen(StylusButtonMap(primary = StylusButtonBinding(StylusButtonAction.UNDO)))
        pad.pen = undoPen
        pad.stroke(buttons = MotionEvent.BUTTON_STYLUS_PRIMARY)
        assertEquals("one press undoes once", 1, undoPen.undone)
        assertEquals("and the contact leaves no paint", MixingBoard.PAPER, pad.board.sample(190f, 128f))
    }

    @Test fun paintingFollowsTheEditorsToolAndPickingStaysPicking() {
        val pad = pad()
        val pen = MotionEvent.TOOL_TYPE_STYLUS
        assertEquals(MixingBoard.Tool.BLEND, pad.strokeTool(pen, EditorTool.SMUDGE))
        assertEquals(MixingBoard.Tool.PICK, pad.strokeTool(pen, EditorTool.EYEDROPPER))
        assertEquals(MixingBoard.Tool.ERASE, pad.strokeTool(pen, EditorTool.ERASER))
        assertEquals(MixingBoard.Tool.PAINT, pad.strokeTool(pen, EditorTool.SELECT))
        assertEquals("the pen's end set to the current tool paints", MixingBoard.Tool.PAINT, pad.strokeTool(MotionEvent.TOOL_TYPE_ERASER, EditorTool.PEN))
        pad.tool = MixingBoard.Tool.PICK
        assertEquals(MixingBoard.Tool.PICK, pad.strokeTool(pen, EditorTool.ERASER, buttonHeld = true))
    }

    @Test fun thePadErasesWhenTheEditorErasesOrThePenIsTurnedOver() {
        val pad = pad()
        pad.ink = blue
        pad.stroke()
        assertEquals(blue, pad.board.sample(190f, 128f))
        pad.erasing = true
        pad.stroke()
        assertEquals("the editor's eraser takes the paint off", MixingBoard.PAPER, pad.board.sample(190f, 128f))
        assertTrue("and can be undone", pad.board.undo())
        assertEquals(blue, pad.board.sample(190f, 128f))

        pad.erasing = false
        pad.stroke(MotionEvent.TOOL_TYPE_ERASER)
        assertEquals("the pen's eraser end erases too", MixingBoard.PAPER, pad.board.sample(190f, 128f))

        pad.board.undo()
        pad.tool = MixingBoard.Tool.PICK
        pad.erasing = true
        assertEquals("picking stays picking", MixingBoard.Tool.PICK, pad.strokeTool(MotionEvent.TOOL_TYPE_ERASER))
        pad.tool = MixingBoard.Tool.BLEND
        assertEquals("blending stays blending while the editor erases", MixingBoard.Tool.BLEND, pad.strokeTool(MotionEvent.TOOL_TYPE_STYLUS))
    }
}
