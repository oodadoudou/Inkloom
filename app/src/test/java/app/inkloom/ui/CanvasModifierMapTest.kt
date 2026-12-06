package app.inkloom.ui

import android.view.KeyEvent
import app.inkloom.document.LiquifyMode
import app.inkloom.model.EditorTool
import app.inkloom.settings.DefaultShortcutResolver
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutChord
import app.inkloom.settings.ShortcutTrigger
import app.inkloom.ui.ModifierAction.ADD_TO_PICK
import app.inkloom.ui.ModifierAction.ADD_TO_SELECTION
import app.inkloom.ui.ModifierAction.BRUSH_SIZE
import app.inkloom.ui.ModifierAction.EYEDROPPER
import app.inkloom.ui.ModifierAction.FLIP_LIQUIFY
import app.inkloom.ui.ModifierAction.INTERSECT_SELECTION
import app.inkloom.ui.ModifierAction.MOVE_LAYER
import app.inkloom.ui.ModifierAction.MOVE_LAYER_COPY
import app.inkloom.ui.ModifierAction.OBJECT
import app.inkloom.ui.ModifierAction.NONE
import app.inkloom.ui.ModifierAction.REMOVE_FROM_SELECTION
import app.inkloom.ui.ModifierAction.SELECT_LAYER
import app.inkloom.ui.ModifierAction.STRAIGHT_LINE
import app.inkloom.ui.ModifierAction.TOGGLE_MULTIPLE_REFERRING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's default Modifier Key Settings ("Shortcuts usable during operation" in its manual), row by row. */
class CanvasModifierMapTest {
    private val shift = CanvasModifiers(shift = true)
    private val ctrl = CanvasModifiers(ctrl = true)
    private val alt = CanvasModifiers(alt = true)
    private val space = CanvasModifiers(space = true)

    /** Ctrl, Alt, Shift, Ctrl+Alt, Shift+Alt, Ctrl+Shift for [family]. */
    private fun row(family: ToolFamily) = listOf(ctrl, alt, shift, ctrl + alt, shift + alt, ctrl + shift).map { CanvasModifierMap.action(family, it) }

    @Test fun brushesEraserAndBlend() {
        // Ctrl is the Object tool for one contact, as in CSP; Move layer is the K tool and Ctrl on the selection tools.
        val expected = listOf(OBJECT, EYEDROPPER, STRAIGHT_LINE, BRUSH_SIZE, NONE, SELECT_LAYER)
        assertEquals(expected, row(ToolFamily.BRUSH))
        assertEquals(expected, row(ToolFamily.BLEND))
    }

    @Test fun fillGradientFigureAndLiquify() {
        assertEquals(listOf(OBJECT, EYEDROPPER, TOGGLE_MULTIPLE_REFERRING, NONE, NONE, SELECT_LAYER), row(ToolFamily.FILL))
        assertEquals("Paint unfilled area has a brush size", listOf(OBJECT, EYEDROPPER, TOGGLE_MULTIPLE_REFERRING, BRUSH_SIZE, NONE, SELECT_LAYER), row(ToolFamily.FILL_PEN))
        assertEquals(listOf(OBJECT, EYEDROPPER, NONE, NONE, NONE, SELECT_LAYER), row(ToolFamily.GRADIENT))
        assertEquals(listOf(OBJECT, EYEDROPPER, ModifierAction.CONSTRAIN_FIGURE, BRUSH_SIZE, NONE, SELECT_LAYER), row(ToolFamily.FIGURE))
        assertEquals(listOf(OBJECT, FLIP_LIQUIFY, STRAIGHT_LINE, BRUSH_SIZE, NONE, SELECT_LAYER), row(ToolFamily.LIQUIFY))
    }

    @Test fun selectionToolsAddRemoveAndIntersect() {
        val expected = listOf(MOVE_LAYER, REMOVE_FROM_SELECTION, ADD_TO_SELECTION, NONE, INTERSECT_SELECTION, SELECT_LAYER)
        assertEquals(expected, row(ToolFamily.SELECTION_AREA))
        assertEquals(expected, row(ToolFamily.AUTO_SELECT))
        assertEquals("the selection pen also has a brush size", expected.toMutableList().also { it[3] = BRUSH_SIZE }, row(ToolFamily.SELECTION_PEN))
        assertEquals(listOf(NONE, EYEDROPPER, ADD_TO_PICK, NONE, NONE, SELECT_LAYER), row(ToolFamily.OBJECT))
        assertEquals(SelectionMode.ADD, CanvasModifierMap.selectionMode(ADD_TO_SELECTION))
        assertEquals(SelectionMode.SUBTRACT, CanvasModifierMap.selectionMode(REMOVE_FROM_SELECTION))
        assertEquals(SelectionMode.INTERSECT, CanvasModifierMap.selectionMode(INTERSECT_SELECTION))
        assertNull("no modifier keeps the chosen mode", CanvasModifierMap.selectionMode(NONE))
    }

