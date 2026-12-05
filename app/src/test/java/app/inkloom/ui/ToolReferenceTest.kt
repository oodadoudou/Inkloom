package app.inkloom.ui

import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolReferenceTest {
    @Test fun autoSelectAndFillEachUseAndSwitchTheirOwnRefer() {
        val settings = AppSettings(selectionShape = SelectionShape.MAGIC_WAND, referenceTarget = ReferenceTarget.ALL_VISIBLE,
            autoSelectReferenceTarget = ReferenceTarget.ACTIVE_LAYER)
        assertEquals(ReferenceTarget.ACTIVE_LAYER, ToolReference.of(settings, EditorTool.SELECT))
        assertEquals(ReferenceTarget.ALL_VISIBLE, ToolReference.of(settings, EditorTool.FILL))
        // Refer multiple on the selection tool switches Auto select's alone.
        val toggled = CanvasModifierMap.toggledReference(settings, EditorTool.SELECT)
        assertEquals(ReferenceTarget.ALL_VISIBLE, toggled.autoSelectReferenceTarget)
        assertEquals(ReferenceTarget.ALL_VISIBLE, toggled.referenceTarget)
        assertEquals(ReferenceTarget.ACTIVE_LAYER, CanvasModifierMap.toggledReference(settings, EditorTool.FILL).referenceTarget)
        assertEquals(ReferenceTarget.ACTIVE_LAYER, CanvasModifierMap.toggledReference(settings, EditorTool.FILL).autoSelectReferenceTarget)
    }
}
