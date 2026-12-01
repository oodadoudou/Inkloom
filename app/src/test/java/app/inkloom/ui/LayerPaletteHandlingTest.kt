package app.inkloom.ui

import androidx.compose.ui.geometry.Rect
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerRole
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.ShortcutCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LayerPaletteHandlingTest {
    private val rows = mapOf(
        "a" to Rect(0f, 0f, 30f, 40f),
        "b" to Rect(0f, 41f, 30f, 81f),
        "c" to Rect(0f, 82f, 30f, 122f),
        "d" to Rect(0f, 123f, 30f, 163f),
    )

    @Test fun strokeDownTheEyesSetsEveryCrossedLayerAsTheFirstOneAndNeverFlipsItBack() {
        val visible = mutableMapOf("a" to true, "b" to false, "c" to true, "d" to true)
        val stroke = LayerSwitchStroke({ visible.getValue(it) }) { id, on -> visible[id] = on }
        // Down from a to c, then back up over b, as a wavering pen does.
        listOf(20f to 100f, 100f to 60f).forEach { (from, to) -> LayerSwitchStroke.rowsBetween(rows, from, to).forEach(stroke::cross) }
        assertEquals(mapOf("a" to false, "b" to false, "c" to false, "d" to true), visible)
    }

    @Test fun aFastStrokeStillReachesTheRowsBetweenTwoPenEvents() {
        assertEquals(listOf("a", "b", "c", "d"), LayerSwitchStroke.rowsBetween(rows, 10f, 150f))
        assertEquals(listOf("c", "b"), LayerSwitchStroke.rowsBetween(rows, 100f, 50f))
    }

    @Test fun eyeMenuHidesOrShowsTheOtherLayersAndLeavesTheChosenOne() {
        val layers = listOf(
            InkLayer("folder", "Folder", LayerRole.FOLDER, visible = false),
            InkLayer("inside", "Inside", parentId = "folder", visible = false),
            InkLayer("shown", "Shown"),
            InkLayer("hidden", "Hidden", visible = false),
        )
        assertEquals(listOf("shown"), LayerVisibilityMenu.toggled(layers, "inside", LayerVisibilityAction.HIDE_OTHERS))
        assertEquals(listOf("folder", "hidden"), LayerVisibilityMenu.toggled(layers, "inside", LayerVisibilityAction.SHOW_OTHERS))
        assertEquals(setOf("inside", "folder"), LayerVisibilityMenu.toggled(layers, "inside", LayerVisibilityAction.SHOW_WITH_PARENTS).toSet())
    }

    @Test fun everyLayerMenuCommandReachesTheItemItNames() {
        // A command id the editor cannot resolve would sit on a key or a Quick Access button and do nothing.
        CommandCatalog.rulerFrameCommands.forEach { spec ->
            val resolved = LayerMenuActions.rulerAction(spec.id) ?: LayerMenuActions.frameAction(spec.id)
            assertNotNull(spec.id, resolved)
        }
        assertEquals(LayerRulerAction.entries.toSet(), CommandCatalog.rulerFrameCommands.mapNotNull { LayerMenuActions.rulerAction(it.id) }.toSet())
        assertEquals(FrameAction.entries.toSet(), CommandCatalog.rulerFrameCommands.mapNotNull { LayerMenuActions.frameAction(it.id) }.toSet())
        LayerAdjustmentKind.entries.forEach { assertEquals(it, CommandCatalog.correctionKind(CommandCatalog.correctionLayerId(it))) }
        listOf(CommandCatalog.NEW_FILL_LAYER, CommandCatalog.NEW_GRADIENT_LAYER, CommandCatalog.NEW_TONE_LAYER).forEach {
            assertNotNull(it, LayerMenuActions.generatedKind(it))
        }
        assertEquals(ShortcutCategory.LAYERS, CommandCatalog.find(CommandCatalog.filterId(RasterFilterPreset.CONVERT_LAYER_KIND))?.category)
    }
}