    @Test fun rulerFrameCorrectLineAndToolsWithoutARow() {
        assertEquals(listOf(OBJECT, NONE, NONE, NONE, NONE, SELECT_LAYER), row(ToolFamily.RULER))
        assertEquals("Frame border: Ctrl+Alt drags the line width", listOf(OBJECT, EYEDROPPER, NONE, BRUSH_SIZE, NONE, SELECT_LAYER), row(ToolFamily.FRAME))
        assertEquals("Text: Alt picks a colour while placing text", listOf(NONE, EYEDROPPER, NONE, NONE, NONE, SELECT_LAYER), row(ToolFamily.TEXT))
        assertEquals("Correct line: Alt, Shift and Shift+Alt delete, add and switch corner control points",
            listOf(OBJECT, ModifierAction.DELETE_CONTROL_POINT, ModifierAction.ADD_CONTROL_POINT, BRUSH_SIZE, ModifierAction.SWITCH_CORNER, SELECT_LAYER),
            row(ToolFamily.CORRECT_LINE))
        assertEquals("Move layer: Alt keeps the original; Shift fixes the direction during the drag", listOf(NONE, MOVE_LAYER_COPY, NONE, NONE, NONE, SELECT_LAYER), row(ToolFamily.MOVE_LAYER))
        assertEquals(listOf(NONE, NONE, NONE, NONE, NONE, SELECT_LAYER), row(ToolFamily.OTHER))
        assertEquals("no modifier", NONE, CanvasModifierMap.action(ToolFamily.BRUSH, CanvasModifiers.NONE))
        assertEquals("all three", NONE, CanvasModifierMap.action(ToolFamily.BRUSH, ctrl + alt + shift))
    }

    @Test fun everyCanvasToolHasItsFamily() {
        fun family(tool: EditorTool, shape: SelectionShape = SelectionShape.FREEFORM) = CanvasModifierMap.family(tool, shape)
        listOf(EditorTool.PEN, EditorTool.HIGHLIGHTER, EditorTool.ERASER).forEach { assertEquals(ToolFamily.BRUSH, family(it)) }
        assertEquals(ToolFamily.BLEND, family(EditorTool.SMUDGE))
        assertEquals(ToolFamily.FILL, family(EditorTool.FILL))
        assertEquals(ToolFamily.FIGURE, family(EditorTool.SHAPE))
        assertEquals(ToolFamily.SELECTION_AREA, family(EditorTool.SELECT, SelectionShape.RECTANGLE))
        assertEquals(ToolFamily.AUTO_SELECT, family(EditorTool.SELECT, SelectionShape.MAGIC_WAND))
        assertEquals(ToolFamily.OBJECT, family(EditorTool.SELECT, SelectionShape.OBJECT))
        assertEquals(ToolFamily.OTHER, family(EditorTool.EYEDROPPER))
        assertEquals(ToolFamily.SELECTION_PEN, family(EditorTool.SELECT, SelectionShape.BRUSH))
        assertEquals(ToolFamily.FILL_PEN, CanvasModifierMap.family(EditorTool.FILL, SelectionShape.FREEFORM, fillPen = true))
        assertEquals("the pen's size key means nothing to the bucket", ToolFamily.FILL, CanvasModifierMap.family(EditorTool.FILL, SelectionShape.FREEFORM))
        assertEquals("with Move layer picked, its rows win over the drawing tool under it", ToolFamily.MOVE_LAYER,
            CanvasModifierMap.family(EditorTool.PEN, SelectionShape.FREEFORM, moveLayerTool = true))
    }

    @Test fun onlyTheEyedropperReplacesTheToolOfAContact() {
        assertEquals(EditorTool.EYEDROPPER, CanvasModifierMap.toolFor(EditorTool.PEN, EYEDROPPER))
        ModifierAction.entries.filter { it != EYEDROPPER }.forEach { action ->
            assertEquals(action.name, EditorTool.PEN, CanvasModifierMap.toolFor(EditorTool.PEN, action))
        }
    }

    @Test fun spaceCombinationsAreTheViewToolsOfTheDefaultShortcuts() {
        fun held(modifiers: CanvasModifiers) = DefaultShortcutResolver.resolveBinding(
            ShortcutChord(KeyEvent.KEYCODE_SPACE, ctrl = modifiers.ctrl, alt = modifiers.alt, shift = modifiers.shift))
        val shortcut = mapOf(ModifierAction.HAND to ShortcutAction.HAND_TOOL, ModifierAction.ROTATE_VIEW to ShortcutAction.ROTATE_VIEW_TOOL,
            ModifierAction.ZOOM_IN to ShortcutAction.ZOOM_VIEW_TOOL, ModifierAction.ZOOM_OUT to ShortcutAction.ZOOM_VIEW_TOOL)
        listOf(space to ModifierAction.HAND, shift + space to ModifierAction.ROTATE_VIEW, ctrl + space to ModifierAction.ZOOM_IN,
            alt + space to ModifierAction.ZOOM_OUT).forEach { (modifiers, action) ->
            assertEquals(action, CanvasModifierMap.action(ToolFamily.BRUSH, modifiers))
            val binding = held(modifiers)!!
            assertEquals(shortcut[action], binding.action)
            assertEquals(ShortcutTrigger.HOLD, binding.trigger)
        }
        assertTrue("a tap zooms in", ViewZoomDrag.tap(ModifierAction.ZOOM_IN) > 1f)
        assertTrue("with Alt it zooms out", ViewZoomDrag.tap(ModifierAction.ZOOM_OUT) < 1f)
    }

    @Test fun shiftLineStartsAtTheLastStrokeOnTheSameLayer() {
        val last = PaintEnd("ink", .2f, .3f)
        assertEquals(last, CanvasModifierKeys.straightLineStart(EditorTool.PEN, STRAIGHT_LINE, last, "ink"))
        assertEquals("the eraser too", last, CanvasModifierKeys.straightLineStart(EditorTool.ERASER, STRAIGHT_LINE, last, "ink"))
        assertNull("another layer", CanvasModifierKeys.straightLineStart(EditorTool.PEN, STRAIGHT_LINE, last, "other"))
        assertNull("no shift", CanvasModifierKeys.straightLineStart(EditorTool.PEN, NONE, last, "ink"))
        assertNull("nothing drawn yet", CanvasModifierKeys.straightLineStart(EditorTool.PEN, STRAIGHT_LINE, null, "ink"))
    }

    @Test fun aCtrlTapMovesNothingAndADragMovesInWholePixels() {
        val drag = LayerMoveDrag(100f, 100f, slop = 8f)
        assertEquals(0 to 0, drag.offset(104f, 103f, pixelsPerUnit = 2f, fixDirection = false))
        assertFalse("inside the tap slop", drag.moving)
        assertEquals(41 to -20, drag.offset(120.4f, 90.1f, pixelsPerUnit = 2f, fixDirection = false))
        assertTrue(drag.moving)
        assertEquals("back near the start still follows the pen", 2 to 0, drag.offset(101f, 100f, pixelsPerUnit = 2f, fixDirection = false))
    }

    @Test fun shiftKeepsAMoveOnItsLongerAxis() {
        val drag = LayerMoveDrag(0f, 0f, slop = 4f)
        assertEquals(30 to 0, drag.offset(30f, 12f, pixelsPerUnit = 1f, fixDirection = true))
        assertEquals(0 to 40, drag.offset(30f, 40f, pixelsPerUnit = 1f, fixDirection = true))
        assertEquals(30 to 40, drag.offset(30f, 40f, pixelsPerUnit = 1f, fixDirection = false))
    }

    @Test fun altTurnsLiquifyTheOtherWayAndShiftSwitchesFillReference() {
        assertEquals(LiquifyMode.EXPAND, CanvasModifierMap.flipped(LiquifyMode.PINCH))
        assertEquals(LiquifyMode.PINCH, CanvasModifierMap.flipped(LiquifyMode.EXPAND))
        assertEquals(LiquifyMode.TWIRL_COUNTERCLOCKWISE, CanvasModifierMap.flipped(LiquifyMode.TWIRL_CLOCKWISE))
        assertEquals(LiquifyMode.PUSH_RIGHT, CanvasModifierMap.flipped(LiquifyMode.PUSH_LEFT))
        assertEquals("push has no opposite", LiquifyMode.PUSH, CanvasModifierMap.flipped(LiquifyMode.PUSH))
        assertEquals(ReferenceTarget.ACTIVE_LAYER, CanvasModifierMap.toggledReference(ReferenceTarget.ALL_VISIBLE))
        assertEquals(ReferenceTarget.ACTIVE_LAYER, CanvasModifierMap.toggledReference(ReferenceTarget.REFERENCE_LAYERS))
        assertEquals(ReferenceTarget.ALL_VISIBLE, CanvasModifierMap.toggledReference(ReferenceTarget.ACTIVE_LAYER))
    }

    @Test fun referMultipleSwitchedTwiceKeepsTheChosenKind() {
        listOf(ReferenceTarget.SELECTED_LAYERS, ReferenceTarget.FOLDER_LAYERS, ReferenceTarget.REFERENCE_LAYERS).forEach { kind ->
            val off = CanvasModifierMap.toggledReference(app.inkloom.settings.AppSettings(referenceTarget = kind))
            assertEquals(ReferenceTarget.ACTIVE_LAYER, off.referenceTarget)
            assertEquals(kind, CanvasModifierMap.toggledReference(off).referenceTarget)
            // A held modifier switches it the same way.
            assertEquals(kind, CanvasModifierMap.toggledReference(off.referenceTarget, off.referenceMultipleTarget))
        }
    }
}
